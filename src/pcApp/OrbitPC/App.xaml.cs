using System.IO;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using OrbitPC.Config;
using OrbitPC.Tray;

namespace OrbitPC;

public partial class App : System.Windows.Application
{
    private Mutex? _mutex;
    private bool _ownsMutex;
    private TrayIcon? _tray;

    public static bool IsQuitting { get; set; }

    protected override void OnStartup(StartupEventArgs e)
    {
        _mutex = new Mutex(true, "OrbitPC.SingleInstance", out _ownsMutex);
        if (!_ownsMutex)
        {
            System.Windows.MessageBox.Show("Orbit is already running.", "Orbit");
            Shutdown();
            return;
        }

        base.OnStartup(e);

        var root = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "Orbit");
        var configPath = Path.Combine(root, "config.json");
        var isFirstRun = !File.Exists(configPath);

        Log.Init(Path.Combine(root, "orbit.log"));
        var store = new ConfigStore(configPath);
        var config = store.Load();
        if (isFirstRun || Autostart.IsEnabled()) Autostart.SetEnabled(true);

        var window = new MainWindow(store, config);
        MainWindow = window;
        _tray = new TrayIcon(window);
        var trayOnly = e.Args.Contains("--tray", StringComparer.OrdinalIgnoreCase);
        if (trayOnly)
        {
            // Loaded never fires for a window that is never shown, so the link has to be
            // started explicitly. This is the autostart path.
            _ = window.BeginStartupAsync();
        }
        else
        {
            window.Show();
        }

        Log.Write($"Orbit started. Paired={config.Paired}, FirstRun={isFirstRun}, Tray={trayOnly}.");
    }

    protected override void OnExit(ExitEventArgs e)
    {
        _tray?.Dispose();
        if (_ownsMutex)
        {
            try
            {
                _mutex?.ReleaseMutex();
            }
            catch
            {
                // The mutex may already be released during shutdown.
            }
        }

        _mutex?.Dispose();
        base.OnExit(e);
    }
}
