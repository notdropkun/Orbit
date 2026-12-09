using OrbitPC.Input;
using Xunit;

namespace OrbitPC.Tests;

public class MouseAccumulatorTests
{
    [Fact]
    public void KeepsFractionalRemainder()
    {
        var accumulator = new MouseAccumulator(0.5);
        Assert.Equal((0, 0), accumulator.Add(1, 0));
        Assert.Equal((1, 0), accumulator.Add(1, 0));
    }

    [Fact]
    public void ClampsToShortRange()
    {
        var accumulator = new MouseAccumulator();
        Assert.Equal(((int)short.MaxValue, (int)short.MinValue), accumulator.Add(100_000, -100_000));
        Assert.Equal((0, 0), accumulator.Add(0, 0));
    }

    [Fact]
    public void ResetDropsRemainder()
    {
        var accumulator = new MouseAccumulator(0.5);
        accumulator.Add(1, 1);
        accumulator.Reset();
        Assert.Equal((0, 0), accumulator.Add(0, 0));
        Assert.Equal((1, 1), accumulator.Add(2, 2));
    }
}
