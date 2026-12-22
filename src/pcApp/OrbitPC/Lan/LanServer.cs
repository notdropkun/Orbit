using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using OrbitPC.Ble;

namespace OrbitPC.Lan;

public sealed record LanStatus(
    bool Paired,
    string? WatchName,
    bool Connected,
    bool Pairing,
    string? PairingCode,
    string? Error,
    int Port);

public sealed record LanReceivedFile(LanFileMeta Meta, string Path);

/// <summary>
/// Encrypted local-network control endpoint for Windows. The watch pairs once
/// with ECDH + a watch-side approval code, then every command and text payload
/// is AES-GCM sealed. The server refuses non-private addresses.
/// </summary>
public sealed class LanServer : IDisposable
{
    private readonly LanStore _store;
    private readonly Action<string> _onCommand;
    private readonly Action<string> _onText;
    private readonly Action? _onAppsRequested;
    private readonly object _writeLock = new();
    private readonly object _stateLock = new();
    private readonly object _pendingLock = new();
    private readonly CancellationTokenSource _cts = new();
    private readonly LanTextAssembler _text = new();
    private readonly Dictionary<string, TaskCompletionSource<LanWatchActionAck?>> _pendingActions = new();
    private readonly Dictionary<string, TaskCompletionSource<LanFileAck>> _pendingFileAcks = new();
    private readonly SemaphoreSlim _fileSendGate = new(1, 1);

    private TcpListener? _listener;
    private Socket? _activeSocket;
    private byte[]? _activeKey;
    private Task? _acceptTask;
    private Task? _beaconTask;
    private volatile bool _pairingActive;
    private volatile string? _error;
    private int _port = LanNetwork.DefaultTcpPort;
    private int _appsSession = 1;
    private LanStatus _status;
    private volatile string _pcName;

    public LanServer(
        LanStore store,
        Action<string> onCommand,
        Action<string> onText,
        Action? onAppsRequested = null)
    {
        _store = store;
        _onCommand = onCommand;
        _onText = onText;
        _onAppsRequested = onAppsRequested;
        _status = new LanStatus(
            Paired: false,
            WatchName: null,
            Connected: false,
            Pairing: false,
            PairingCode: null,
            Error: null,
            Port: LanNetwork.DefaultTcpPort);
        var record = _store.Load();
        _pcName = OrbitPC.Config.DeviceNameRules.Display(record.PcName, Environment.MachineName);
        _status = BuildStatus(record);
    }

    public event Action<LanStatus>? StatusChanged;

    /// <summary>Every watch-action acknowledgement, including late approvals.</summary>
    public event Action<LanWatchActionAck>? WatchActionAckReceived;

    /// <summary>Every file acknowledgement received from the watch.</summary>
    public event Action<LanFileAck>? FileAckReceived;

    /// <summary>A file sent by the watch has been saved under Downloads\Orbit.</summary>
    public event Action<LanReceivedFile>? FileReceived;

    public LanStatus Status => _status;

    public void Start()
    {
        if (_acceptTask is not null) return;
        try
        {
            _listener = new TcpListener(IPAddress.Any, LanNetwork.DefaultTcpPort);
            _listener.Start();
            _port = ((IPEndPoint)_listener.LocalEndpoint).Port;
            _acceptTask = Task.Run(() => AcceptLoop(_cts.Token));
            _beaconTask = Task.Run(() => BeaconLoop(_cts.Token));
            SetError(null);
            Log.Write($"LAN control listening on port {_port}.");
        }
        catch (Exception ex)
        {
            // Port in use: retry once on an ephemeral port so control still works.
            try
            {
                _listener = new TcpListener(IPAddress.Any, 0);
                _listener.Start();
                _port = ((IPEndPoint)_listener.LocalEndpoint).Port;
                _acceptTask = Task.Run(() => AcceptLoop(_cts.Token));
                _beaconTask = Task.Run(() => BeaconLoop(_cts.Token));
                SetError(null);
                Log.Write($"LAN control listening on fallback port {_port}.");
            }
            catch (Exception fallback)
            {
                SetError("Wi-Fi control could not start.");
                Log.Write($"LAN start failed: {ex.Message}; fallback: {fallback.Message}");
            }
        }
    }

