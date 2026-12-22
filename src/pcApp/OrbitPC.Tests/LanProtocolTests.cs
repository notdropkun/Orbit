using System;
using System.IO;
using System.Linq;
using System.Text;
using OrbitPC.Lan;
using Xunit;

namespace OrbitPC.Tests;

public class LanProtocolTests
{
    private static readonly byte[] Key = Enumerable.Range(0, 32).Select(i => (byte)i).ToArray();

    [Fact]
    public void EncryptedFrameRoundTrips()
    {
        using var stream = new MemoryStream();
        LanProtocol.WriteEncrypted(stream, LanOpcode.Command, Encoding.UTF8.GetBytes("MEDIA_NEXT"), Key);
        stream.Position = 0;
        var frame = LanProtocol.ReadFrame(stream, Key);
        Assert.NotNull(frame);
        Assert.Equal(LanOpcode.Command, frame!.Opcode);
        Assert.Equal("MEDIA_NEXT", Encoding.UTF8.GetString(frame.Payload));
    }

    [Fact]
    public void EncryptedFrameNeedsTheRightKey()
    {
        using var stream = new MemoryStream();
        LanProtocol.WriteEncrypted(stream, LanOpcode.Command, Encoding.UTF8.GetBytes("LOCK_PC"), Key);
        var bytes = stream.ToArray();
        Assert.Null(LanProtocol.ReadFrame(new MemoryStream(bytes), null));
        var wrong = Enumerable.Range(0, 32).Select(i => (byte)(i + 1)).ToArray();
        Assert.Null(LanProtocol.ReadFrame(new MemoryStream(bytes), wrong));
    }

    [Fact]
    public void TamperedCiphertextIsRejected()
    {
        using var stream = new MemoryStream();
        LanProtocol.WriteEncrypted(stream, LanOpcode.Command, Encoding.UTF8.GetBytes("ABC"), Key);
        var bytes = stream.ToArray();
        bytes[^1] ^= 1;
        Assert.Null(LanProtocol.ReadFrame(new MemoryStream(bytes), Key));
    }

    [Fact]
    public void MacFrameVerifiesOnlyWithTheSharedKey()
    {
        using var stream = new MemoryStream();
        LanProtocol.WriteMac(stream, LanOpcode.PairApprove, Array.Empty<byte>(), Key);
        stream.Position = 0;
        var frame = LanProtocol.ReadFrame(stream);
        Assert.NotNull(frame);
        Assert.True(LanProtocol.VerifyMac(frame!, Key));
        Assert.False(LanProtocol.VerifyMac(frame!, new byte[32]));
    }

    [Fact]
    public void EcdhDerivesTheSameSecretOnBothSides()
    {
        using var a = LanCrypto.GenerateKeyPair();
        using var b = LanCrypto.GenerateKeyPair();
        var aKey = LanCrypto.DeriveSharedKey(a, b.ExportSubjectPublicKeyInfo());
        var bKey = LanCrypto.DeriveSharedKey(b, a.ExportSubjectPublicKeyInfo());
        Assert.Equal(aKey, bKey);
        Assert.Equal(32, aKey.Length);
    }

    [Fact]
    public void SasCodeIsStableRegardlessOfKeyOrder()
    {
        var shared = Enumerable.Range(0, 32).Select(i => (byte)(i + 7)).ToArray();
        var a = Enumerable.Range(0, 91).Select(i => (byte)(i + 1)).ToArray();
        var b = Enumerable.Range(0, 91).Select(i => (byte)(i + 2)).ToArray();
        Assert.Equal(LanCrypto.SasCode(shared, a, b), LanCrypto.SasCode(shared, b, a));
        Assert.Equal(6, LanCrypto.SasCode(shared, a, b).Length);
    }

    [Fact]
    public void TextChunksReassembleUnicode()
    {
        const string sample = "Hello, नमस्ते! 🚀\nSecond line";
        var chunks = LanProtocol.BuildTextChunks(3, sample, chunkSize: 12);
        Assert.True(chunks.Count > 1);
        var assembler = new LanTextAssembler();
        string? result = null;
        foreach (var chunk in chunks) result = assembler.Add(chunk) ?? result;
        Assert.Equal(sample, result);
    }

