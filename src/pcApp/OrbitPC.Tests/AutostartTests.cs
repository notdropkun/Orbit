using OrbitPC.Config;
using Xunit;

namespace OrbitPC.Tests;

public class AutostartTests
{
    [Fact]
    public void BuildCommandQuotesThePathAndPassesTray()
    {
        Assert.Equal(
            "\"C:\\Program Files\\Orbit\\Orbit.exe\" --tray",
            Autostart.BuildCommand("C:\\Program Files\\Orbit\\Orbit.exe"));
    }
}
