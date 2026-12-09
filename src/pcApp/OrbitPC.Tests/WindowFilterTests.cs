using OrbitPC.Windows;
using Xunit;

namespace OrbitPC.Tests;

public class WindowFilterTests
{
    [Fact]
    public void IncludesNormalVisibleTitledWindow()
    {
        Assert.True(WindowFilter.IsClosable(true, true, false, 42, 7, 9, "Notepad"));
    }

    [Fact]
    public void SkipsOwnShellUntitledInvisibleAndToolWindows()
    {
        Assert.False(WindowFilter.IsClosable(true, true, false, 7, 7, 9, "Orbit"));
        Assert.False(WindowFilter.IsClosable(true, true, false, 9, 7, 9, "Shell_TrayWnd"));
        Assert.False(WindowFilter.IsClosable(true, false, false, 42, 7, 9, "Notepad"));
        Assert.False(WindowFilter.IsClosable(false, true, false, 42, 7, 9, "Notepad"));
        Assert.False(WindowFilter.IsClosable(true, true, true, 42, 7, 9, "Notepad"));
    }
}