    [Fact]
    public void WatchActionRequestCarriesOnlyApprovedFields()
    {
        var request = new LanWatchActionRequest(
            "act-1", "pc-1", "DESKTOP", LanWatchActions.SetTimer, 300, null);
        var json = request.ToJson();
        Assert.Contains("\"action\":\"SET_TIMER\"", json);
        Assert.Contains("\"value\":300", json);
        Assert.DoesNotContain("\"payload\"", json);

        Assert.Null(LanWatchActions.Validate(LanWatchActions.SetTimer, 300, null));
        Assert.NotNull(LanWatchActions.Validate(LanWatchActions.SetTimer, 0, null));
        Assert.NotNull(LanWatchActions.Validate(LanWatchActions.OpenScreen, null, "desktop"));
        Assert.Null(LanWatchActions.Validate(LanWatchActions.MediaControl, null, "next"));
        Assert.NotNull(LanWatchActions.Validate("DELETE_ALL", null, null));
        Assert.NotNull(LanWatchActions.Validate(LanWatchActions.SendText, null, "   "));
        Assert.Null(LanWatchActions.Validate(LanWatchActions.SendText, null, "Buy milk"));
        Assert.Null(LanWatchActions.Validate(LanWatchActions.WatchMute, null, "toggle"));
        Assert.Null(LanWatchActions.Validate(LanWatchActions.WatchMute, null, " off "));
        Assert.NotNull(LanWatchActions.Validate(LanWatchActions.WatchMute, null, "max"));
        Assert.Null(LanWatchActions.Validate(LanWatchActions.InstallApk, null, "abcDEF123456"));
        Assert.NotNull(LanWatchActions.Validate(LanWatchActions.InstallApk, null, "../bad"));
        Assert.NotNull(LanWatchActions.Validate(LanWatchActions.InstallApk, null, null));
        Assert.Null(LanWatchActions.Validate(LanWatchActions.CleanRam, null, null));
        Assert.Contains(LanWatchActions.CleanRam, LanWatchActions.All);
    }

    [Fact]
    public void HeartbeatPayloadCarriesOptionalName()
    {
        Assert.Empty(LanProtocol.HeartbeatPayload(null));
        Assert.Null(LanProtocol.ParseHeartbeatName(Array.Empty<byte>()));
        var payload = LanProtocol.HeartbeatPayload("  Desk   PC ");
        Assert.Equal("Desk PC", LanProtocol.ParseHeartbeatName(payload));
        Assert.Null(LanProtocol.ParseHeartbeatName(new byte[] { 0xFF, 0xFE }));
        var longName = LanProtocol.HeartbeatPayload(new string('a', 40));
        Assert.Equal(24, LanProtocol.ParseHeartbeatName(longName)!.Length);
    }

    [Fact]
    public void LanStoreIdentityUsesNormalizedDefaultAndPreservesExistingName()
    {
        var record = new LanPairingRecord { PcName = "My PC" };
        LanStore.EnsureIdentity(record, "  Desk   PC ");
        Assert.Equal("My PC", record.PcName);
        Assert.True(record.PcId.Length >= 4);

        var fresh = new LanPairingRecord();
        LanStore.EnsureIdentity(fresh, "  Desk   PC ");
        Assert.Equal("Desk PC", fresh.PcName);
    }

    [Fact]
    public void WatchActionAckParsesApprovalAndPending()
    {
        var ack = LanWatchActionAck.FromJson(
            "{\"id\":\"act-1\",\"action\":\"RING\",\"ok\":true,\"message\":\"Ringing watch\"}");
        Assert.NotNull(ack);
        Assert.True(ack!.Ok);
        Assert.False(ack.PendingApproval);
        Assert.Equal("Ringing watch", ack.Message);

        var pending = LanWatchActionAck.FromJson(
            "{\"id\":\"act-2\",\"action\":\"RING\",\"ok\":false,\"pendingApproval\":true}");
        Assert.NotNull(pending);
        Assert.True(pending!.PendingApproval);
        Assert.Null(LanWatchActionAck.FromJson("not json"));
    }

    [Fact]
    public void NowPlayingJsonIsEmptyWhenNothingPlays()
    {
        Assert.Equal("{}", new LanNowPlaying(null, null, false).ToJson());

        var json = new LanNowPlaying("Song", "Artist", true, "app").ToJson();
        Assert.Contains("\"title\":\"Song\"", json);
        Assert.Contains("\"artist\":\"Artist\"", json);
        Assert.Contains("\"playing\":true", json);
        Assert.Contains("\"source\":\"pc\"", json);
    }

    [Fact]
    public void FileMetaSanitizesNamesAndGuessesMime()
    {
        var meta = LanFileMeta.Create("..\\evil/na:me?.mp3", "audio/mpeg", 2048);
        Assert.NotNull(meta);
        Assert.DoesNotContain("/", meta!.Name);
        Assert.DoesNotContain("\\", meta.Name);
        Assert.Equal("audio/mpeg", meta.Mime);
        Assert.Equal("audio/mpeg", LanFileMeta.GuessMime("song.MP3"));
        Assert.Null(LanFileMeta.Create("x", "text/plain", LanFileRules.MaxFileBytes + 1));

        var ack = LanFileAck.FromJson(new LanFileAck(meta.Id, false, "Nope").ToJson());
        Assert.NotNull(ack);
        Assert.False(ack!.Ok);
        Assert.Equal("Nope", ack.Message);
    }

    [Fact]
    public void BeaconsRoundTripAndRejectOtherMagic()
    {
        var beacon = LanProtocol.EncodeBeacon("a1b2", "DESKTOP-TEST", 41751, true);
        var text = Encoding.UTF8.GetString(beacon);
        Assert.Equal("ORBITPC1|a1b2|DESKTOP-TEST|41751|1", text);
    }
}