    public void BeginPairing()
    {
        _pairingActive = true;
        SetError(null);
        Publish();
    }

    public void UpdatePcName(string? name)
    {
        var normalized = OrbitPC.Config.DeviceNameRules.Display(name, Environment.MachineName);
        _pcName = normalized;
        var record = _store.Load();
        if (!string.Equals(record.PcName, normalized, StringComparison.Ordinal))
        {
            record.PcName = normalized;
            _store.Save(record);
        }
        Publish();
    }

    public void CancelPairing()
    {
        _pairingActive = false;
        Publish();
    }

    public void Forget()
    {
        _store.Clear();
        _pairingActive = false;
        CloseActive();
        _text.Reset();
        Publish();
    }

    public void SendTextStatus(int code)
    {
        var link = ActiveLink();
        if (link is null) return;
        WriteEncrypted(link.Value.Socket, LanOpcode.TextStatus, new[] { (byte)code }, link.Value.Key);
    }

    public void SendAppsJson(string json)
    {
        var link = ActiveLink();
        if (link is null) return;
        var session = Interlocked.Increment(ref _appsSession);
        foreach (var chunk in LanProtocol.BuildTextChunks(session, json, chunkSize: 480))
        {
            if (!WriteEncrypted(link.Value.Socket, LanOpcode.PcAppsChunk, chunk, link.Value.Key)) break;
        }
    }

    /// <summary>Sends the compact PC now-playing JSON to the watch over the LAN session.</summary>
    public bool SendPcNowPlaying(string json)
    {
        var link = ActiveLink();
        if (link is null) return false;
        return WriteEncrypted(
            link.Value.Socket,
            LanOpcode.PcNowPlaying,
            Encoding.UTF8.GetBytes(string.IsNullOrWhiteSpace(json) ? "{}" : json),
            link.Value.Key);
    }

    /// <summary>Relays a small safe command from the PC to the phone through the watch.</summary>
    public bool SendRelayToPhone(LanRelayRequest request)
    {
        if (request.Source != "pc" || !LanRelayCommands.ToPhone.Contains(request.Command)) return false;
        var link = ActiveLink();
        if (link is null) return false;
        return WriteEncrypted(
            link.Value.Socket,
            LanOpcode.RelayToPhone,
            Encoding.UTF8.GetBytes(request.ToJson()),
            link.Value.Key);
    }

    /// <summary>
    /// Sends a watch action request and waits for the watch's first
    /// acknowledgement. Unapproved controllers answer with pendingApproval; the
    /// final result after approval arrives later through WatchActionAckReceived.
    /// </summary>
    public async Task<LanWatchActionAck?> SendWatchActionAsync(
        LanWatchActionRequest request,
        int timeoutMs = 10_000)
    {
        var link = ActiveLink();
        if (link is null) return null;
        var tcs = new TaskCompletionSource<LanWatchActionAck?>(
            TaskCreationOptions.RunContinuationsAsynchronously);
        lock (_pendingLock) _pendingActions[request.Id] = tcs;
        if (!WriteEncrypted(
                link.Value.Socket,
                LanOpcode.WatchAction,
                Encoding.UTF8.GetBytes(request.ToJson()),
                link.Value.Key))
        {
            lock (_pendingLock) _pendingActions.Remove(request.Id);
            return null;
        }

        var completed = await Task.WhenAny(tcs.Task, Task.Delay(timeoutMs)).ConfigureAwait(false);
        if (completed == tcs.Task) return await tcs.Task.ConfigureAwait(false);
        lock (_pendingLock)
        {
            if (_pendingActions.TryGetValue(request.Id, out var pending) && pending == tcs)
            {
                _pendingActions.Remove(request.Id);
            }
        }
        return null;
    }

