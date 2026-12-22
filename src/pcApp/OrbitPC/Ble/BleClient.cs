using System.Globalization;
using OrbitPC.Config;
using Windows.Devices.Bluetooth;
using Windows.Devices.Bluetooth.Advertisement;
using Windows.Devices.Bluetooth.GenericAttributeProfile;
using Windows.Devices.Radios;
using Windows.Storage.Streams;

namespace OrbitPC.Ble;

public sealed class BleClient
{
    public const string MtuError =
        "Bluetooth MTU is too small. Move the watch and PC closer and retry.";

    private const int PairingMtu = 40;
    private static readonly TimeSpan RetryDelay = TimeSpan.FromSeconds(5);
    private static readonly TimeSpan ScanTimeout = TimeSpan.FromSeconds(8);
    // BleClient only runs with a stored token, which the watch auto-approves.
    // A user-driven first pairing uses PairingService and its own 60 s window.
    private static readonly TimeSpan ApprovalTimeout = TimeSpan.FromSeconds(15);
    // A healthy watch sends a heartbeat every 4 s. Windows can keep reporting a
    // GATT link as connected after the watch app restarts, so the missing
    // heartbeat is the reliable dead-link signal.
    private static readonly TimeSpan HeartbeatTimeout = TimeSpan.FromSeconds(20);

    private readonly SemaphoreSlim _writeGate = new(1, 1);
    private volatile GattLink? _link;
    private CancellationTokenSource? _cts;
    private Task? _loop;
    private TaskCompletionSource<bool>? _approval;
    private string? _tokenHex;
    private string? _watchName;
    private string _pcName = Environment.MachineName;
    private volatile bool _tokenRejected;
    private volatile bool _ackFailureLogged;
    private volatile bool _radioOffLogged;
    private long _lastHeartbeatMs;
    private int _epoch;
    private LinkState _state = LinkState.NotPaired;

    public LinkState State
    {
        get => _state;
        private set
        {
            if (_state == value) return;
            _state = value;
            StateChanged?.Invoke(value);
        }
    }

    public int LastMtu { get; private set; }

    public event Action<LinkState>? StateChanged;
    public event Action<int, int>? MouseReceived;
    public event Action<bool>? ClickReceived;
    public event Action<int, int>? AbsoluteMouseReceived;
    public event Action<bool, bool>? MouseButtonReceived;
    public event Action<int>? WheelReceived;
    public event Action<TextChunk>? TextChunkReceived;
    public event Action<string>? CommandReceived;
    public event Action<int>? PairingCodeReceived;
    public event Action? PairApproved;
    public event Action? PairRejected;
    public event Action<int, int, bool>? Heartbeat;
    public event Action<string>? WatchNameLearned;

    public async Task StartAsync(string? tokenHex, string? watchName, string? pcName = null)
    {
        await StopAsync();
        _tokenHex = tokenHex;
        _watchName = watchName;
        _pcName = DeviceNameRules.Display(pcName, Environment.MachineName);
        _tokenRejected = false;
        _cts = new CancellationTokenSource();
        _loop = RunAsync(_cts.Token);
    }

    public async Task StopAsync()
    {
        var cts = _cts;
        _cts = null;
        cts?.Cancel();

        var loop = _loop;
        _loop = null;
        if (loop is not null)
        {
            try
            {
                await loop;
            }
            catch
            {
                // The loop only reports failures through State.
            }
        }

        var link = Interlocked.Exchange(ref _link, null);
        link?.Dispose();
        cts?.Dispose();
        State = string.IsNullOrEmpty(_tokenHex) ? LinkState.NotPaired : LinkState.Disconnected;
    }

    public async Task ForgetAsync()
    {
        _tokenHex = null;
        _watchName = null;
        _tokenRejected = false;
        await StopAsync();
    }

    public async Task WriteAsync(byte[] data)
    {
        var link = _link;
        if (link is null) throw new InvalidOperationException("The watch is not connected.");
        if (data.Length >= 2 && data[1] == (byte)PcOpcode.PairRequest && LastMtu < PairingMtu)
            throw new InvalidOperationException(MtuError);

        await _writeGate.WaitAsync();
        try
        {
            if (!await link.WriteAsync(data))
                throw new InvalidOperationException("Bluetooth write failed.");
        }
        finally
        {
            _writeGate.Release();
        }
    }

