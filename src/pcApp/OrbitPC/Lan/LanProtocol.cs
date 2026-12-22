using System.Buffers.Binary;
using System.IO;
using System.Text;

namespace OrbitPC.Lan;

public enum LanOpcode : byte
{
    PairHello = 0x01,
    PairChallenge = 0x02,
    PairApprove = 0x03,
    PairResult = 0x04,
    AuthHello = 0x05,
    AuthChallenge = 0x06,
    AuthProof = 0x07,
    AuthOk = 0x08,
    AuthFail = 0x09,
    Unpair = 0x0A,

    Command = 0x20,
    Heartbeat = 0x40,
    HeartbeatAck = 0x41,
    TextStatus = 0x42,
    PcAppsChunk = 0x44,
    WatchAction = 0x46,
    WatchActionAck = 0x47,
    PcNowPlaying = 0x48,
    FileMeta = 0x49,
    FileChunk = 0x4A,
    FileEnd = 0x4B,
    FileAck = 0x4C,
    RelayToPhone = 0x4D,
    TextChunk = 0x53,
}

public static class LanFileRules
{
    public const long MaxFileBytes = 100L * 1024 * 1024;
    public const int ChunkBytes = 8192;
    public const int MaxNameChars = 120;
}

public sealed record LanFileMeta(string Id, string Name, string Mime, long Size)
{
    private static readonly System.Text.RegularExpressions.Regex IdPattern =
        new("^[A-Za-z0-9_-]{8,64}$", System.Text.RegularExpressions.RegexOptions.Compiled);

    public static bool IsSafeId(string? id) => !string.IsNullOrEmpty(id) && IdPattern.IsMatch(id);

    public string ToJson() => System.Text.Json.JsonSerializer.Serialize(new
    {
        id = Id,
        name = Name,
        mime = Mime,
        size = Size,
    });

    public static string SanitizeName(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return "";
        var name = Path.GetFileName(raw.Replace('\\', '/').Trim());
        var builder = new System.Text.StringBuilder(name.Length);
        foreach (var ch in name)
        {
            if (char.IsControl(ch) || ch is '/' or '\\' or ':' or '*' or '?' or '"' or '<' or '>' or '|') continue;
            builder.Append(ch);
        }
        var clean = builder.ToString().Trim().TrimEnd('.').Trim();
        if (clean is "." or ".." || clean.Length == 0) return "";
        if (clean.Length > LanFileRules.MaxNameChars) clean = clean[..LanFileRules.MaxNameChars];
        return clean;
    }

    public static string CleanMime(string? raw)
    {
        var trimmed = raw?.Trim().ToLowerInvariant() ?? "";
        if (trimmed.Length is < 3 or > 80 || !trimmed.Contains('/')) return "application/octet-stream";
        foreach (var ch in trimmed)
        {
            if (!char.IsLetterOrDigit(ch) && ch is not ('/' or '+' or '-' or '.')) return "application/octet-stream";
        }
        return trimmed;
    }

    public static LanFileMeta? Create(string? name, string? mime, long size)
    {
        var cleanName = SanitizeName(name);
        if (cleanName.Length == 0 || size is < 1 or > LanFileRules.MaxFileBytes) return null;
        var id = Convert.ToHexString(System.Security.Cryptography.RandomNumberGenerator.GetBytes(8)).ToLowerInvariant();
        return new LanFileMeta(id, cleanName, CleanMime(mime), size);
    }

