using OrbitPC.Input;
using Xunit;

namespace OrbitPC.Tests;

public class CursorMathTests
{
    [Fact]
    public void MapsCornersToTheFullRange()
    {
        Assert.Equal((0, 0), CursorMath.ToAbsolute(0, 0, 0, 0, 1920, 1080));
        Assert.Equal((65535, 65535), CursorMath.ToAbsolute(1919, 1079, 0, 0, 1920, 1080));
    }

    [Fact]
    public void AccountsForAMonitorLeftOfThePrimary()
    {
        // Virtual desktop spans x = -1920..1919.
        Assert.Equal((0, 0), CursorMath.ToAbsolute(-1920, 0, -1920, 0, 3840, 1080));
        var (mid, _) = CursorMath.ToAbsolute(0, 0, -1920, 0, 3840, 1080);
        Assert.InRange(mid, 32760, 32776);
        Assert.Equal((65535, 0), CursorMath.ToAbsolute(1919, 0, -1920, 0, 3840, 1080));
    }

    [Fact]
    public void StepClampsInsideTheVirtualDesktop()
    {
        Assert.Equal((0, 0), CursorMath.Step(10, 10, -100, -100, 0, 0, 1920, 1080));
        Assert.Equal((1919, 1079), CursorMath.Step(1900, 1060, 100, 100, 0, 0, 1920, 1080));
    }

    [Fact]
    public void StepStartsFromNegativeOrigins()
    {
        Assert.Equal((-1920, 0), CursorMath.Step(-1910, 10, -100, -100, -1920, 0, 3840, 1080));
    }
}
