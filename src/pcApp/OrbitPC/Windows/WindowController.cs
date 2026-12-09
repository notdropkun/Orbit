using System.Runtime.InteropServices;
using System.Text;

namespace OrbitPC.Windows;

public sealed class WindowController
{
    private const int GwlExStyle = -20;
    private const long WsExToolWindow = 0x00000080;
    private const uint WmClose = 0x0010;

    private delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);

    public int CloseAll()
    {
        var ownProcess = (uint)Environment.ProcessId;
        var shellProcess = ShellProcessId();
        var closed = 0;

        EnumWindows((hWnd, _) =>
        {
            if (!IsWindowVisible(hWnd)) return true;

            var length = GetWindowTextLength(hWnd);
            if (length == 0) return true;
            var title = new StringBuilder(length + 1);
            GetWindowText(hWnd, title, title.Capacity);

            var className = new StringBuilder(256);
            GetClassName(hWnd, className, className.Capacity);

            var isToolWindow = (GetWindowLongPtr(hWnd, GwlExStyle).ToInt64() & WsExToolWindow) != 0;
            GetWindowThreadProcessId(hWnd, out var processId);

            if (!WindowFilter.IsClosable(
                    true,
                    true,
                    isToolWindow,
                    processId,
                    ownProcess,
                    shellProcess,
                    className.ToString()))
            {
                return true;
            }

            if (PostMessage(hWnd, WmClose, IntPtr.Zero, IntPtr.Zero)) closed++;
            return true;
        }, IntPtr.Zero);

        Log.Write($"Close all sent WM_CLOSE to {closed} window(s).");
        return closed;
    }

    public void MinimizeAll()
    {
        try
        {
            var shellType = Type.GetTypeFromProgID("Shell.Application");
            if (shellType is null)
            {
                Log.Write("Minimize all failed: Shell.Application is unavailable.");
                return;
            }

            dynamic shell = Activator.CreateInstance(shellType)!;
            shell.MinimizeAll();
            Log.Write("Minimized all windows.");
        }
        catch (Exception ex)
        {
            Log.Write($"Minimize all failed: {ex.Message}");
        }
    }

    public void Lock()
    {
        if (LockWorkStation()) Log.Write("Workstation locked.");
        else Log.Write($"Lock failed with error {Marshal.GetLastWin32Error()}.");
    }

    private static uint ShellProcessId()
    {
        var shell = GetShellWindow();
        if (shell == IntPtr.Zero) return 0;
        GetWindowThreadProcessId(shell, out var processId);
        return processId;
    }

    [DllImport("user32.dll")]
    private static extern bool EnumWindows(EnumWindowsProc callback, IntPtr lParam);

    [DllImport("user32.dll")]
    private static extern bool IsWindowVisible(IntPtr hWnd);

    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    private static extern int GetWindowText(IntPtr hWnd, StringBuilder text, int count);

    [DllImport("user32.dll")]
    private static extern int GetWindowTextLength(IntPtr hWnd);

    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    private static extern int GetClassName(IntPtr hWnd, StringBuilder name, int count);

    [DllImport("user32.dll")]
    private static extern IntPtr GetWindowLongPtr(IntPtr hWnd, int index);

    [DllImport("user32.dll")]
    private static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint processId);

    [DllImport("user32.dll")]
    private static extern IntPtr GetShellWindow();

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool PostMessage(IntPtr hWnd, uint message, IntPtr wParam, IntPtr lParam);

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool LockWorkStation();
}
