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
    public void KnowsOnlyTheSixCommands()
    {
        Assert.True(PcCommands.IsKnown("LOCK_PC"));
        Assert.False(PcCommands.IsKnown("lock_pc"));
        Assert.False(PcCommands.IsKnown("UNKNOWN"));
    }
}