    private async Task RunAsync(CancellationToken token)
    {
        while (!token.IsCancellationRequested)
        {
            try
            {
                if (string.IsNullOrEmpty(_tokenHex))
                {
                    State = LinkState.NotPaired;
                    if (!await DelayAsync(RetryDelay, token)) return;
                    continue;
                }

                if (!await WaitForBluetoothReadyAsync(token))
                {
                    if (token.IsCancellationRequested) return;
                    State = LinkState.Disconnected;
                    continue;
                }

                State = LinkState.Connecting;
                var address = await FindAddressAsync(token);
                GattLink? link = null;
                if (address is not null)
                {
                    try
                    {
                        link = await GattLink.ConnectAsync(address.Value);
                    }
                    catch (Exception ex)
                    {
                        Log.Write($"BLE connect failed: {FormatException(ex)}");
                    }
                }

                if (link is null)
                {
                    if (token.IsCancellationRequested) return;
                    State = LinkState.Disconnected;
                    if (!await DelayAsync(RetryDelay, token)) return;
                    continue;
                }

                LastMtu = link.MaxPduSize;
                link.Characteristic.ValueChanged += OnValueChanged;
                _link = link;
                _ackFailureLogged = false;
                try
                {
                    // Subscribe only after the handler is attached; otherwise the
                    // watch's first pairing code or heartbeat can be lost.
                    if (!await link.SubscribeAsync())
                    {
                        State = LinkState.Disconnected;
                        if (!await DelayAsync(RetryDelay, token)) return;
                        continue;
                    }

                    var epoch = Interlocked.Increment(ref _epoch);
                    Log.Write($"BLE connected to {_watchName ?? "watch"} (session {epoch}); MTU {LastMtu}.");

                    var approved = await ApproveAsync(link, token);
                    if (!approved)
                    {
                        State = LinkState.Disconnected;
                        if (_tokenRejected)
                        {
                            Log.Write("The watch rejected the pairing token.");
                            return;
                        }
                        if (!await DelayAsync(RetryDelay, token)) return;
                        continue;
                    }

                    State = LinkState.Connected;
                    _lastHeartbeatMs = Environment.TickCount64;
                    Log.Write($"BLE session {epoch} authenticated; link active.");
                    var reason = await WaitForLinkEndAsync(link, token);
                    if (token.IsCancellationRequested) return;

                    Log.Write($"BLE session {epoch} ended: {reason}.");
                    State = LinkState.Disconnected;
                }
                finally
                {
                    link.Characteristic.ValueChanged -= OnValueChanged;
                    Interlocked.CompareExchange(ref _link, null, link);
                    link.Dispose();
                }

                if (token.IsCancellationRequested) return;
                if (!await DelayAsync(RetryDelay, token)) return;
            }
            catch (OperationCanceledException)
            {
                return;
            }
            catch (Exception ex)
            {
                Log.Write($"BLE loop failed: {FormatException(ex)}");
                State = LinkState.Disconnected;
                if (!await DelayAsync(RetryDelay, token)) return;
            }
        }
    }

    private static string FormatException(Exception ex) =>
        string.IsNullOrWhiteSpace(ex.Message)
            ? $"{ex.GetType().Name} (0x{ex.HResult:X8})"
            : $"{ex.GetType().Name}: {ex.Message}";

