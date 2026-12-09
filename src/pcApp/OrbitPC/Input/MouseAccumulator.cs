namespace OrbitPC.Input;

public sealed class MouseAccumulator
{
    private readonly double _scale;
    private double _x;
    private double _y;

    public MouseAccumulator(double scale = 1.0) => _scale = scale;

    public (int Dx, int Dy) Add(int dx, int dy)
    {
        _x += dx * _scale;
        _y += dy * _scale;
        var outX = (int)Math.Clamp(Math.Truncate(_x), short.MinValue, short.MaxValue);
        var outY = (int)Math.Clamp(Math.Truncate(_y), short.MinValue, short.MaxValue);
        _x -= Math.Truncate(_x);
        _y -= Math.Truncate(_y);
        return (outX, outY);
    }

    public void Reset()
    {
        _x = 0;
        _y = 0;
    }
}