    public static string GuessMime(string? name)
    {
        var ext = Path.GetExtension(name ?? "").TrimStart('.').ToLowerInvariant();
        return ext switch
        {
            "jpg" or "jpeg" => "image/jpeg",
            "png" => "image/png",
            "gif" => "image/gif",
            "webp" => "image/webp",
            "bmp" => "image/bmp",
            "heic" => "image/heic",
            "heif" => "image/heif",
            "mp3" => "audio/mpeg",
            "m4a" => "audio/mp4",
            "aac" => "audio/aac",
            "ogg" or "oga" => "audio/ogg",
            "wav" => "audio/wav",
            "flac" => "audio/flac",
            "opus" => "audio/opus",
            "mp4" => "video/mp4",
            "txt" or "log" => "text/plain",
            "md" => "text/markdown",
            "csv" => "text/csv",
            "json" => "application/json",
            "xml" => "application/xml",
            "pdf" => "application/pdf",
            "apk" => "application/vnd.android.package-archive",
            _ => "application/octet-stream",
        };
    }

    public static LanFileMeta? FromJson(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return null;
        try
        {
            using var doc = System.Text.Json.JsonDocument.Parse(raw);
            var root = doc.RootElement;
            var id = root.TryGetProperty("id", out var idEl) ? idEl.GetString()?.Trim() ?? "" : "";
            var name = root.TryGetProperty("name", out var nameEl) ? SanitizeName(nameEl.GetString()) : "";
            var mime = root.TryGetProperty("mime", out var mimeEl) ? CleanMime(mimeEl.GetString()) : "application/octet-stream";
            var size = root.TryGetProperty("size", out var sizeEl) && sizeEl.TryGetInt64(out var parsedSize) ? parsedSize : -1L;
            if (!IsSafeId(id) || name.Length == 0 || size is < 1 or > LanFileRules.MaxFileBytes) return null;
            return new LanFileMeta(id, name, mime, size);
        }
        catch
        {
            return null;
        }
    }
}

public sealed record LanFileAck(string Id, bool Ok, string? Message = null)
{
    public string ToJson() => System.Text.Json.JsonSerializer.Serialize(new
    {
        id = Id,
        ok = Ok,
        message = string.IsNullOrWhiteSpace(Message) ? null : Message.Trim()[..Math.Min(Message.Trim().Length, 240)],
    });

    public static LanFileAck? FromJson(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return null;
        try
        {
            using var doc = System.Text.Json.JsonDocument.Parse(raw);
            var root = doc.RootElement;
            var id = root.TryGetProperty("id", out var idEl) ? idEl.GetString()?.Trim() ?? "" : "";
            if (!LanFileMeta.IsSafeId(id)) return null;
            var ok = root.TryGetProperty("ok", out var okEl) && okEl.ValueKind == System.Text.Json.JsonValueKind.True;
            var message = root.TryGetProperty("message", out var msgEl) ? msgEl.GetString()?.Trim() : null;
            return new LanFileAck(id, ok, string.IsNullOrEmpty(message) ? null : message[..Math.Min(message.Length, 240)]);
        }
        catch
        {
            return null;
        }
    }
}

public sealed record LanWatchActionRequest(
    string Id,
    string ControllerId,
    string? ControllerName,
    string Action,
    int? Value = null,
    string? Payload = null)
{
    private static readonly System.Text.Json.JsonSerializerOptions Json = new()
    {
        DefaultIgnoreCondition = System.Text.Json.Serialization.JsonIgnoreCondition.WhenWritingNull,
    };

    public string ToJson() => System.Text.Json.JsonSerializer.Serialize(new
    {
        id = Id,
        controllerId = ControllerId,
        controllerName = string.IsNullOrWhiteSpace(ControllerName) ? null : ControllerName.Trim()[..Math.Min(ControllerName.Trim().Length, 80)],
        action = Action,
        value = Value,
        payload = Payload,
        at = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
    }, Json);
}