    private async Task<bool> WaitForBluetoothReadyAsync(CancellationToken token)
    {
        try
        {
            var adapter = await BluetoothAdapter.GetDefaultAsync().AsTask(token);
            if (adapter is null)
            {
                if (!_radioOffLogged)
                {
                    _radioOffLogged = true;
                    Log.Write("No Bluetooth adapter found; waiting to reconnect.");
                }
                await DelayAsync(TimeSpan.FromSeconds(15), token);
                return false;
            }
            var radio = await adapter.GetRadioAsync().AsTask(token);
            if (radio is not null && radio.State != RadioState.On)
            {
                if (!_radioOffLogged)
                {
                    _radioOffLogged = true;
                    Log.Write($"Bluetooth radio is {radio.State}; waiting for Bluetooth.");
                }
                State = LinkState.Disconnected;
                var turnedOn = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
                void OnRadioState(Radio sender, object _)
                {
                    if (sender.State == RadioState.On) turnedOn.TrySetResult(true);
                }
                radio.StateChanged += OnRadioState;
                try
                {
                    if (radio.State == RadioState.On) return true;
                    await Task.WhenAny(turnedOn.Task, DelayAsync(TimeSpan.FromSeconds(15), token));
                }
                finally
                {
                    radio.StateChanged -= OnRadioState;
                }
                return radio.State == RadioState.On;
            }
            _radioOffLogged = false;
            return true;
        }
        catch (OperationCanceledException)
        {
            return false;
        }
        catch
        {
            // Fall back to regular scan attempt if Radio API is restricted.
            return true;
        }
    }

    private async Task<string> WaitForLinkEndAsync(GattLink link, CancellationToken token)
    {
        // The disconnect watcher polls until cancelled; tie it to this wait so a
        // heartbeat timeout stops it immediately instead of leaving handlers on
        // a link that is about to be disposed.
        using var watcher = CancellationTokenSource.CreateLinkedTokenSource(token);
        var disconnect = link.WaitForDisconnectAsync(watcher.Token);
        try
        {
            while (!token.IsCancellationRequested)
            {
                var tick = Task.Delay(TimeSpan.FromSeconds(2), token);
                var winner = await Task.WhenAny(disconnect, tick);
                if (winner == disconnect)
                    return link.LastDisconnectReason ?? "link closed";

                var silentMs = Environment.TickCount64 - _lastHeartbeatMs;
                if (silentMs >= (long)HeartbeatTimeout.TotalMilliseconds)
                {
                    Log.Write($"BLE heartbeat missing for {silentMs / 1000} s; reconnecting.");
                    return "heartbeat timeout";
                }
            }

            return "cancelled";
        }
        finally
        {
            watcher.Cancel();
        }
    }

    private async Task<bool> ApproveAsync(GattLink link, CancellationToken token)
    {
        var approval = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
        _approval = approval;
        try
        {
            if (LastMtu < PairingMtu)
            {
                Log.Write($"BLE MTU {LastMtu} is below {PairingMtu}; cannot send the pair request.");
                return false;
            }

            var packet = BleProtocol.PairRequest(_tokenHex!, _pcName);
            if (!await link.WriteAsync(packet))
            {
                Log.Write("BLE pair request write failed.");
                return false;
            }

            var timeout = Task.Delay(ApprovalTimeout, token);
            var winner = await Task.WhenAny(approval.Task, timeout);
            return winner == approval.Task && await approval.Task;
        }
        catch (OperationCanceledException)
        {
            return false;
        }
        catch (Exception ex)
        {
            Log.Write($"BLE pair request failed: {ex.Message}");
            return false;
        }
        finally
        {
            _approval = null;
        }
    }

    private async Task<ulong?> FindAddressAsync(CancellationToken token)
    {
        var found = new TaskCompletionSource<ulong>(TaskCreationOptions.RunContinuationsAsynchronously);
        var watcher = new BluetoothLEAdvertisementWatcher
        {
            ScanningMode = BluetoothLEScanningMode.Active,
        };
        watcher.Received += (_, args) =>
        {
            if (BleProtocol.MatchesOrbitService(args.Advertisement.ServiceUuids))
                found.TrySetResult(args.BluetoothAddress);
        };

        watcher.Start();
        try
        {
            var winner = await Task.WhenAny(found.Task, Task.Delay(ScanTimeout, token));
            return winner == found.Task ? await found.Task : null;
        }
        finally
        {
            watcher.Stop();
        }
    }

