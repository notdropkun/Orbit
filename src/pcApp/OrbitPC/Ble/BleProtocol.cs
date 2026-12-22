using System.Buffers.Binary;
using System.IO;
using System.Text;
using System.Text.RegularExpressions;
using OrbitPC.Config;

namespace OrbitPC.Ble;

public enum PcOpcode : byte
{
    Mouse = 0x10,
    Click = 0x11,
    MouseAbsolute = 0x12,
    MouseButton = 0x13,
    MouseWheel = 0x14,
    Command = 0x20,
    PairCode = 0x30,
    PairRequest = 0x31,
    PcCancel = 0x32,
    TokenRejected = 0x33,
    Unpair = 0x34,
    Approved = 0x35,
    WatchCancel = 0x36,
    Heartbeat = 0x40,
    HeartbeatAck = 0x41,
    TextStatus = 0x42,
    PcAppsChunk = 0x44,
    NowPlaying = 0x45,
    TextChunk = 0x53,
}

public static class PcUuid
{
    public const string Service = "5f3a0001-7c2e-4b9a-9d6f-1a2b3c4d5e6f";
    public const string Control = "5f3a0002-7c2e-4b9a-9d6f-1a2b3c4d5e6f";
}

public static class TextStatus
{
    public const int Ready = 0;
    public const int Inserted = 3;
    public const int Copied = 4;
    public const int PasswordField = 6;
    public const int Error = 7;
    public const int TooLong = 8;
}

public sealed record BlePacket(PcOpcode Opcode, byte[] Payload);

public sealed record WatchHeartbeat(int Sensitivity, int BatteryPercent, bool Charging, string? WatchName);

public sealed record TextChunk(
    int Session,
    int Sequence,
    int TotalChunks,
    byte[] Data);

public static class BleProtocol
{
    private const byte Version = 1;

    public static BlePacket Parse(byte[] data)
    {
        if (data.Length < 2) throw new InvalidDataException("BLE packet is too short.");
        if (data[0] != Version) throw new InvalidDataException($"Unsupported BLE version {data[0]}.");
        return new BlePacket((PcOpcode)data[1], data[2..]);
    }

    public static (int Dx, int Dy) ParseMouse(BlePacket packet)
    {
        if (packet.Payload.Length < 4) throw new InvalidDataException("Mouse packet is too short.");
        var dx = BinaryPrimitives.ReadInt16BigEndian(packet.Payload.AsSpan(0, 2));
        var dy = BinaryPrimitives.ReadInt16BigEndian(packet.Payload.AsSpan(2, 2));
        return (dx, dy);
    }

    public static bool ParseClick(BlePacket packet)
    {
        if (packet.Payload.Length != 1 || packet.Payload[0] is not (1 or 2))
            throw new InvalidDataException("Click packet is malformed.");
        return packet.Payload[0] == 2;
    }

    public static (int X, int Y) ParseMouseAbsolute(BlePacket packet)
    {
        if (packet.Payload.Length < 4)
            throw new InvalidDataException("Absolute mouse packet is too short.");
        return (
            BinaryPrimitives.ReadUInt16BigEndian(packet.Payload.AsSpan(0, 2)),
            BinaryPrimitives.ReadUInt16BigEndian(packet.Payload.AsSpan(2, 2)));
    }

    public static (bool Right, bool Down) ParseMouseButton(BlePacket packet)
    {
        if (packet.Payload.Length < 2 ||
            packet.Payload[0] is not (1 or 2) ||
            packet.Payload[1] is not (0 or 1))
        {
            throw new InvalidDataException("Mouse button packet is malformed.");
        }
        return (packet.Payload[0] == 2, packet.Payload[1] == 1);
    }

    public static int ParseMouseWheel(BlePacket packet)
    {
        if (packet.Payload.Length < 2)
            throw new InvalidDataException("Mouse wheel packet is too short.");
        return BinaryPrimitives.ReadInt16BigEndian(packet.Payload.AsSpan(0, 2));
    }

    public static TextChunk ParseTextChunk(BlePacket packet)
    {
        if (packet.Payload.Length < 7)
            throw new InvalidDataException("Text chunk packet is too short.");
        return new TextChunk(
            BinaryPrimitives.ReadUInt16BigEndian(packet.Payload.AsSpan(0, 2)),
            BinaryPrimitives.ReadUInt16BigEndian(packet.Payload.AsSpan(2, 2)),
            BinaryPrimitives.ReadUInt16BigEndian(packet.Payload.AsSpan(4, 2)),
            packet.Payload[6..]);
    }

    public static string ParseCommand(BlePacket packet) =>
        Encoding.UTF8.GetString(packet.Payload);

    public static int ParsePairCode(BlePacket packet)
    {
        if (packet.Payload.Length < 4) throw new InvalidDataException("Pair code is too short.");
        return BinaryPrimitives.ReadInt32BigEndian(packet.Payload.AsSpan(0, 4));
    }

    public static string ParseToken(BlePacket packet)
    {
        if (packet.Payload.Length < 20) throw new InvalidDataException("Pair code token is too short.");
        return Convert.ToHexString(packet.Payload, 4, 16).ToLowerInvariant();
    }

    public static string ParseName(BlePacket packet)
    {
        if (packet.Payload.Length <= 16) return string.Empty;
        return DeviceNameRules.ParseOptionalUtf8(packet.Payload, 16, 16) ?? string.Empty;
    }

    public static WatchHeartbeat ParseWatchHeartbeat(BlePacket packet)
    {
        if (packet.Payload.Length < 3) throw new InvalidDataException("Heartbeat packet is too short.");
        return new WatchHeartbeat(
            packet.Payload[0],
            packet.Payload[1],
            (packet.Payload[2] & 1) == 1,
            DeviceNameRules.ParseOptionalUtf8(packet.Payload, 3, DeviceNameRules.MaxBleNameBytes));
    }