public sealed record LanWatchActionAck(
    string Id,
    string Action,
    bool Ok,
    string? Message = null,
    string? Data = null,
    bool PendingApproval = false)
{
    public static LanWatchActionAck? FromJson(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return null;
        try
        {
            using var doc = System.Text.Json.JsonDocument.Parse(raw);
            var root = doc.RootElement;
            var id = root.TryGetProperty("id", out var idEl) ? idEl.GetString()?.Trim() ?? "" : "";
            var action = root.TryGetProperty("action", out var actionEl) ? actionEl.GetString()?.Trim() ?? "" : "";
            if (id.Length == 0 || action.Length == 0) return null;
            var ok = root.TryGetProperty("ok", out var okEl) && okEl.ValueKind == System.Text.Json.JsonValueKind.True;
            var message = root.TryGetProperty("message", out var msgEl) && msgEl.ValueKind == System.Text.Json.JsonValueKind.String
                ? msgEl.GetString()?.Trim()
                : null;
            var data = root.TryGetProperty("data", out var dataEl) && dataEl.ValueKind == System.Text.Json.JsonValueKind.String
                ? dataEl.GetString()
                : null;
            var pending = root.TryGetProperty("pendingApproval", out var pendingEl) &&
                pendingEl.ValueKind == System.Text.Json.JsonValueKind.True;
            return new LanWatchActionAck(
                id[..Math.Min(id.Length, 64)],
                action[..Math.Min(action.Length, 40)],
                ok,
                string.IsNullOrEmpty(message) ? null : message[..Math.Min(message.Length, 320)],
                string.IsNullOrEmpty(data) ? null : data[..Math.Min(data.Length, 4000)],
                pending);
        }
        catch
        {
            return null;
        }
    }
}

public static class LanWatchActions
{
    public const string Ring = "RING";
    public const string SendText = "SEND_TEXT";
    public const string SetTimer = "SET_TIMER";
    public const string OpenScreen = "OPEN_SCREEN";
    public const string MuteCues = "MUTE_CUES";
    public const string MediaControl = "MEDIA_CONTROL";
    public const string GetStatus = "GET_STATUS";
    public const string WatchMute = "WATCH_MUTE";
    public const string InstallApk = "INSTALL_APK";
    public const string CleanRam = "CLEAN_RAM";

    public const int MaxTextChars = 500;
    public const int MinTimerSeconds = 1;
    public const int MaxTimerSeconds = 86_400;

    public static readonly IReadOnlySet<string> All = new HashSet<string>(StringComparer.Ordinal)
    {
        Ring, SendText, SetTimer, OpenScreen, MuteCues, MediaControl, GetStatus, WatchMute, InstallApk, CleanRam,
    };

    public static readonly IReadOnlySet<string> Screens = new HashSet<string>(StringComparer.Ordinal)
    {
        "music", "files", "voice", "settings", "hub", "android", "windows",
    };

    public static readonly IReadOnlySet<string> Media = new HashSet<string>(StringComparer.Ordinal)
    {
        "play_pause", "play", "pause", "next", "prev",
    };

    /// <summary>Mirrors the watch-side allowlist before a request goes on the wire.</summary>
    public static string? Validate(string action, int? value, string? payload)
    {
        if (!All.Contains(action)) return "Action not allowed";
        switch (action)
        {
            case SendText:
                var text = payload ?? "";
                if (string.IsNullOrWhiteSpace(text)) return "Text is empty";
                if (text.Length > MaxTextChars) return "Text is too long";
                return null;
            case SetTimer:
                if (value is null || value < MinTimerSeconds || value > MaxTimerSeconds)
                    return "Timer must be between 1 second and 24 hours";
                return null;
            case OpenScreen:
                if (payload is null || !Screens.Contains(payload.Trim().ToLowerInvariant())) return "Screen not allowed";
                return null;
            case MediaControl:
                if (payload is null || !Media.Contains(payload.Trim().ToLowerInvariant())) return "Media command not allowed";
                return null;
            case MuteCues:
            case WatchMute:
                var mode = payload?.Trim().ToLowerInvariant();
                if (mode is not (null or "on" or "off" or "toggle")) return "Mute mode not allowed";
                return null;
            case InstallApk:
                var id = payload?.Trim();
                if (string.IsNullOrEmpty(id) || !LanFileMeta.IsSafeId(id)) return "Invalid APK id";
                return null;
            default:
                return null;
        }
    }
}

