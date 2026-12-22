using System;
using System.IO;
using OrbitPC.Config;
using Xunit;

namespace OrbitPC.Tests;

public class ConfigStoreTests
{
    [Fact]
    public void RoundTripsPairedWatch()
    {
        var path = Path.Combine(Path.GetTempPath(), $"orbit-{Guid.NewGuid():N}.json");
        var store = new ConfigStore(path);
        store.Save(new OrbitConfig { WatchName = "Watch6", TokenHex = "abc", Sensitivity = 2 });
        var loaded = store.Load();
        Assert.Equal("Watch6", loaded.WatchName);
        Assert.Equal("abc", loaded.TokenHex);
        Assert.Equal(2, loaded.Sensitivity);
        Assert.True(loaded.Paired);
    }

    [Fact]
    public void MissingFileReturnsDefaults()
    {
        var store = new ConfigStore(Path.Combine(Path.GetTempPath(), $"orbit-{Guid.NewGuid():N}.json"));
        Assert.False(store.Load().Paired);
        Assert.Equal(1, store.Load().Sensitivity);
    }

    [Fact]
    public void PreservesPairingWhenLegacyVoiceFieldsExist()
    {
        var path = Path.Combine(Path.GetTempPath(), $"orbit-{Guid.NewGuid():N}.json");
        File.WriteAllText(path,
            """
            {
              "WatchName": "Galaxy Watch6 Classic",
              "TokenHex": "00112233445566778899aabbccddeeff",
              "Sensitivity": 2,
              "VoiceKeyProtected": "protected-legacy",
              "TranscriptionModel": "whisper-1",
              "VoiceConsent": true
            }
            """);

        var loaded = new ConfigStore(path).Load();

        Assert.Equal("Galaxy Watch6 Classic", loaded.WatchName);
        Assert.Equal("00112233445566778899aabbccddeeff", loaded.TokenHex);
        Assert.Equal(2, loaded.Sensitivity);
        Assert.True(loaded.Paired);
    }

    [Fact]
    public void RoundTripsPcNameAndKeepsMissingAsNull()
    {
        var path = Path.Combine(Path.GetTempPath(), $"orbit-{Guid.NewGuid():N}.json");
        var store = new ConfigStore(path);
        store.Save(new OrbitConfig { PcName = "Desk PC", WatchName = "Watch6" });
        Assert.Equal("Desk PC", store.Load().PcName);

        File.WriteAllText(path, """{"WatchName":"Old","TokenHex":"abc"}""");
        Assert.Null(store.Load().PcName);
        Assert.Equal("Old", store.Load().WatchName);
    }
}
