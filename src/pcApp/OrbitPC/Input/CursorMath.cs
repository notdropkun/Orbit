namespace OrbitPC.Input;

/// <summary>
/// Converts cursor deltas into SendInput absolute coordinates over the whole
/// virtual desktop. Absolute injection bypasses the Windows "enhance pointer
/// precision" acceleration curve, so the watch's gain stays predictable.
/// </summary>
public static class CursorMath
{
    public static (int X, int Y) Step(
        int cursorX,
        int cursorY,
        int dx,
        int dy,
        int left,
        int top,
        int width,
        int height)
    {
        var maxX = left + Math.Max(1, width) - 1;
        var maxY = top + Math.Max(1, height) - 1;
        return (
            Math.Clamp(cursorX + dx, left, maxX),
            Math.Clamp(cursorY + dy, top, maxY));
    }

    public static (int Nx, int Ny) ToAbsolute(
        int x,
        int y,
        int left,
        int top,
        int width,
        int height)
    {
        if (width <= 1 || height <= 1) return (0, 0);
        var nx = (int)Math.Round((x - left) * 65535.0 / (width - 1));
        var ny = (int)Math.Round((y - top) * 65535.0 / (height - 1));
        return (Math.Clamp(nx, 0, 65535), Math.Clamp(ny, 0, 65535));
    }
}