    public static byte[] PairRequest(string tokenHex, string name)
    {
        var token = Convert.FromHexString(tokenHex);
        if (token.Length != 16) throw new ArgumentException("Token must be 16 bytes.", nameof(tokenHex));
        var safeName = DeviceNameRules.BleSafe(name, Environment.MachineName);
        var nameBytes = Encoding.UTF8.GetBytes(safeName);
        var length = Math.Min(nameBytes.Length, DeviceNameRules.MaxBleNameBytes);
        var data = new byte[2 + 16 + length];
        data[0] = Version;
        data[1] = (byte)PcOpcode.PairRequest;
        token.CopyTo(data, 2);
        Array.Copy(nameBytes, 0, data, 18, length);
        return data;
    }

    public static byte[] PairCancelled() => new[] { Version, (byte)PcOpcode.PcCancel };

    public static byte[] Unpair() => new[] { Version, (byte)PcOpcode.Unpair };

    public static byte[] HeartbeatAck(string? pcName = null)
    {
        var safeName = DeviceNameRules.BleSafe(pcName, "");
        if (safeName.Length == 0) return new[] { Version, (byte)PcOpcode.HeartbeatAck };
        var name = Encoding.UTF8.GetBytes(safeName);
        var packet = new byte[2 + name.Length];
        packet[0] = Version;
        packet[1] = (byte)PcOpcode.HeartbeatAck;
        name.CopyTo(packet, 2);
        return packet;
    }

    public static bool MatchesOrbitService(IEnumerable<Guid> serviceUuids)
    {
        var service = new Guid(PcUuid.Service);
        return serviceUuids.Any(id => id == service);
    }

    public static byte[] TextStatusPacket(int code) =>
        new[] { Version, (byte)PcOpcode.TextStatus, (byte)Math.Clamp(code, 0, 255) };

    /// <summary>
    /// Compact now-playing JSON for the watch. The whole BLE packet must fit
    /// in mtu - 3 bytes, so the title and artist are shortened until the UTF-8
    /// payload fits. Returns {} when nothing is playing or no title fits.
    /// </summary>
    public static byte[] NowPlayingPacket(string? title, string? artist, bool playing, int mtu)
    {
        var budget = Math.Max(2, mtu - 5);
        var cleanTitle = title?.Trim() ?? "";
        var cleanArtist = string.IsNullOrWhiteSpace(artist) ? null : artist.Trim();
        if (cleanTitle.Length == 0) return NowPlayingBytes("{}", budget);

        var titleLen = Math.Min(cleanTitle.Length, 160);
        var artistLen = cleanArtist is null ? 0 : Math.Min(cleanArtist.Length, 160);
        while (true)
        {
            var candidate = BuildNowPlayingJson(
                cleanTitle[..titleLen],
                artistLen > 0 ? cleanArtist![..artistLen] : null,
                playing);
            var bytes = Encoding.UTF8.GetBytes(candidate);
            if (bytes.Length <= budget) return NowPlayingBytes(candidate, budget);
            if (artistLen > 0)
            {
                artistLen = Math.Max(0, artistLen - 8);
                if (artistLen == 0) cleanArtist = null;
                continue;
            }
            if (titleLen <= 0) return NowPlayingBytes("{}", budget);
            titleLen = Math.Max(0, titleLen - 4);
        }
    }

    private static string BuildNowPlayingJson(string title, string? artist, bool playing)
    {
        var json = "{\"title\":" + System.Text.Json.JsonSerializer.Serialize(title);
        if (!string.IsNullOrWhiteSpace(artist))
            json += ",\"artist\":" + System.Text.Json.JsonSerializer.Serialize(artist);
        json += ",\"playing\":" + (playing ? "true" : "false") + ",\"source\":\"pc\"}";
        return json;
    }

    private static byte[] NowPlayingBytes(string json, int budget)
    {
        var utf8 = Encoding.UTF8.GetBytes(json);
        if (utf8.Length > budget) utf8 = Encoding.UTF8.GetBytes("{}");
        var packet = new byte[2 + utf8.Length];
        packet[0] = Version;
        packet[1] = (byte)PcOpcode.NowPlaying;
        utf8.CopyTo(packet, 2);
        return packet;
    }

    public static IReadOnlyList<byte[]> PcAppsChunks(int session, string json, int mtu)
    {
        var utf8 = Encoding.UTF8.GetBytes(json);
        if (utf8.Length == 0) return Array.Empty<byte[]>();
        var chunkSize = Math.Clamp(mtu - 11, 12, 480);
        var total = (utf8.Length + chunkSize - 1) / chunkSize;
        var packets = new List<byte[]>(total);
        for (var seq = 0; seq < total; seq++)
        {
            var start = seq * chunkSize;
            var len = Math.Min(chunkSize, utf8.Length - start);
            var pkt = new byte[8 + len];
            pkt[0] = Version;
            pkt[1] = (byte)PcOpcode.PcAppsChunk;
            BinaryPrimitives.WriteUInt16BigEndian(pkt.AsSpan(2, 2), (ushort)(session & 0xFFFF));
            BinaryPrimitives.WriteUInt16BigEndian(pkt.AsSpan(4, 2), (ushort)seq);
            BinaryPrimitives.WriteUInt16BigEndian(pkt.AsSpan(6, 2), (ushort)total);
            Array.Copy(utf8, start, pkt, 8, len);
            packets.Add(pkt);
        }
        return packets;
    }
}