public sealed record LanNowPlaying(
    string? Title,
    string? Artist,
    bool Playing,
    string? PackageName = null,
    string Source = "pc")
{
    private static readonly System.Text.Json.JsonSerializerOptions Json = new()
    {
        DefaultIgnoreCondition = System.Text.Json.Serialization.JsonIgnoreCondition.WhenWritingNull,
    };

    public string ToJson()
    {
        if (string.IsNullOrWhiteSpace(Title)) return "{}";
        return System.Text.Json.JsonSerializer.Serialize(new
        {
            title = Title.Trim()[..Math.Min(Title.Trim().Length, 160)],
            artist = string.IsNullOrWhiteSpace(Artist) ? null : Artist.Trim()[..Math.Min(Artist.Trim().Length, 160)],
            playing = Playing,
            source = Source,
            packageName = string.IsNullOrWhiteSpace(PackageName) ? null : PackageName.Trim()[..Math.Min(PackageName.Trim().Length, 120)],
        }, Json);
    }
}

public sealed record LanRelayRequest(string Id, string Source, string Command)
{
    public string ToJson() => System.Text.Json.JsonSerializer.Serialize(new
    {
        id = Id,
        source = Source,
        command = Command,
    });
}

public static class LanRelayCommands
{
    /// <summary>Mirrors RelayRules.TO_PHONE in the shared protocol.</summary>
    public static readonly IReadOnlySet<string> ToPhone = new HashSet<string>(StringComparer.Ordinal)
    {
        "LOCK_PHONE",
        "WAKE_PHONE",
        "FIND_PHONE_START",
        "FIND_PHONE_STOP",
        "MEDIA_PLAY_PAUSE",
        "MEDIA_NEXT",
        "MEDIA_PREV",
        "VOLUME_UP",
        "VOLUME_DOWN",
        "RINGER_SILENT",
        "RINGER_NORMAL",
        "DND_ON",
        "DND_OFF",
    };

    /// <summary>Mirrors RelayRules.TO_PC in the shared protocol.</summary>
    public static readonly IReadOnlySet<string> ToPc = new HashSet<string>(StringComparer.Ordinal)
    {
        "MEDIA_PLAY_PAUSE",
        "MEDIA_NEXT",
        "MEDIA_PREV",
        "CLOSE_ALL_PC",
        "MINIMIZE_ALL_PC",
        "LOCK_PC",
        "FIND_PC",
    };
}

public static class LanIds
{
    public static string New(string prefix) =>
        prefix + Convert.ToHexString(System.Security.Cryptography.RandomNumberGenerator.GetBytes(10)).ToLowerInvariant();
}

public static class LanNetwork
{
    public const string ServiceType = "_orbit-pc._tcp.";
    public const int DefaultTcpPort = 41751;
    public const int BeaconPort = 41752;
    public const int MaxTextBytes = 8192;
    public const int MaxFrameBytes = 16_384;
}

public sealed record LanFrame(LanOpcode Opcode, byte[] Payload, byte[] Mac, byte[] Nonce);

public static class LanProtocol
{
    private const string Magic = "ORBITPC1";
    private const byte KindPlain = 0;
    private const byte KindMac = 16;
    private const byte KindAesGcm = 12;

    public static void WritePlain(Stream stream, LanOpcode opcode, byte[] payload) =>
        Write(stream, opcode, KindPlain, payload);

    public static void WriteMac(Stream stream, LanOpcode opcode, byte[] payload, byte[] key) =>
        Write(stream, opcode, KindMac, payload.Concat(LanCrypto.Hmac16(key, (byte)opcode, payload)).ToArray());

    public static void WriteEncrypted(Stream stream, LanOpcode opcode, byte[] payload, byte[] key) =>
        Write(stream, opcode, KindAesGcm, LanCrypto.Seal(key, (byte)opcode, payload));

