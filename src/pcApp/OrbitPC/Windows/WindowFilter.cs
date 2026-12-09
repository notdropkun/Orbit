namespace OrbitPC.Windows;

public static class WindowFilter
{
    private static readonly HashSet<string> ShellClasses = new(StringComparer.OrdinalIgnoreCase)
    {
        "Progman",
        "WorkerW",
        "Shell_TrayWnd",
        "Shell_SecondaryTrayWnd",
    };

    public static bool IsClosable(
        bool visible,
        bool hasTitle,
        bool isToolWindow,
        uint processId,
        uint ownProcessId,
        uint shellProcessId,
        string className)
    {
        if (!visible || !hasTitle || isToolWindow) return false;
        if (processId == ownProcessId || processId == shellProcessId) return false;
        return !ShellClasses.Contains(className);
    }
}
