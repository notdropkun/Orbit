using System.Windows;

namespace OrbitInstaller;

public partial class App : System.Windows.Application
{
    protected override void OnStartup(StartupEventArgs e)
    {
        if (e.Args.Any(a => string.Equals(a, "--uninstall", StringComparison.OrdinalIgnoreCase)))
        {
            var quiet = e.Args.Any(a => string.Equals(a, "--quiet", StringComparison.OrdinalIgnoreCase));
            try
            {
                InstallerCore.Uninstall();
                if (!quiet)
                {
                    System.Windows.MessageBox.Show(
                        "Orbit has been uninstalled from this PC.",
                        "Orbit Setup",
                        MessageBoxButton.OK,
                        MessageBoxImage.Information);
                }
            }
            catch (Exception ex)
            {
                if (!quiet)
                {
                    System.Windows.MessageBox.Show(
                        $"Uninstall failed: {ex.Message}",
                        "Orbit Setup",
                        MessageBoxButton.OK,
                        MessageBoxImage.Error);
                }
            }
            Shutdown();
            return;
        }

        if (e.Args.Any(a => string.Equals(a, "--silent", StringComparison.OrdinalIgnoreCase)))
        {
            try
            {
                var options = new InstallOptions(
                    InstallDir: InstallerCore.DefaultInstallDir,
                    CreateStartMenu: true,
                    CreateDesktop: true,
                    EnableStartup: true,
                    LaunchAfter: false);
                InstallerCore.InstallDesktop(options, _ => { });
                Shutdown(0);
            }
            catch
            {
                Shutdown(1);
            }
            return;
        }

        base.OnStartup(e);
        var window = new MainWindow();
        MainWindow = window;
        window.Show();
    }
}