    private static void Write(Stream stream, LanOpcode opcode, byte kind, byte[] body)
    {
        var header = new byte[6];
        BinaryPrimitives.WriteInt32BigEndian(header, 2 + body.Length);
        header[4] = (byte)opcode;
        header[5] = kind;
        stream.Write(header);
        stream.Write(body);
        stream.Flush();
    }

    public static LanFrame? ReadFrame(Stream stream, byte[]? key = null, int maxFrameBytes = LanNetwork.MaxFrameBytes)
    {
        var header = new byte[6];
        if (!ReadExactly(stream, header)) return null;
        var total = BinaryPrimitives.ReadInt32BigEndian(header);
        if (total < 2 || total > maxFrameBytes) return null;
        var opcode = (LanOpcode)header[4];
        var kind = header[5];
        var body = new byte[total - 2];
        if (!ReadExactly(stream, body)) return null;

        return kind switch
        {
            KindPlain => new LanFrame(opcode, body, Array.Empty<byte>(), Array.Empty<byte>()),
            KindMac when body.Length >= KindMac => new LanFrame(
                opcode,
                body[..^KindMac],
                body[^KindMac..],
                Array.Empty<byte>()),
            KindAesGcm when key is not null => LanCrypto.Open(key, (byte)opcode, body) is { } payload
                ? new LanFrame(opcode, payload, Array.Empty<byte>(), body[..KindAesGcm])
                : null,
            _ => null,
        };
    }

    public static bool VerifyMac(LanFrame frame, byte[] key) =>
        frame.Mac.Length == 16 &&
        LanCrypto.Verify(LanCrypto.Hmac16(key, (byte)frame.Opcode, frame.Payload), frame.Mac);

    private static bool ReadExactly(Stream stream, byte[] buffer)
    {
        var offset = 0;
        while (offset < buffer.Length)
        {
            var read = stream.Read(buffer, offset, buffer.Length - offset);
            if (read <= 0) return false;
            offset += read;
        }
        return true;
    }

    public static byte[] EncodeBeacon(string id, string name, int tcpPort, bool pairingActive)
    {
        var cleanName = Clean(name, 32);
        var cleanId = Clean(id, 16);
        var flag = pairingActive ? "1" : "0";
        return Encoding.UTF8.GetBytes($"{Magic}|{cleanId}|{cleanName}|{tcpPort}|{flag}");
    }

    public static void WriteBeacon(Stream stream, string id, string name, int tcpPort, bool pairingActive) =>
        stream.Write(EncodeBeacon(id, name, tcpPort, pairingActive));

    private static string Clean(string value, int max)
    {
        var trimmed = value.Replace('|', ' ').Replace('\n', ' ').Trim();
        return trimmed[..Math.Min(trimmed.Length, max)];
    }

    /// <summary>Optional UTF-8 name carried in heartbeat payloads; empty means legacy/no update.</summary>
    public static byte[] HeartbeatPayload(string? name)
    {
        var normalized = OrbitPC.Config.DeviceNameRules.Normalize(name);
        return normalized is null
            ? Array.Empty<byte>()
            : Encoding.UTF8.GetBytes(normalized);
    }

    public static string? ParseHeartbeatName(byte[] payload) =>
        OrbitPC.Config.DeviceNameRules.ParseOptionalUtf8(payload ?? Array.Empty<byte>(), 0, 256);

