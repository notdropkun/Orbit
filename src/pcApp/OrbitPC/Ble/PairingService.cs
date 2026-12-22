using OrbitPC.Config;
using Windows.Devices.Bluetooth;
using Windows.Devices.Bluetooth.Advertisement;
using Windows.Devices.Bluetooth.GenericAttributeProfile;
using Windows.Storage.Streams;

namespace OrbitPC.Ble;

public sealed class PairingService
{
    private static readonly TimeSpan CodeTimeout = TimeSpan.FromSeconds(10);
    private static readonly TimeSpan ApprovalTimeout = TimeSpan.FromSeconds(60);

    public event Action<int>? CodeReceived;

    public async Task<IReadOnlyList<WatchDevice>> ScanAsync(
        TimeSpan timeout,
        CancellationToken token = default)
    {
        var service = new Guid(PcUuid.Service);
        var addresses = new HashSet<ulong>();
        var names = new Dictionary<ulong, string>();
        var watcher = new BluetoothLEAdvertisementWatcher
        {
            ScanningMode = BluetoothLEScanningMode.Active,
        };
        watcher.Received += (_, args) =>
        {
            lock (names)
            {
                if (args.Advertisement.ServiceUuids.Contains(service))
                    addresses.Add(args.BluetoothAddress);
                var name = args.Advertisement.LocalName;
                if (!string.IsNullOrEmpty(name)) names[args.BluetoothAddress] = name;
            }
        };

        watcher.Start();
        try
        {
            await Task.Delay(timeout, token);
        }
        catch (OperationCanceledException)
        {
            // Return what was found before the caller gave up.
        }
        finally
        {
            watcher.Stop();
        }

        lock (names)
        {
            return addresses
                .Where(names.ContainsKey)
                .Select(address => new WatchDevice(names[address], address))
                .OrderBy(device => device.Name, StringComparer.OrdinalIgnoreCase)
                .ToList();
        }
    }

    public async Task<PairingResult> PairAsync(WatchDevice device, string pcName, TimeSpan? timeout = null)
    {
        using var cts = new CancellationTokenSource(timeout ?? CodeTimeout + ApprovalTimeout);
        var token = cts.Token;
        GattLink? link = null;
        var code = new TaskCompletionSource<(int Code, string TokenHex)>(
            TaskCreationOptions.RunContinuationsAsynchronously);
        var approval = new TaskCompletionSource<bool>(
            TaskCreationOptions.RunContinuationsAsynchronously);

        void OnValueChanged(GattCharacteristic sender, GattValueChangedEventArgs args)
        {
            try
            {
                var reader = DataReader.FromBuffer(args.CharacteristicValue);
                var data = new byte[reader.UnconsumedBufferLength];
                reader.ReadBytes(data);
                var packet = BleProtocol.Parse(data);
                switch (packet.Opcode)
                {
                    case PcOpcode.PairCode:
                        var pairCode = BleProtocol.ParsePairCode(packet);
                        CodeReceived?.Invoke(pairCode);
                        code.TrySetResult((pairCode, BleProtocol.ParseToken(packet)));
                        break;
                    case PcOpcode.Approved:
                        approval.TrySetResult(true);
                        break;
                    case PcOpcode.TokenRejected:
                    case PcOpcode.WatchCancel:
                        approval.TrySetResult(false);
                        break;
                }
            }
            catch
            {
                // Ignore malformed notifications and keep waiting for the code.
            }
        }

        try
        {
            link = await GattLink.ConnectAsync(device.Address);
            if (link is null)
            {
                return new PairingResult(
                    false,
                    null,
                    null,
                    "Could not connect to the watch. Move it closer and try again.");
            }

            if (link.MaxPduSize < 40)
                return new PairingResult(false, null, null, BleClient.MtuError);

            link.Characteristic.ValueChanged += OnValueChanged;
            if (!await link.SubscribeAsync())
            {
                return new PairingResult(
                    false,
                    null,
                    null,
                    "Could not subscribe to the watch. Move it closer and try again.");
            }

            var codeDelay = Task.Delay(CodeTimeout, token);
            var winner = await Task.WhenAny(code.Task, codeDelay);
            if (winner != code.Task)
            {
                return new PairingResult(
                    false,
                    null,
                    null,
                    "The watch did not send a pairing code. Start Pair Windows on the watch and try again.");
            }

            var (_, tokenHex) = await code.Task;
            var safePcName = DeviceNameRules.BleSafe(pcName, Environment.MachineName);
            if (!await link.WriteAsync(BleProtocol.PairRequest(tokenHex, safePcName)))
            {
                return new PairingResult(
                    false,
                    null,
                    null,
                    "Could not send the pairing request. Move the watch closer and try again.");
            }

            var approvalDelay = Task.Delay(ApprovalTimeout, token);
            winner = await Task.WhenAny(approval.Task, approvalDelay);
            if (winner != approval.Task)
            {
                return new PairingResult(
                    false,
                    null,
                    null,
                    "The watch did not approve the pairing request in time.");
            }

            if (!await approval.Task)
                return new PairingResult(false, null, null, "The watch cancelled the pairing.");

            var watchName = string.IsNullOrEmpty(link.Device.Name) ? device.Name : link.Device.Name;
            return new PairingResult(true, tokenHex, watchName, "Paired");
        }
        catch (OperationCanceledException)
        {
            return new PairingResult(false, null, null, "The watch did not approve the pairing request in time.");
        }
        catch (Exception ex)
        {
            Log.Write($"BLE pairing failed: {ex.Message}");
            return new PairingResult(
                false,
                null,
                null,
                "Could not finish pairing. Restart Pair Windows on the watch and try again.");
        }
        finally
        {
            if (link is not null)
            {
                link.Characteristic.ValueChanged -= OnValueChanged;
                link.Dispose();
            }
        }
    }
}
