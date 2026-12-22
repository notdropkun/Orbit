using System.Collections.Generic;
using OrbitPC.Ble;
using Xunit;

namespace OrbitPC.Tests;

public class CommandRouterTests
{
    [Fact]
    public void DispatchesKnownCommandsAndRejectsUnknown()
    {
        var calls = new List<string>();
        var router = new CommandRouter(
            playPause: () => calls.Add("play"),
            next: () => calls.Add("next"),
            previous: () => calls.Add("prev"),
            closeAll: () => { calls.Add("close"); return 3; },
            minimizeAll: () => calls.Add("min"),
            lockPc: () => calls.Add("lock"));

        Assert.True(router.Handle("MEDIA_NEXT"));
        Assert.True(router.Handle("CLOSE_ALL_PC"));
        Assert.False(router.Handle("DELETE_EVERYTHING"));
        Assert.Equal(new[] { "next", "close" }, calls);
    }

    [Fact]
    public void ReportsCloseAllCount()
    {
        var counts = new List<int>();
        var router = new CommandRouter(
            playPause: () => { },
            next: () => { },
            previous: () => { },
            closeAll: () => 4,
            minimizeAll: () => { },
            lockPc: () => { });
        router.CloseAllCompleted += counts.Add;

        Assert.True(router.Handle("CLOSE_ALL_PC"));
        Assert.Equal(new[] { 4 }, counts);
    }

    [Fact]
    public void RoutesGetAndOpenPcAppCommandsSafely()
    {
        var requestedApps = false;
        string? openedId = null;
        var router = new CommandRouter(
            playPause: () => { },
            next: () => { },
            previous: () => { },
            closeAll: () => 0,
            minimizeAll: () => { },
            lockPc: () => { },
            getApps: () => requestedApps = true,
            openApp: id =>
            {
                openedId = id;
                return id == "deadbeef";
            });

        Assert.True(router.Handle(PcCommands.GetApps));
        Assert.True(requestedApps);
        Assert.True(router.Handle("OPEN_PC_APP:deadbeef"));
        Assert.Equal("deadbeef", openedId);
        Assert.False(router.Handle("OPEN_PC_APP:"));
        Assert.False(router.Handle("OPEN_PC_APP:unknown"));
    }

    [Fact]
    public void RoutesFindPcOnlyWhenTheHandlerIsWired()
    {
        var found = false;
        var router = new CommandRouter(
            playPause: () => { },
            next: () => { },
            previous: () => { },
            closeAll: () => 0,
            minimizeAll: () => { },
            lockPc: () => { },
            findPc: () => found = true);

        Assert.True(router.Handle(PcCommands.FindPc));
        Assert.True(found);

        var withoutHandler = new CommandRouter(
            playPause: () => { },
            next: () => { },
            previous: () => { },
            closeAll: () => 0,
            minimizeAll: () => { },
            lockPc: () => { });
        Assert.False(withoutHandler.Handle(PcCommands.FindPc));
    }

    [Fact]
    public void FiltersNonLaunchableEntriesAndChunksAppsJson()
    {
        Assert.True(OrbitPC.Windows.PcAppRegistry.IsLaunchableCandidate("Notepad", "Microsoft.WindowsNotepad_8wekyb3d8bbwe!App"));
        Assert.False(OrbitPC.Windows.PcAppRegistry.IsLaunchableCandidate("Uninstall Foo", @"C:\Foo\unins000.exe"));
        Assert.False(OrbitPC.Windows.PcAppRegistry.IsLaunchableCandidate("Visit Website", "https://example.com"));

        var id1 = OrbitPC.Windows.PcAppRegistry.MakeId("AppA");
        var id2 = OrbitPC.Windows.PcAppRegistry.MakeId("AppA");
        Assert.Equal(8, id1.Length);
        Assert.Equal(id1, id2);

        var registry = new OrbitPC.Windows.PcAppRegistry();
        var json = registry.ToCompactJson(new[]
        {
            new OrbitPC.Windows.PcAppEntry(id1, "Notepad", "AppA"),
            new OrbitPC.Windows.PcAppEntry("12345678", "Spotify", "AppB"),
        });
        var chunks = BleProtocol.PcAppsChunks(session: 9, json: json, mtu: 30);
        Assert.True(chunks.Count > 1);
        Assert.All(chunks, pkt => Assert.Equal((byte)PcOpcode.PcAppsChunk, pkt[1]));
    }
}
