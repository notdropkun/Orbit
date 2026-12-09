using System.IO;
using System.Windows;
using Forms = System.Windows.Forms;

namespace OrbitInstaller;

public partial class MainWindow : Window
{
    private string? _adbPath;
    private string? _watchApk;
    private string? _phoneApk;
    private string? _tvApk;

    public MainWindow()
    {
        InitializeComponent();
        InstallDirBox.Text = InstallerCore.DefaultInstallDir;
        WirelessIpBox.Text = "192.168.1.50:5555";
        Loaded += async (_, _) => await RefreshEnvironmentAsync();
    }

    private void AppendLog(string message)
    {
        Dispatcher.Invoke(() =>
        {
            LogBox.AppendText($"[{DateTime.Now:HH:mm:ss}] {message}{Environment.NewLine}");
            LogBox.ScrollToEnd();
        });
    }

    private async Task RefreshEnvironmentAsync()
    {
        _adbPath = InstallerCore.FindAdb();
        (_watchApk, _phoneApk, _tvApk) = InstallerCore.DiscoverApks();

        InstallWatchBtn.IsEnabled = _adbPath is not null && _watchApk is not null;
        InstallPhoneBtn.IsEnabled = _adbPath is not null && _phoneApk is not null;
        InstallTvBtn.IsEnabled = _adbPath is not null && _tvApk is not null;

        var apkSummary = string.Join(", ", new[]
        {
            _watchApk is not null ? "Watch" : null,
            _phoneApk is not null ? "Phone" : null,
            _tvApk is not null ? "TV" : null,
        }.Where(x => x is not null));

        if (_adbPath is null)
        {
            AdbStatusText.Text = "ADB not detected. PC installation works standalone; install Android SDK platform-tools or use connect-*.ps1 to sideload Watch/Phone/TV APKs.";
            DeviceCombo.ItemsSource = Array.Empty<AdbDevice>();
            return;
        }

        var devices = await InstallerCore.ListAdbDevicesAsync(_adbPath);
        DeviceCombo.ItemsSource = devices;
        DeviceCombo.DisplayMemberPath = nameof(AdbDevice.Description);
        if (devices.Count > 0) DeviceCombo.SelectedIndex = 0;

        AdbStatusText.Text =
            $"ADB ready · Bundled APKs: {(string.IsNullOrEmpty(apkSummary) ? "none adjacent (look inside open-source/binaries)" : apkSummary)} · Connected devices: {devices.Count}";
    }

    private void BrowseInstallDir_Click(object sender, RoutedEventArgs e)
    {
        using var dialog = new Forms.FolderBrowserDialog
        {
            SelectedPath = Directory.Exists(InstallDirBox.Text) ? InstallDirBox.Text : InstallerCore.DefaultInstallDir,
            Description = "Choose where to install Orbit",
        };
        if (dialog.ShowDialog() == Forms.DialogResult.OK)
        {
            InstallDirBox.Text = Path.Combine(dialog.SelectedPath, "Orbit");
        }
    }

    private void InstallPc_Click(object sender, RoutedEventArgs e)
    {
        InstallPcButton.IsEnabled = false;
        try
        {
            var options = new InstallOptions(
                InstallDir: InstallDirBox.Text.Trim(),
                CreateStartMenu: StartMenuCheck.IsChecked == true,
                CreateDesktop: DesktopCheck.IsChecked == true,
                EnableStartup: StartupCheck.IsChecked == true,
                LaunchAfter: LaunchCheck.IsChecked == true);
            InstallerCore.InstallDesktop(options, AppendLog);
            System.Windows.MessageBox.Show(
                "Orbit has been installed on this PC.\n\nSearch 'Orbit' in the Start Menu or open it from your Desktop.",
                "Orbit Setup",
                MessageBoxButton.OK,
                MessageBoxImage.Information);
        }
        catch (Exception ex)
        {
            AppendLog($"ERROR: {ex.Message}");
            System.Windows.MessageBox.Show(
                $"Installation failed: {ex.Message}",
                "Orbit Setup",
                MessageBoxButton.OK,
                MessageBoxImage.Error);
        }
        finally
        {
            InstallPcButton.IsEnabled = true;
        }
    }

    private void UninstallPc_Click(object sender, RoutedEventArgs e)
    {
        var confirm = System.Windows.MessageBox.Show(
            "Remove Orbit, its shortcuts, and its startup entry from this PC?",
            "Uninstall Orbit",
            MessageBoxButton.YesNo,
            MessageBoxImage.Question);
        if (confirm != MessageBoxResult.Yes) return;

        try
        {
            InstallerCore.Uninstall(InstallDirBox.Text.Trim());
            AppendLog("Orbit uninstalled cleanly.");
        }
        catch (Exception ex)
        {
            AppendLog($"Uninstall failed: {ex.Message}");
        }
    }

    private async void RefreshAdb_Click(object sender, RoutedEventArgs e) =>
        await RefreshEnvironmentAsync();

    private async void ConnectAdb_Click(object sender, RoutedEventArgs e)
    {
        if (_adbPath is null)
        {
            AppendLog("ADB not found.");
            return;
        }
        var endpoint = WirelessIpBox.Text.Trim();
        if (string.IsNullOrEmpty(endpoint)) return;
        var (ok, output) = await InstallerCore.ConnectAdbAsync(_adbPath, endpoint);
        AppendLog(output);
        if (ok) await RefreshEnvironmentAsync();
    }

    private async void InstallWatch_Click(object sender, RoutedEventArgs e) =>
        await InstallSelectedApkAsync(_watchApk, "Watch");

    private async void InstallPhone_Click(object sender, RoutedEventArgs e) =>
        await InstallSelectedApkAsync(_phoneApk, "Phone");

    private async void InstallTv_Click(object sender, RoutedEventArgs e) =>
        await InstallSelectedApkAsync(_tvApk, "TV");

    private async Task InstallSelectedApkAsync(string? apkPath, string label)
    {
        if (_adbPath is null || apkPath is null) return;
        if (DeviceCombo.SelectedItem is not AdbDevice device)
        {
            AppendLog($"Select an ADB device first before installing {label}.");
            return;
        }
        AppendLog($"Installing {label} APK to {device.Description}...");
        var (ok, output) = await InstallerCore.InstallApkAsync(_adbPath, device.Serial, apkPath);
        AppendLog(ok ? $"{label} APK installed successfully." : $"{label} install failed: {output}");
    }
}
