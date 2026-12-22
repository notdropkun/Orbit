using System;
using System.IO;
using System.Linq;
using System.Text;
using OrbitPC.Ble;
using Xunit;

namespace OrbitPC.Tests;

public class BleProtocolTests
{
    [Fact]
    public void ParsesMousePacket()
    {
        var packet = BleProtocol.Parse(new byte[] { 1, 0x10, 0xFF, 0xF4, 0x01, 0x2C });
        var (dx, dy) = BleProtocol.ParseMouse(packet);
        Assert.Equal(-12, dx);
        Assert.Equal(300, dy);
    }

    [Fact]
    public void ParsesCommandAndPairCode()
    {
        var command = BleProtocol.Parse(
            new byte[] { 1, 0x20 }.Concat(Encoding.UTF8.GetBytes("LOCK_PC")).ToArray());
        Assert.Equal("LOCK_PC", BleProtocol.ParseCommand(command));

        var pair = BleProtocol.Parse(
            new byte[] { 1, 0x30, 0x00, 0x01, 0xE2, 0x40 }
                .Concat(Convert.FromHexString("00112233445566778899AABBCCDDEEFF"))
                .ToArray());
        Assert.Equal(123456, BleProtocol.ParsePairCode(pair));
        Assert.Equal("00112233445566778899aabbccddeeff", BleProtocol.ParseToken(pair));
    }

    [Fact]
    public void ParsesHeartbeatBatteryAndCharging()
    {
        var packet = BleProtocol.Parse(new byte[] { 1, 0x40, 2, 64, 1 });
        Assert.Equal(2, packet.Payload[0]);
        Assert.Equal(64, packet.Payload[1]);
        Assert.True((packet.Payload[2] & 1) == 1);
    }

    [Fact]
    public void RejectsShortAndWrongVersion()
    {
        Assert.Throws<InvalidDataException>(() => BleProtocol.Parse(new byte[] { 1 }));
        Assert.Throws<InvalidDataException>(() => BleProtocol.Parse(new byte[] { 9, 0x10, 0, 0, 0, 0 }));
    }

    [Fact]
    public void PairRequestCapsNameAt16Utf8Bytes()
    {
        var bytes = BleProtocol.PairRequest("00112233445566778899aabbccddeeff", "DESKTOP-0123456789");
        Assert.Equal(2 + 16 + 16, bytes.Length);

        var emoji = string.Concat(Enumerable.Repeat("\U0001F680", 6));
        var emojiBytes = BleProtocol.PairRequest("00112233445566778899aabbccddeeff", emoji);
        Assert.True(emojiBytes.Length <= 2 + 16 + 16);
        Assert.Equal(string.Concat(Enumerable.Repeat("\U0001F680", 4)), BleProtocol.ParseName(BleProtocol.Parse(emojiBytes)));
    }

    [Fact]
    public void ParsesWatchHeartbeatNameAndKeepsLegacyPayload()
    {
        var legacy = BleProtocol.Parse(new byte[] { 1, 0x40, 2, 64, 1 });
        var legacyBeat = BleProtocol.ParseWatchHeartbeat(legacy);
        Assert.Equal(2, legacyBeat.Sensitivity);
        Assert.Equal(64, legacyBeat.BatteryPercent);
        Assert.True(legacyBeat.Charging);
        Assert.Null(legacyBeat.WatchName);

        var namedRaw = new byte[] { 1, 0x40, 2, 64, 1 }.Concat(Encoding.UTF8.GetBytes("Galaxy Watch")).ToArray();
        var named = BleProtocol.ParseWatchHeartbeat(BleProtocol.Parse(namedRaw));
        Assert.Equal("Galaxy Watch", named.WatchName);

        Assert.Throws<InvalidDataException>(
            () => BleProtocol.ParseWatchHeartbeat(BleProtocol.Parse(new byte[] { 1, 0x40, 2, 64 })));
    }

    [Fact]
    public void HeartbeatAckCarriesOptionalPcName()
    {
        Assert.Equal(new byte[] { 1, 0x41 }, BleProtocol.HeartbeatAck());
        var named = BleProtocol.HeartbeatAck("Desk PC");
        Assert.Equal(new byte[] { 1, 0x41 }, named[..2]);
        Assert.Equal("Desk PC", Encoding.UTF8.GetString(named, 2, named.Length - 2));
    }

    [Fact]
    public void MatchesOnlyOrbitServiceUuid()
    {
        var service = new Guid(PcUuid.Service);
        Assert.True(BleProtocol.MatchesOrbitService(new[] { Guid.NewGuid(), service }));
        Assert.False(BleProtocol.MatchesOrbitService(new[] { Guid.NewGuid() }));
        Assert.False(BleProtocol.MatchesOrbitService(Array.Empty<Guid>()));
    }

    [Fact]
    public void ParsesUnpair()
    {
        var packet = BleProtocol.Parse(new byte[] { 1, 0x34 });
        Assert.Equal(PcOpcode.Unpair, packet.Opcode);
    }