    /// <summary>Six-byte session/sequence/total header followed by a UTF-8 slice.</summary>
    public static List<byte[]> BuildTextChunks(
        int session,
        string text,
        int chunkSize = 480,
        int maxBytes = LanNetwork.MaxTextBytes)
    {
        var normalized = text.Replace("\r\n", "\n").Replace('\r', '\n');
        var utf8 = Encoding.UTF8.GetBytes(normalized);
        if (utf8.Length == 0 || utf8.Length > maxBytes) return new List<byte[]>();
        var max = Math.Clamp(chunkSize, 12, 1024);
        var total = (utf8.Length + max - 1) / max;
        var list = new List<byte[]>(total);
        for (var seq = 0; seq < total; seq++)
        {
            var start = seq * max;
            var len = Math.Min(max, utf8.Length - start);
            var packet = new byte[6 + len];
            BinaryPrimitives.WriteUInt16BigEndian(packet, (ushort)session);
            BinaryPrimitives.WriteUInt16BigEndian(packet.AsSpan(2), (ushort)seq);
            BinaryPrimitives.WriteUInt16BigEndian(packet.AsSpan(4), (ushort)total);
            Buffer.BlockCopy(utf8, start, packet, 6, len);
            list.Add(packet);
        }
        return list;
    }

    public static (string WatchId, string WatchName, byte[] WatchPub) ParsePairHello(byte[] payload)
    {
        var offset = 0;
        string ReadString()
        {
            var len = BinaryPrimitives.ReadUInt16BigEndian(payload.AsSpan(offset));
            offset += 2;
            var value = Encoding.UTF8.GetString(payload, offset, len);
            offset += len;
            return value;
        }

        var id = ReadString();
        var name = ReadString();
        var pubLen = BinaryPrimitives.ReadUInt16BigEndian(payload.AsSpan(offset));
        offset += 2;
        var pub = payload.AsSpan(offset, pubLen).ToArray();
        return (id, name, pub);
    }

    public static byte[] BuildPairChallenge(string pcId, string pcName, byte[] pcPublicKey)
    {
        using var stream = new MemoryStream();
        void WriteString(string value)
        {
            var bytes = Encoding.UTF8.GetBytes(value);
            var len = new byte[2];
            BinaryPrimitives.WriteUInt16BigEndian(len, (ushort)bytes.Length);
            stream.Write(len);
            stream.Write(bytes);
        }

        WriteString(pcId);
        WriteString(pcName);
        var pubLen = new byte[2];
        BinaryPrimitives.WriteUInt16BigEndian(pubLen, (ushort)pcPublicKey.Length);
        stream.Write(pubLen);
        stream.Write(pcPublicKey);
        return stream.ToArray();
    }
}

public sealed class LanTextAssembler
{
    private readonly object _lock = new();
    private int _session = -1;
    private int _total;
    private int _totalBytes;
    private byte[]?[]? _chunks;
    private int _received;

    public string? Add(byte[] payload)
    {
        lock (_lock)
        {
            if (payload.Length < 7) return null;
            var session = BinaryPrimitives.ReadUInt16BigEndian(payload);
            var seq = BinaryPrimitives.ReadUInt16BigEndian(payload.AsSpan(2));
            var total = BinaryPrimitives.ReadUInt16BigEndian(payload.AsSpan(4));
            var slice = payload[6..];
            if (total is <= 0 or > 256 || seq >= total)
            {
                ResetLocked();
                return null;
            }

            if (session != _session || _chunks is null || _total != total)
            {
                ResetLocked();
                _session = session;
                _total = total;
                _chunks = new byte[total][];
            }

            if (_chunks![seq] is null)
            {
                if (_totalBytes + slice.Length > LanNetwork.MaxTextBytes)
                {
                    ResetLocked();
                    return null;
                }
                _chunks[seq] = slice;
                _totalBytes += slice.Length;
                _received++;
            }

            if (_received < _total) return null;
            var joined = new MemoryStream(_totalBytes);
            foreach (var part in _chunks)
            {
                if (part is null)
                {
                    ResetLocked();
                    return null;
                }
                joined.Write(part);
            }
            ResetLocked();
            return Encoding.UTF8.GetString(joined.ToArray());
        }
    }

    public void Reset()
    {
        lock (_lock) ResetLocked();
    }

    private void ResetLocked()
    {
        _session = -1;
        _total = 0;
        _totalBytes = 0;
        _chunks = null;
        _received = 0;
    }
}
