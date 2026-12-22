namespace OrbitPC.Ble;

public static class PcCommands
{
    public const string MediaPlayPause = "MEDIA_PLAY_PAUSE";
    public const string MediaNext = "MEDIA_NEXT";
    public const string MediaPrev = "MEDIA_PREV";
    public const string CloseAll = "CLOSE_ALL_PC";
    public const string MinimizeAll = "MINIMIZE_ALL_PC";
    public const string Lock = "LOCK_PC";
    public const string FindPc = "FIND_PC";
    public const string GetApps = "GET_PC_APPS";
    public const string OpenAppPrefix = "OPEN_PC_APP:";

    private static readonly HashSet<string> Known = new(StringComparer.Ordinal)
    {
        MediaPlayPause,
        MediaNext,
        MediaPrev,
        CloseAll,
        MinimizeAll,
        Lock,
        FindPc,
    };

    public static bool IsKnown(string command) => Known.Contains(command);
}