    private async Task AckHeartbeatAsync()
    {
        var link = _link;
        if (link is null) return;
        try
        {
            await _writeGate.WaitAsync();
            try
            {
                if (!await link.WriteAsync(BleProtocol.HeartbeatAck(_pcName)) && !_ackFailureLogged)
                {
                    _ackFailureLogged = true;
                    Log.Write("BLE heartbeat acknowledgement write failed.");
                }
            }
            finally
            {
                _writeGate.Release();
            }
        }
        catch (Exception ex)
        {
            if (_ackFailureLogged) return;
            _ackFailureLogged = true;
            Log.Write($"BLE heartbeat acknowledgement failed: {ex.Message}");
        }
    }

    private static async Task<bool> DelayAsync(TimeSpan delay, CancellationToken token)
    {
        try
        {
            await Task.Delay(delay, token);
            return true;
        }
        catch (OperationCanceledException)
        {
            return false;
        }
    }

    private void OnValueChanged(GattCharacteristic sender, GattValueChangedEventArgs args)
    {
        try
        {
            var reader = DataReader.FromBuffer(args.CharacteristicValue);
            var data = new byte[reader.UnconsumedBufferLength];
            reader.ReadBytes(data);
            Handle(BleProtocol.Parse(data));
        }
        catch (Exception ex)
        {
            Log.Write($"BLE notification rejected: {ex.Message}");
        }
    }

    private void Handle(BlePacket packet)
    {
        switch (packet.Opcode)
        {
            case PcOpcode.Mouse:
                if (State != LinkState.Connected) return;
                var (dx, dy) = BleProtocol.ParseMouse(packet);
                MouseReceived?.Invoke(dx, dy);
                break;
            case PcOpcode.Click:
                if (State != LinkState.Connected) return;
                ClickReceived?.Invoke(BleProtocol.ParseClick(packet));
                break;
            case PcOpcode.MouseAbsolute:
                if (State != LinkState.Connected) return;
                var (x, y) = BleProtocol.ParseMouseAbsolute(packet);
                AbsoluteMouseReceived?.Invoke(x, y);
                break;
            case PcOpcode.MouseButton:
                if (State != LinkState.Connected) return;
                var (right, down) = BleProtocol.ParseMouseButton(packet);
                MouseButtonReceived?.Invoke(right, down);
                break;
            case PcOpcode.MouseWheel:
                if (State != LinkState.Connected) return;
                WheelReceived?.Invoke(BleProtocol.ParseMouseWheel(packet));
                break;
            case PcOpcode.TextChunk:
                if (State != LinkState.Connected) return;
                TextChunkReceived?.Invoke(BleProtocol.ParseTextChunk(packet));
                break;
            case PcOpcode.Command:
                if (State != LinkState.Connected) return;
                CommandReceived?.Invoke(BleProtocol.ParseCommand(packet));
                break;
            case PcOpcode.PairCode:
                PairingCodeReceived?.Invoke(BleProtocol.ParsePairCode(packet));
                break;
            case PcOpcode.Approved:
                _approval?.TrySetResult(true);
                PairApproved?.Invoke();
                break;
            case PcOpcode.TokenRejected:
                _tokenRejected = true;
                _approval?.TrySetResult(false);
                PairRejected?.Invoke();
                break;
            case PcOpcode.Unpair:
                _tokenRejected = true;
                _approval?.TrySetResult(false);
                PairRejected?.Invoke();
                break;
            case PcOpcode.WatchCancel:
                _approval?.TrySetResult(false);
                PairRejected?.Invoke();
                break;
            case PcOpcode.Heartbeat:
                _lastHeartbeatMs = Environment.TickCount64;
                if (packet.Payload.Length >= 3)
                {
                    var heartbeat = BleProtocol.ParseWatchHeartbeat(packet);
                    Heartbeat?.Invoke(
                        heartbeat.Sensitivity,
                        heartbeat.BatteryPercent,
                        heartbeat.Charging);
                    if (!string.IsNullOrWhiteSpace(heartbeat.WatchName) &&
                        !string.Equals(heartbeat.WatchName, _watchName, StringComparison.Ordinal))
                    {
                        _watchName = heartbeat.WatchName;
                        WatchNameLearned?.Invoke(heartbeat.WatchName);
                    }
                }
                _ = AckHeartbeatAsync();
                break;
        }
    }
}