    [Fact]
    public void ParsesClicksAndRejectsMalformed()
    {
        Assert.False(BleProtocol.ParseClick(BleProtocol.Parse(new byte[] { 1, 0x11, 1 })));
        Assert.True(BleProtocol.ParseClick(BleProtocol.Parse(new byte[] { 1, 0x11, 2 })));
        Assert.Throws<InvalidDataException>(
            () => BleProtocol.ParseClick(BleProtocol.Parse(new byte[] { 1, 0x11 })));
        Assert.Throws<InvalidDataException>(
            () => BleProtocol.ParseClick(BleProtocol.Parse(new byte[] { 1, 0x11, 3 })));
    }

    [Fact]
    public void ParseNameCapsAtSixteenBytes()
    {
        var payload = new byte[16]
            .Concat(Encoding.UTF8.GetBytes("DESKTOP-0123456789"))
            .ToArray();
        var packet = BleProtocol.Parse(new byte[] { 1, 0x31 }.Concat(payload).ToArray());
        Assert.Equal("DESKTOP-01234567", BleProtocol.ParseName(packet));
    }

    [Fact]
    public void ParsesAbsoluteMouseButtonAndTextStatus()
    {
        var absolute = BleProtocol.Parse(new byte[] { 1, 0x12, 0x80, 0x00, 0x7F, 0xFF });
        Assert.Equal((32768, 32767), BleProtocol.ParseMouseAbsolute(absolute));

        var down = BleProtocol.Parse(new byte[] { 1, 0x13, 1, 1 });
        Assert.Equal((false, true), BleProtocol.ParseMouseButton(down));
        var up = BleProtocol.Parse(new byte[] { 1, 0x13, 2, 0 });
        Assert.Equal((true, false), BleProtocol.ParseMouseButton(up));
        Assert.Throws<InvalidDataException>(
            () => BleProtocol.ParseMouseButton(BleProtocol.Parse(new byte[] { 1, 0x13, 3, 0 })));

        Assert.Equal(new byte[] { 1, 0x42, 3 }, BleProtocol.TextStatusPacket(3));
    }

    [Fact]
    public void ParsesWheelDeltaAndRejectsShortPacket()
    {
        var down = BleProtocol.Parse(new byte[] { 1, 0x14, 0xFF, 0x88 });
        Assert.Equal(-120, BleProtocol.ParseMouseWheel(down));

        var up = BleProtocol.Parse(new byte[] { 1, 0x14, 0x00, 0xF0 });
        Assert.Equal(240, BleProtocol.ParseMouseWheel(up));

        Assert.Throws<InvalidDataException>(
            () => BleProtocol.ParseMouseWheel(BleProtocol.Parse(new byte[] { 1, 0x14, 0x00 })));
    }

    [Fact]
    public void ParsesTextChunkPacket()
    {
        var utf8 = Encoding.UTF8.GetBytes("नमस्ते");
        var raw = new byte[] { 1, 0x53, 0x00, 0x05, 0x00, 0x00, 0x00, 0x01 }
            .Concat(utf8)
            .ToArray();
        var chunk = BleProtocol.ParseTextChunk(BleProtocol.Parse(raw));
        Assert.Equal(5, chunk.Session);
        Assert.Equal(0, chunk.Sequence);
        Assert.Equal(1, chunk.TotalChunks);
        Assert.Equal("नमस्ते", Encoding.UTF8.GetString(chunk.Data));
    }

    [Fact]
    public void KnowsOnlyTheAllowedCommands()
    {
        Assert.True(PcCommands.IsKnown("LOCK_PC"));
        Assert.True(PcCommands.IsKnown(PcCommands.FindPc));
        Assert.False(PcCommands.IsKnown("lock_pc"));
        Assert.False(PcCommands.IsKnown("UNKNOWN"));
    }

    [Fact]
    public void NowPlayingPacketStaysInsideTheMtu()
    {
        var packet = BleProtocol.NowPlayingPacket(
            new string('T', 200),
            new string('A', 200),
            playing: true,
            mtu: 247);

        Assert.Equal(1, packet[0]);
        Assert.Equal((byte)PcOpcode.NowPlaying, packet[1]);
        Assert.True(packet.Length <= 247 - 3);

        using var doc = System.Text.Json.JsonDocument.Parse(
            Encoding.UTF8.GetString(packet, 2, packet.Length - 2));
        Assert.True(doc.RootElement.TryGetProperty("title", out var title));
        Assert.Equal(160, title.GetString()!.Length);
        Assert.True(doc.RootElement.GetProperty("playing").GetBoolean());

        var shortPacket = BleProtocol.NowPlayingPacket("Song", "Artist", playing: false, mtu: 247);
        using var shortDoc = System.Text.Json.JsonDocument.Parse(
            Encoding.UTF8.GetString(shortPacket, 2, shortPacket.Length - 2));
        Assert.Equal("Song", shortDoc.RootElement.GetProperty("title").GetString());
        Assert.Equal("Artist", shortDoc.RootElement.GetProperty("artist").GetString());

        // A tiny MTU cannot carry even a one-letter title, so the watch is told nothing is playing.
        var tiny = BleProtocol.NowPlayingPacket("Song", "Artist", playing: true, mtu: 40);
        Assert.Equal("{}", Encoding.UTF8.GetString(tiny, 2, tiny.Length - 2));

        var empty = BleProtocol.NowPlayingPacket(null, null, playing: false, mtu: 247);
        Assert.Equal("{}", Encoding.UTF8.GetString(empty, 2, empty.Length - 2));
    }
}
