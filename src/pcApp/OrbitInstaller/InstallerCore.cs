using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Runtime.InteropServices;
using Microsoft.Win32;

namespace OrbitInstaller;

public sealed record InstallOptions(
    string InstallDir,
    bool CreateStartMenu,
    bool CreateDesktop,
    bool EnableStartup,
    bool LaunchAfter);

public sealed record AdbDevice(string Serial, string Description);

public static class InstallerCore
{
    private const string EmbeddedResourceName = "OrbitInstaller.Assets.Orbit.exe.gz";
    private const string RunKeyPath = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string StartupApprovedPath = @"Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run";
    private const string UninstallKeyPath = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\Orbit";

    public static string DefaultInstallDir => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "Programs",
        "Orbit");

    public static void InstallDesktop(InstallOptions options, Action<string> log)
    {
        var dir = Path.GetFullPath(options.InstallDir);
        Directory.CreateDirectory(dir);
        var targetExe = Path.Combine(dir, "Orbit.exe");

        log("Closing any running Orbit instances...");
        StopRunningOrbit();

        log($"Extracting Orbit.exe to {targetExe}...");
        ExtractEmbeddedOrbit(targetExe);

        if (options.CreateStartMenu)
        {
            var startMenuLnk = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.Programs),
                "Orbit.lnk");
            CreateShortcut(startMenuLnk, targetExe, dir, "Orbit Watch Remote");
            log($"Created Start Menu shortcut: {startMenuLnk}");
        }

        if (options.CreateDesktop)
        {
            var desktopLnk = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),
                "Orbit.lnk");
            CreateShortcut(desktopLnk, targetExe, dir, "Orbit Watch Remote");
            log($"Created Desktop shortcut: {desktopLnk}");
        }

        var startupFolderLnk = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.Startup),
            "Orbit.lnk");
        if (File.Exists(startupFolderLnk)) File.Delete(startupFolderLnk);

        ConfigureStartup(targetExe, options.EnableStartup);
        log(options.EnableStartup
            ? "Enabled automatic launch at Windows sign-in (--tray)."
            : "Disabled automatic Windows sign-in launch.");

        var uninstallScript = WriteUninstallerScript(dir);
        RegisterUninstaller(dir, targetExe, uninstallScript);
        log("Registered Orbit in Windows Installed Apps.");

        if (options.LaunchAfter)
        {
            Process.Start(new ProcessStartInfo
            {
                FileName = targetExe,
                WorkingDirectory = dir,
                UseShellExecute = true,
            });
            log("Launched Orbit.");
        }
    }

    public static void Uninstall(string? installDir = null)
    {
        StopRunningOrbit();

        var dir = installDir ?? ReadRegisteredInstallDir() ?? DefaultInstallDir;

        var startMenuLnk = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.Programs),
            "Orbit.lnk");
        var desktopLnk = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),
            "Orbit.lnk");
        var startupLnk = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.Startup),
            "Orbit.lnk");

        foreach (var path in new[] { startMenuLnk, desktopLnk, startupLnk })
        {
            if (File.Exists(path)) File.Delete(path);
        }

        using (var runKey = Registry.CurrentUser.OpenSubKey(RunKeyPath, writable: true))
        {
            runKey?.DeleteValue("Orbit", throwOnMissingValue: false);
        }
        using (var approvedKey = Registry.CurrentUser.OpenSubKey(StartupApprovedPath, writable: true))
        {
            approvedKey?.DeleteValue("Orbit", throwOnMissingValue: false);
        }
        Registry.CurrentUser.DeleteSubKeyTree(UninstallKeyPath, throwOnMissingSubKey: false);

        if (Directory.Exists(dir))
        {
            Directory.Delete(dir, recursive: true);
        }
    }

    public static string? FindAdb()
    {
        var sdkAdb = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "Android",
            "Sdk",
            "platform-tools",
            "adb.exe");
        if (File.Exists(sdkAdb)) return sdkAdb;

        var pathEnv = Environment.GetEnvironmentVariable("PATH") ?? string.Empty;
        foreach (var part in pathEnv.Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries))
        {
            var candidate = Path.Combine(part.Trim(), "adb.exe");
            if (File.Exists(candidate)) return candidate;
        }
        return null;
    }

    public static (string? WatchApk, string? PhoneApk, string? TvApk) DiscoverApks(string? customFolder = null)
    {
        var roots = new List<string>();
        if (!string.IsNullOrWhiteSpace(customFolder) && Directory.Exists(customFolder))
            roots.Add(customFolder);

        var baseDir = AppContext.BaseDirectory;
        roots.Add(baseDir);
        var parent = Directory.GetParent(baseDir.TrimEnd(Path.DirectorySeparatorChar))?.FullName;
        if (!string.IsNullOrEmpty(parent))
        {
            roots.Add(parent);
            roots.Add(Path.Combine(parent, "binaries"));
            roots.Add(Path.Combine(parent, "releases"));
        }

        static string? FindFirst(IEnumerable<string> candidates) =>
            candidates.FirstOrDefault(File.Exists);

        var watchCandidates = new List<string>();
        var phoneCandidates = new List<string>();
        var tvCandidates = new List<string>();

        foreach (var root in roots.Distinct(StringComparer.OrdinalIgnoreCase))
        {
            watchCandidates.Add(Path.Combine(root, "Orbit-Watch.apk"));
            watchCandidates.Add(Path.Combine(root, "watch", "Orbit-Watch.apk"));
            watchCandidates.Add(Path.Combine(root, "wearApp-release.apk"));

            phoneCandidates.Add(Path.Combine(root, "Orbit-Phone.apk"));
            phoneCandidates.Add(Path.Combine(root, "phone", "Orbit-Phone.apk"));
            phoneCandidates.Add(Path.Combine(root, "phoneApp-release.apk"));

            tvCandidates.Add(Path.Combine(root, "Orbit-TV.apk"));
            tvCandidates.Add(Path.Combine(root, "tv", "Orbit-TV.apk"));
            tvCandidates.Add(Path.Combine(root, "tvApp-release.apk"));
        }

        return (FindFirst(watchCandidates), FindFirst(phoneCandidates), FindFirst(tvCandidates));
    }

    public static async Task<IReadOnlyList<AdbDevice>> ListAdbDevicesAsync(string adbPath)
    {
        var (_, output) = await RunProcessAsync(adbPath, "devices -l");
        var list = new List<AdbDevice>();
        foreach (var raw in output.Split(['\r', '\n'], StringSplitOptions.RemoveEmptyEntries))
        {
            var line = raw.Trim();
            if (line.StartsWith("List of devices", StringComparison.OrdinalIgnoreCase)) continue;
            var parts = line.Split(' ', StringSplitOptions.RemoveEmptyEntries);
            if (parts.Length < 2 || !string.Equals(parts[1], "device", StringComparison.OrdinalIgnoreCase))
                continue;
            var model = parts.FirstOrDefault(p => p.StartsWith("model:", StringComparison.OrdinalIgnoreCase))
                ?.Substring("model:".Length) ?? "Android device";
            list.Add(new AdbDevice(parts[0], $"{model} ({parts[0]})"));
        }
        return list;
    }

    public static async Task<(bool Ok, string Output)> ConnectAdbAsync(string adbPath, string endpoint)
    {
        var clean = endpoint.Contains(':') ? endpoint : $"{endpoint}:5555";
        var (code, output) = await RunProcessAsync(adbPath, $"connect \"{clean}\"");
        var ok = code == 0 &&
            (output.Contains("connected to", StringComparison.OrdinalIgnoreCase) ||
             output.Contains("already connected", StringComparison.OrdinalIgnoreCase));
        return (ok, output.Trim());
    }

    public static async Task<(bool Ok, string Output)> InstallApkAsync(string adbPath, string serial, string apkPath)
    {
        var (code, output) = await RunProcessAsync(adbPath, $"-s \"{serial}\" install -r \"{apkPath}\"");
        return (code == 0 && output.Contains("Success", StringComparison.OrdinalIgnoreCase), output.Trim());
    }

    private static void StopRunningOrbit()
    {
        foreach (var proc in Process.GetProcessesByName("Orbit"))
        {
            try
            {
                if (!proc.CloseMainWindow()) proc.Kill();
                proc.WaitForExit(3000);
            }
            catch
            {
                // Best effort before replacing the executable.
            }
            finally
            {
                proc.Dispose();
            }
        }
    }

    private static void ExtractEmbeddedOrbit(string targetExe)
    {
        using var resource = Assembly.GetExecutingAssembly().GetManifestResourceStream(EmbeddedResourceName)
            ?? throw new InvalidOperationException("Embedded Orbit.exe payload is missing.");
        var tempExe = targetExe + ".tmp";
        using (var gzip = new GZipStream(resource, CompressionMode.Decompress))
        using (var outStream = File.Create(tempExe))
        {
            gzip.CopyTo(outStream);
        }
        File.Move(tempExe, targetExe, overwrite: true);
    }

    private static void ConfigureStartup(string targetExe, bool enabled)
    {
        using var runKey = Registry.CurrentUser.CreateSubKey(RunKeyPath);
        using var approvedKey = Registry.CurrentUser.CreateSubKey(StartupApprovedPath);
        if (enabled)
        {
            runKey?.SetValue("Orbit", $"\"{targetExe}\" --tray");
            approvedKey?.SetValue("Orbit", new byte[] { 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0 }, RegistryValueKind.Binary);
        }
        else
        {
            runKey?.DeleteValue("Orbit", throwOnMissingValue: false);
            approvedKey?.DeleteValue("Orbit", throwOnMissingValue: false);
        }
    }

    private static string WriteUninstallerScript(string installDir)
    {
        var scriptPath = Path.Combine(installDir, "Uninstall.ps1");
        var content = """
$ErrorActionPreference = 'SilentlyContinue'
Add-Type -AssemblyName PresentationFramework
$confirm = [System.Windows.MessageBox]::Show('Remove Orbit and its shortcuts from this PC?', 'Uninstall Orbit', 'YesNo', 'Question')
if ($confirm -ne 'Yes') { exit 0 }

Get-Process Orbit | ForEach-Object { try { if (-not $_.CloseMainWindow()) { $_.Kill() }; $_.WaitForExit(3000) } catch {} }
Remove-Item (Join-Path ([Environment]::GetFolderPath('Programs')) 'Orbit.lnk') -Force
Remove-Item (Join-Path ([Environment]::GetFolderPath('DesktopDirectory')) 'Orbit.lnk') -Force
Remove-Item (Join-Path ([Environment]::GetFolderPath('Startup')) 'Orbit.lnk') -Force
Remove-ItemProperty -Path 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Run' -Name 'Orbit'
Remove-ItemProperty -Path 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run' -Name 'Orbit'
Remove-Item -Path 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\Orbit' -Recurse -Force

$dir = $PSScriptRoot
Start-Process cmd.exe -WindowStyle Hidden -ArgumentList "/c ping 127.0.0.1 -n 3 > nul & rmdir /s /q `"$dir`""
""";
        File.WriteAllText(scriptPath, content);
        return scriptPath;
    }

    private static void RegisterUninstaller(string installDir, string targetExe, string uninstallScript)
    {
        using var key = Registry.CurrentUser.CreateSubKey(UninstallKeyPath);
        if (key is null) return;
        key.SetValue("DisplayName", "Orbit");
        key.SetValue("DisplayVersion", "1.0.0");
        key.SetValue("Publisher", "Orbit Open Source");
        key.SetValue("DisplayIcon", targetExe);
        key.SetValue("InstallLocation", installDir);
        key.SetValue("NoModify", 1, RegistryValueKind.DWord);
        key.SetValue("NoRepair", 1, RegistryValueKind.DWord);
        key.SetValue("UninstallString",
            $"powershell.exe -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File \"{uninstallScript}\"");
    }

    private static string? ReadRegisteredInstallDir()
    {
        using var key = Registry.CurrentUser.OpenSubKey(UninstallKeyPath);
        return key?.GetValue("InstallLocation") as string;
    }

    private static void CreateShortcut(string linkPath, string targetPath, string workingDir, string description)
    {
        var shellType = Type.GetTypeFromProgID("WScript.Shell")
            ?? throw new InvalidOperationException("Windows Script Host is unavailable.");
        var shell = Activator.CreateInstance(shellType)!;
        try
        {
            dynamic shortcut = shellType.InvokeMember(
                "CreateShortcut",
                BindingFlags.InvokeMethod,
                null,
                shell,
                [linkPath])!;
            shortcut.TargetPath = targetPath;
            shortcut.WorkingDirectory = workingDir;
            shortcut.IconLocation = $"{targetPath},0";
            shortcut.Description = description;
            shortcut.Save();
            Marshal.FinalReleaseComObject(shortcut);
        }
        finally
        {
            Marshal.FinalReleaseComObject(shell);
        }
    }

    private static async Task<(int ExitCode, string Output)> RunProcessAsync(string exe, string args)
    {
        using var proc = new Process
        {
            StartInfo = new ProcessStartInfo
            {
                FileName = exe,
                Arguments = args,
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                UseShellExecute = false,
                CreateNoWindow = true,
            },
        };
        proc.Start();
        var stdOut = await proc.StandardOutput.ReadToEndAsync();
        var stdErr = await proc.StandardError.ReadToEndAsync();
        await proc.WaitForExitAsync();
        return (proc.ExitCode, stdOut + Environment.NewLine + stdErr);
    }
}