    /// <summary>
    /// Streams a local file to the watch over the encrypted LAN session:
    /// FILE_META, FILE_CHUNK frames of at most 8 KiB, FILE_END, then waits for a
    /// matching FILE_ACK. Only one outgoing file is sent at a time.
    /// </summary>
    public async Task<LanFileAck?> SendFileAsync(
        string path,
        string? mime = null,
        int timeoutMs = 20_000)
    {
        if (ActiveLink() is null) return null;
        FileInfo info;
        try
        {
            info = new FileInfo(path);
        }
        catch
        {
            return new LanFileAck("local-file", false, "File not found");
        }
        if (!info.Exists) return new LanFileAck("local-file", false, "File not found");
        var meta = LanFileMeta.Create(info.Name, mime ?? LanFileMeta.GuessMime(info.Name), info.Length);
        if (meta is null) return new LanFileAck("local-file", false, "File is empty, too large or has an invalid name");
        if (!await _fileSendGate.WaitAsync(0).ConfigureAwait(false))
            return new LanFileAck("local-busy", false, "Another file is still sending");

        try
        {
            var link = ActiveLink();
            if (link is null) return new LanFileAck(meta.Id, false, "Watch is not connected over Wi-Fi");
            var socket = link.Value.Socket;
            var key = link.Value.Key;
            var tcs = new TaskCompletionSource<LanFileAck>(TaskCreationOptions.RunContinuationsAsynchronously);
            lock (_pendingLock) _pendingFileAcks[meta.Id] = tcs;

            if (!WriteEncrypted(socket, LanOpcode.FileMeta, Encoding.UTF8.GetBytes(meta.ToJson()), key))
                return new LanFileAck(meta.Id, false, "Could not start the file transfer");

            var buffer = new byte[LanFileRules.ChunkBytes];
            long sent = 0;
            using (var input = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read))
            {
                while (sent < meta.Size)
                {
                    var want = (int)Math.Min(buffer.Length, meta.Size - sent);
                    var read = await input.ReadAsync(buffer.AsMemory(0, want)).ConfigureAwait(false);
                    if (read <= 0) break;
                    var chunk = new byte[read];
                    Buffer.BlockCopy(buffer, 0, chunk, 0, read);
                    if (!WriteEncrypted(socket, LanOpcode.FileChunk, chunk, key))
                        return new LanFileAck(meta.Id, false, "Connection lost while sending");
                    sent += read;
                }
            }
            if (sent != meta.Size) return new LanFileAck(meta.Id, false, "File changed while sending");
            if (!WriteEncrypted(socket, LanOpcode.FileEnd, Encoding.UTF8.GetBytes(meta.Id), key))
                return new LanFileAck(meta.Id, false, "Connection lost while sending");

            var completed = await Task.WhenAny(tcs.Task, Task.Delay(timeoutMs)).ConfigureAwait(false);
            if (completed == tcs.Task) return await tcs.Task.ConfigureAwait(false);
            return new LanFileAck(meta.Id, false, "Watch did not confirm the file");
        }
        catch (Exception ex)
        {
            Log.Write($"LAN file send failed: {ex.Message}");
            return new LanFileAck(meta.Id, false, "Could not send the file");
        }
        finally
        {
            lock (_pendingLock) _pendingFileAcks.Remove(meta.Id);
            _fileSendGate.Release();
        }
    }

    public void Dispose()
    {
        _cts.Cancel();
        try { _listener?.Stop(); } catch { }
        CloseActive();
        try { _acceptTask?.Wait(500); } catch { }
        try { _beaconTask?.Wait(500); } catch { }
        _cts.Dispose();
    }

    private async Task AcceptLoop(CancellationToken token)
    {
        while (!token.IsCancellationRequested && _listener is not null)
        {
            Socket client;
            try
            {
                client = await _listener.AcceptSocketAsync(token);
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch (Exception)
            {
                break;
            }

            if (!IsPrivateLan(client.RemoteEndPoint))
            {
                Log.Write($"LAN connection refused from {client.RemoteEndPoint}.");
                try { client.Dispose(); } catch { }
                continue;
            }

            _ = Task.Run(() => HandleClient(client, token), token);
        }
    }

    private void HandleClient(Socket client, CancellationToken token)
    {
        var record = _store.Load();
        var activated = false;
        try
        {
            client.ReceiveTimeout = 10_000;
            client.NoDelay = true;
            using var stream = new NetworkStream(client, ownsSocket: false);

            var first = LanProtocol.ReadFrame(stream);
            if (first is null) return;

            switch (first.Opcode)
            {
                case LanOpcode.PairHello when _pairingActive:
                {
                    var (watchId, watchName, watchPub) = LanProtocol.ParsePairHello(first.Payload);
                    if (watchId.Length is < 1 or > 64 || watchName.Length is < 1 or > 64 ||
                        watchPub.Length is < 32 or > 256)
                    {
                        return;
                    }

                    using var ecdh = LanCrypto.GenerateKeyPair();
                    var pcPub = ecdh.ExportSubjectPublicKeyInfo();
                    var key = LanCrypto.DeriveSharedKey(ecdh, watchPub);
                    var code = LanCrypto.SasCode(key, watchPub, pcPub);
                    LanProtocol.WritePlain(
                        stream,
                        LanOpcode.PairChallenge,
                        LanProtocol.BuildPairChallenge(record.PcId, _pcName, pcPub));

                    lock (_stateLock)
                    {
                        _status = _status with
                        {
                            Pairing = true,
                            PairingCode = code,
                            WatchName = watchName,
                            Error = null,
                        };
                    }
                    Publish();
                    Log.Write($"LAN pairing requested by {watchName}; confirm {code}.");

                    client.ReceiveTimeout = 60_000;
                    var approve = LanProtocol.ReadFrame(stream);
                    if (approve is null ||
                        approve.Opcode != LanOpcode.PairApprove ||
                        !LanProtocol.VerifyMac(approve, key))
                    {
                        LanProtocol.WritePlain(stream, LanOpcode.PairResult, new byte[] { 0 });
                        return;
                    }

                    var saved = new LanPairingRecord
                    {
                        PcId = record.PcId,
                        PcName = _pcName,
                        WatchId = watchId,
                        WatchName = watchName,
                        KeyHex = LanCrypto.ToHex(key),
                    };
                    _store.Save(saved);
                    LanProtocol.WriteMac(stream, LanOpcode.PairResult, new byte[] { 1 }, key);
                    _pairingActive = false;
                    activated = RunSession(client, stream, key, saved, token);
                    return;
                }
                case LanOpcode.AuthHello:
                {
                    var stored = _store.Load();
                    if (string.IsNullOrEmpty(stored.KeyHex)) return;
                    var watchId = Encoding.UTF8.GetString(first.Payload);
                    if (watchId != stored.WatchId) return;
                    var key = LanCrypto.FromHex(stored.KeyHex);
                    if (key is null || key.Length != 32) return;

                    var nonce = LanCrypto.RandomBytes(16);
                    LanProtocol.WritePlain(stream, LanOpcode.AuthChallenge, nonce);
                    var proof = LanProtocol.ReadFrame(stream);
                    if (proof is null ||
                        proof.Opcode != LanOpcode.AuthProof ||
                        !proof.Payload.AsSpan().SequenceEqual(nonce) ||
                        !LanProtocol.VerifyMac(proof, key))
                    {
                        LanProtocol.WritePlain(stream, LanOpcode.AuthFail, new byte[] { 3 });
                        return;
                    }

                    LanProtocol.WriteMac(stream, LanOpcode.AuthOk, Array.Empty<byte>(), key);
                    activated = RunSession(client, stream, key, stored, token);
                    return;
                }
                default:
                    return;
            }
        }
        catch (Exception ex)
        {
            Log.Write($"LAN client error: {ex.Message}");
        }
        finally
        {
            try { client.Dispose(); } catch { }
            if (!activated) Publish();
        }
    }

    private bool RunSession(
        Socket client,
        Stream stream,
        byte[] key,
        LanPairingRecord record,
        CancellationToken token)
    {
        lock (_writeLock)
        {
            CloseActiveLocked();
            _activeSocket = client;
            _activeKey = key;
        }

        _text.Reset();
        lock (_stateLock)
        {
            _status = _status with
            {
                Paired = true,
                WatchName = record.WatchName,
                Connected = true,
                Pairing = false,
                PairingCode = null,
                Error = null,
            };
        }
        Publish();
        Log.Write($"LAN session connected with {record.WatchName}.");

        IncomingFile? incoming = null;
        try
        {
            client.ReceiveTimeout = 16_000;
            while (!token.IsCancellationRequested && client.Connected)
            {
                var frame = LanProtocol.ReadFrame(stream, key);
                if (frame is null) break;
                switch (frame.Opcode)
                {
                    case LanOpcode.Command:
                    {
                        var command = Encoding.UTF8.GetString(frame.Payload);
                        if (command == PcCommands.GetApps)
                        {
                            _onAppsRequested?.Invoke();
                        }
                        else if (!string.IsNullOrWhiteSpace(command))
                        {
                            _onCommand(command);
                        }
                        break;
                    }
                    case LanOpcode.TextChunk:
                    {
                        var text = _text.Add(frame.Payload);
                        if (text is not null) _onText(text);
                        break;
                    }
                    case LanOpcode.Heartbeat:
                    {
                        var watchName = LanProtocol.ParseHeartbeatName(frame.Payload);
                        if (watchName is not null)
                        {
                            var stored = _store.Load();
                            if (!string.Equals(stored.WatchName, watchName, StringComparison.Ordinal))
                            {
                                stored.WatchName = watchName;
                                _store.Save(stored);
                                lock (_stateLock)
                                {
                                    _status = _status with { WatchName = watchName };
                                }
                                Publish();
                            }
                        }
                        WriteEncrypted(
                            client,
                            LanOpcode.HeartbeatAck,
                            LanProtocol.HeartbeatPayload(_pcName),
                            key);
                        break;
                    }
                    case LanOpcode.WatchActionAck:
                    {
                        var ack = LanWatchActionAck.FromJson(Encoding.UTF8.GetString(frame.Payload));
                        if (ack is null) break;
                        TaskCompletionSource<LanWatchActionAck?>? tcs = null;
                        lock (_pendingLock)
                        {
                            if (_pendingActions.TryGetValue(ack.Id, out var pending))
                            {
                                _pendingActions.Remove(ack.Id);
                                tcs = pending;
                            }
                        }
                        tcs?.TrySetResult(ack);
                        Raise(WatchActionAckReceived, ack);
                        break;
                    }
                    case LanOpcode.FileAck:
                    {
                        var ack = LanFileAck.FromJson(Encoding.UTF8.GetString(frame.Payload));
                        if (ack is null) break;
                        TaskCompletionSource<LanFileAck>? tcs = null;
                        lock (_pendingLock)
                        {
                            if (_pendingFileAcks.TryGetValue(ack.Id, out var pending))
                            {
                                _pendingFileAcks.Remove(ack.Id);
                                tcs = pending;
                            }
                        }
                        tcs?.TrySetResult(ack);
                        Raise(FileAckReceived, ack);
                        break;
                    }
                    case LanOpcode.FileMeta:
                    {
                        incoming?.Dispose();
                        incoming = null;
                        var meta = LanFileMeta.FromJson(Encoding.UTF8.GetString(frame.Payload));
                        if (meta is null) break;
                        if (!HasRoomFor(meta.Size, out var reason))
                        {
                            SendFileAck(client, meta.Id, false, reason, key);
                            break;
                        }
                        try
                        {
                            var tempDir = Path.Combine(Path.GetTempPath(), "Orbit");
                            Directory.CreateDirectory(tempDir);
                            var tempPath = Path.Combine(tempDir, $"lan-in-{meta.Id}.part");
                            var output = new FileStream(tempPath, FileMode.Create, FileAccess.Write, FileShare.None);
                            incoming = new IncomingFile(meta, tempPath, output);
                        }
                        catch (Exception ex)
                        {
                            Log.Write($"LAN receive failed: {ex.Message}");
                            SendFileAck(client, meta.Id, false, "Can't save this file", key);
                        }
                        break;
                    }
                    case LanOpcode.FileChunk:
                    {
                        var active = incoming;
                        if (active is null) break;
                        var ok = frame.Payload.Length is > 0 and <= LanFileRules.ChunkBytes &&
                            active.Received + frame.Payload.Length <= active.Meta.Size;
                        if (ok)
                        {
                            try
                            {
                                active.Output.Write(frame.Payload, 0, frame.Payload.Length);
                                active.Received += frame.Payload.Length;
                            }
                            catch
                            {
                                ok = false;
                            }
                        }
                        if (!ok)
                        {
                            incoming = null;
                            active.Dispose();
                            SendFileAck(client, active.Meta.Id, false, "Transfer failed", key);
                        }
                        break;
                    }
                    case LanOpcode.FileEnd:
                    {
                        var active = incoming;
                        incoming = null;
                        if (active is null) break;
                        var id = Encoding.UTF8.GetString(frame.Payload).Trim();
                        if (id != active.Meta.Id || active.Received != active.Meta.Size)
                        {
                            active.Dispose();
                            SendFileAck(client, active.Meta.Id, false, "Transfer ended early", key);
                            break;
                        }
                        try
                        {
                            active.Output.Flush();
                            active.Output.Dispose();
                        }
                        catch
                        {
                            active.Dispose();
                            SendFileAck(client, active.Meta.Id, false, "Transfer failed", key);
                            break;
                        }
                        if (!HasRoomFor(active.Meta.Size, out var reason))
                        {
                            active.Dispose();
                            SendFileAck(client, active.Meta.Id, false, reason, key);
                            break;
                        }
                        string? savedPath = null;
                        try
                        {
                            savedPath = MoveToDownloads(active.Meta, active.TempPath);
                        }
                        catch (Exception ex)
                        {
                            Log.Write($"LAN save failed: {ex.Message}");
                        }
                        active.Dispose();
                        if (savedPath is null)
                        {
                            SendFileAck(client, active.Meta.Id, false, "Can't save this file", key);
                            break;
                        }
                        SendFileAck(client, active.Meta.Id, true, null, key);
                        Raise(FileReceived, new LanReceivedFile(active.Meta, savedPath));
                        break;
                    }
                    case LanOpcode.Unpair:
                        _store.Clear();
                        _pairingActive = false;
                        incoming?.Dispose();
                        incoming = null;
                        FailPending();
                        return true;
                }
            }
        }
        catch (Exception ex)
        {
            Log.Write($"LAN session ended: {ex.Message}");
        }
        finally
        {
            incoming?.Dispose();
            incoming = null;
            FailPending();
            lock (_writeLock)
            {
                if (_activeSocket == client)
                {
                    _activeSocket = null;
                    _activeKey = null;
                }
            }
            lock (_stateLock)
            {
                _status = _status with
                {
                    Connected = false,
                    Paired = !string.IsNullOrEmpty(_store.Load().KeyHex),
                    WatchName = _store.Load().WatchName,
                    Pairing = false,
                    PairingCode = null,
                };
            }
            Publish();
        }
        return true;
    }

    private (Socket Socket, byte[] Key)? ActiveLink()
    {
        lock (_writeLock)
        {
            return _activeSocket is { } socket && _activeKey is { } key
                ? (socket, key)
                : null;
        }
    }

    private void SendFileAck(Socket socket, string id, bool ok, string? message, byte[] key)
    {
        WriteEncrypted(
            socket,
            LanOpcode.FileAck,
            Encoding.UTF8.GetBytes(new LanFileAck(id, ok, message).ToJson()),
            key);
    }

    private static void Raise<T>(Action<T>? handler, T value)
    {
        if (handler is null) return;
        try
        {
            handler(value);
        }
        catch (Exception ex)
        {
            Log.Write($"LAN handler failed: {ex.Message}");
        }
    }

    private void FailPending()
    {
        List<TaskCompletionSource<LanWatchActionAck?>> actions;
        List<TaskCompletionSource<LanFileAck>> files;
        lock (_pendingLock)
        {
            actions = _pendingActions.Values.ToList();
            _pendingActions.Clear();
            files = _pendingFileAcks.Values.ToList();
            _pendingFileAcks.Clear();
        }
        foreach (var tcs in actions) tcs.TrySetResult(null);
        foreach (var tcs in files)
        {
            tcs.TrySetResult(new LanFileAck("local-closed", false, "Watch disconnected"));
        }
    }

    private static string DownloadsOrbitDir() => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
        "Downloads",
        "Orbit");

    private static bool HasRoomFor(long size, out string error)
    {
        error = "";
        try
        {
            var dir = DownloadsOrbitDir();
            Directory.CreateDirectory(dir);
            var root = Path.GetPathRoot(dir);
            if (!string.IsNullOrEmpty(root))
            {
                var drive = new DriveInfo(root);
                if (drive.IsReady && drive.AvailableFreeSpace < size + 1024 * 1024)
                {
                    error = "Not enough space on the PC";
                    return false;
                }
            }
        }
        catch
        {
            // A missing drive check should not block a small transfer.
        }
        return true;
    }

    private static string? MoveToDownloads(LanFileMeta meta, string tempPath)
    {
        var name = LanFileMeta.SanitizeName(meta.Name);
        if (name.Length == 0) name = "file";
        var dir = Path.GetFullPath(DownloadsOrbitDir());
        Directory.CreateDirectory(dir);
        var target = Path.GetFullPath(UniquePath(dir, name));
        if (!target.StartsWith(dir + Path.DirectorySeparatorChar, StringComparison.OrdinalIgnoreCase))
        {
            return null;
        }
        File.Move(tempPath, target, overwrite: false);
        return File.Exists(target) ? target : null;
    }

    private static string UniquePath(string dir, string name)
    {
        var candidate = Path.Combine(dir, name);
        if (!File.Exists(candidate)) return candidate;
        var baseName = Path.GetFileNameWithoutExtension(name);
        var ext = Path.GetExtension(name);
        for (var i = 1; i < 1000; i++)
        {
            candidate = Path.Combine(dir, $"{baseName} ({i}){ext}");
            if (!File.Exists(candidate)) return candidate;
        }
        return Path.Combine(dir, $"{baseName} ({Guid.NewGuid():N}){ext}");
    }

    private sealed class IncomingFile : IDisposable
    {
        public IncomingFile(LanFileMeta meta, string tempPath, FileStream output)
        {
            Meta = meta;
            TempPath = tempPath;
            Output = output;
        }

        public LanFileMeta Meta { get; }
        public string TempPath { get; }
        public FileStream Output { get; private set; }
        public long Received { get; set; }

        public void Dispose()
        {
            try { Output.Dispose(); } catch { }
            try
            {
                if (File.Exists(TempPath)) File.Delete(TempPath);
            }
            catch { }
        }
    }

    private async Task BeaconLoop(CancellationToken token)
    {
        using var udp = new UdpClient(AddressFamily.InterNetwork) { EnableBroadcast = true };
        while (!token.IsCancellationRequested)
        {
            try
            {
                var record = _store.Load();
                var beacon = LanProtocol.EncodeBeacon(
                    record.PcId,
                    _pcName,
                    _port,
                    _pairingActive);
                foreach (var address in BroadcastAddresses())
                {
                    try
                    {
                        await udp.SendAsync(beacon, new IPEndPoint(address, LanNetwork.BeaconPort), token);
                    }
                    catch
                    {
                        // A disabled adapter must not stop the beacon loop.
                    }
                }
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch (Exception ex)
            {
                Log.Write($"LAN beacon error: {ex.Message}");
            }

            try
            {
                await Task.Delay(2_000, token);
            }
            catch (OperationCanceledException)
            {
                break;
            }
        }
    }

    private static IEnumerable<IPAddress> BroadcastAddresses()
    {
        yield return IPAddress.Broadcast;
        foreach (var nic in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (nic.OperationalStatus != OperationalStatus.Up ||
                nic.NetworkInterfaceType == NetworkInterfaceType.Loopback)
            {
                continue;
            }
            foreach (var uni in nic.GetIPProperties().UnicastAddresses)
            {
                if (uni.Address.AddressFamily != AddressFamily.InterNetwork) continue;
                var mask = uni.IPv4Mask;
                if (mask is null) continue;
                var addr = uni.Address.GetAddressBytes();
                var m = mask.GetAddressBytes();
                var broadcast = new byte[4];
                for (var i = 0; i < 4; i++) broadcast[i] = (byte)(addr[i] | ~m[i]);
                yield return new IPAddress(broadcast);
            }
        }
    }

    private static bool IsPrivateLan(EndPoint? endpoint)
    {
        if (endpoint is not IPEndPoint ip || ip.Address.AddressFamily != AddressFamily.InterNetwork)
        {
            return false;
        }
        var b = ip.Address.GetAddressBytes();
        return b[0] == 10 ||
            (b[0] == 172 && b[1] is >= 16 and <= 31) ||
            (b[0] == 192 && b[1] == 168) ||
            (b[0] == 169 && b[1] == 254) ||
            b[0] == 127;
    }

    private bool WriteEncrypted(Socket socket, LanOpcode opcode, byte[] payload, byte[] key)
    {
        lock (_writeLock)
        {
            try
            {
                using var stream = new NetworkStream(socket, ownsSocket: false);
                LanProtocol.WriteEncrypted(stream, opcode, payload, key);
                return true;
            }
            catch (Exception ex)
            {
                Log.Write($"LAN write failed: {ex.Message}");
                return false;
            }
        }
    }

    private void CloseActive()
    {
        lock (_writeLock) CloseActiveLocked();
    }

    private void CloseActiveLocked()
    {
        try { _activeSocket?.Shutdown(SocketShutdown.Both); } catch { }
        try { _activeSocket?.Dispose(); } catch { }
        _activeSocket = null;
        _activeKey = null;
    }

    private void SetError(string? error)
    {
        _error = error;
        Publish();
    }

    private void Publish()
    {
        var record = _store.Load();
        LanStatus next;
        lock (_stateLock)
        {
            _status = BuildStatus(record);
            next = _status;
        }
        try
        {
            StatusChanged?.Invoke(next);
        }
        catch (Exception ex)
        {
            Log.Write($"LAN status handler failed: {ex.Message}");
        }
    }

    private LanStatus BuildStatus(LanPairingRecord record) => new(
        Paired: !string.IsNullOrEmpty(record.KeyHex),
        WatchName: record.WatchName,
        Connected: _activeSocket is not null,
        Pairing: _pairingActive,
        PairingCode: _status.PairingCode,
        Error: _error,
        Port: _port);
}
