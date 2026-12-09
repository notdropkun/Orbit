using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Threading;
using OrbitPC.Ble;
using OrbitPC.Config;
using OrbitPC.Input;
using OrbitPC.Windows;
using Brush = System.Windows.Media.Brush;
using LinkState = OrbitPC.Ble.LinkState;

namespace OrbitPC;

public partial class MainWindow : Window
{
    private static readonly Brush GoodBrush =
        new SolidColorBrush(System.Windows.Media.Color.FromRgb(0x3F, 0xB9, 0x50));
    private static readonly Brush GoodSoftBrush =
        new SolidColorBrush(System.Windows.Media.Color.FromRgb(0x1F, 0x3A, 0x2A));
    private static readonly Brush MutedBrush =
        new SolidColorBrush(System.Windows.Media.Color.FromRgb(0xA1, 0xA7, 0xB5));
    private static readonly Brush ErrorBrush =
        new SolidColorBrush(System.Windows.Media.Color.FromRgb(0xFF, 0x45, 0x3A));
    private static readonly Brush ErrorSoftBrush =
        new SolidColorBrush(System.Windows.Media.Color.FromRgb(0x3A, 0x16, 0x1A));
    private static readonly Brush WarnBrush =
        new SolidColorBrush(System.Windows.Media.Color.FromRgb(0xFF, 0xD6, 0x0A));
    private static readonly Brush SurfaceVariantBrush =
        new SolidColorBrush(System.Windows.Media.Color.FromRgb(0x17, 0x19, 0x22));

    private sealed record AccentThemeSpec(
        System.Windows.Media.Color Primary,
        System.Windows.Media.Color Hover,
        System.Windows.Media.Color Pressed,
        System.Windows.Media.Color Soft,
        System.Windows.Media.Color Ink);

    private static readonly Dictionary<string, AccentThemeSpec> AccentThemes = new(StringComparer.OrdinalIgnoreCase)
    {
        ["Blue"] = new(
            System.Windows.Media.Color.FromRgb(0x5B, 0x97, 0xFF),
            System.Windows.Media.Color.FromRgb(0x78, 0xAB, 0xFF),
            System.Windows.Media.Color.FromRgb(0x43, 0x80, 0xEC),
            System.Windows.Media.Color.FromRgb(0x13, 0x22, 0x40),
            System.Windows.Media.Color.FromRgb(0x04, 0x0B, 0x1A)),
        ["Pink"] = new(
            System.Windows.Media.Color.FromRgb(0xFF, 0x5C, 0xA8),
            System.Windows.Media.Color.FromRgb(0xFF, 0x7B, 0xB8),
            System.Windows.Media.Color.FromRgb(0xDE, 0x42, 0x8C),
            System.Windows.Media.Color.FromRgb(0x34, 0x12, 0x25),
            System.Windows.Media.Color.FromRgb(0x14, 0x03, 0x0C)),
        ["Purple"] = new(
            System.Windows.Media.Color.FromRgb(0xA6, 0x7B, 0xFF),
            System.Windows.Media.Color.FromRgb(0xB8, 0x94, 0xFF),
            System.Windows.Media.Color.FromRgb(0x8B, 0x5D, 0xEB),
            System.Windows.Media.Color.FromRgb(0x24, 0x17, 0x3D),
            System.Windows.Media.Color.FromRgb(0x0E, 0x07, 0x1D)),
        ["Teal"] = new(
            System.Windows.Media.Color.FromRgb(0x2C, 0xE6, 0xC8),
            System.Windows.Media.Color.FromRgb(0x52, 0xEE, 0xD5),
            System.Windows.Media.Color.FromRgb(0x1D, 0xC4, 0xA9),
            System.Windows.Media.Color.FromRgb(0x0F, 0x2E, 0x2A),
            System.Windows.Media.Color.FromRgb(0x04, 0x15, 0x12)),
    };

    private static Brush _accentBrush = new SolidColorBrush(AccentThemes["Blue"].Primary);
    private static Brush _accentSoftBrush = new SolidColorBrush(AccentThemes["Blue"].Soft);

    private readonly ConfigStore _store;
    private readonly OrbitConfig _config;
    private readonly BleClient _ble = new();
    private readonly PairingService _pairing = new();
    private readonly InputController _input = new();
    private readonly WindowController _window = new();
    private readonly PcAppRegistry _apps = new();
    private readonly CommandRouter _router;
    private readonly TextTransferService _textTransfer;
    private readonly DispatcherTimer _noticeTimer = new() { Interval = TimeSpan.FromSeconds(4) };
    private int _appsSession = 1;
    private bool _busy;
    private bool _started;

    public MainWindow(ConfigStore store, OrbitConfig config)
    {
        _store = store;
        _config = config;
        InitializeComponent();

        _router = new CommandRouter(
            playPause: () => _input.MediaKey(PcCommands.MediaPlayPause),
            next: () => _input.MediaKey(PcCommands.MediaNext),
            previous: () => _input.MediaKey(PcCommands.MediaPrev),
            closeAll: _window.CloseAll,
            minimizeAll: _window.MinimizeAll,
            lockPc: _window.Lock,
            getApps: () => _ = SendPcAppsAsync(),
            openApp: id => _apps.Launch(id));

        _textTransfer = new TextTransferService(
            classifyFocus: UiaFocus.ClassifyFocused,
            typeText: _input.TypeText,
            copyText: CopyToClipboard,
            status: OnTextStatus);

        AutostartCheck.IsChecked = Autostart.IsEnabled();
        ApplyAccent(_config.Accent, save: false);
        SensitivityText.Text = SensitivityName(_config.Sensitivity);
        UpdateSensitivityPills(_config.Sensitivity);
        WatchNameText.Text = _config.WatchName ?? "No watch paired";
        WatchNameText.ToolTip = _config.WatchName;
        LastSeenText.Text = _config.Paired ? "Waiting for the watch." : "Pair your watch to begin.";

        _ble.StateChanged += state =>
        {
            if (state == LinkState.Connected)
            {
                _ = SendPcAppsAsync();
            }
            else
            {
                _input.ReleaseButtons();
                _textTransfer.CancelCurrent();
            }
            Dispatcher.BeginInvoke(new Action(() => UpdateStatus(state)));
        };
        _ble.MouseReceived += (dx, dy) => _input.MoveRelative(dx, dy);
        _ble.ClickReceived += right => _input.Click(right);
        _ble.AbsoluteMouseReceived += (x, y) => _input.MoveAbsolute(x, y);
        _ble.MouseButtonReceived += (right, down) => _input.MouseButton(right, down);
        _ble.TextChunkReceived += _textTransfer.OnTextChunk;
        _ble.CommandReceived += command => Dispatcher.BeginInvoke(new Action(() =>
        {
            if (!_router.Handle(command)) Log.Write($"Unknown PC command: {command}");
        }));
        _ble.Heartbeat += (sensitivity, battery, charging) =>
            Dispatcher.BeginInvoke(new Action(() => OnHeartbeat(sensitivity, battery, charging)));
        _ble.PairRejected += () =>
            Dispatcher.BeginInvoke(new Action(() => _ = HandlePairRejectedAsync()));
        _pairing.CodeReceived += code => Dispatcher.BeginInvoke(new Action(() =>
        {
            PairCodeText.Text = $"{code:000000}";
            PairCodePanel.Visibility = Visibility.Visible;
            PairNoticeText.Text = "Confirm this code on your watch.";
        }));
        _router.CloseAllCompleted += count => Notice($"Closed {count} window(s).");

        _noticeTimer.Tick += (_, _) =>
        {
            _noticeTimer.Stop();
            NoticeText.Visibility = Visibility.Collapsed;
        };

        Loaded += MainWindow_Loaded;
        SourceInitialized += (_, _) => EnableImmersiveDarkTitleBar();
        UpdatePairingVisibility();
        UpdateStatus(_ble.State);
    }

    [DllImport("dwmapi.dll", PreserveSig = true)]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int attrValue, int attrSize);

    private void EnableImmersiveDarkTitleBar()
    {
        try
        {
            var hwnd = new WindowInteropHelper(this).Handle;
            if (hwnd == IntPtr.Zero) return;
            var useDark = 1;
            DwmSetWindowAttribute(hwnd, 20, ref useDark, sizeof(int));
        }
        catch
        {
            // Older Windows builds silently fall back to standard border chrome.
        }
    }

    public event Action? HiddenToTray;

    public async Task StopBleAsync()
    {
        try
        {
            _textTransfer.CancelCurrent();
            _input.ReleaseButtons();
            await _ble.StopAsync();
        }
        catch (Exception ex)
        {
            Log.Write($"BLE stop failed: {ex.Message}");
        }
    }

    public void ShowPairing()
    {
        Show();
        WindowState = WindowState.Normal;
        Activate();
        PairingCard.BringIntoView();
        PairScanButton.Focus();
    }

    private async void MainWindow_Loaded(object sender, RoutedEventArgs e)
    {
        if (_started) return;
        _started = true;
        try
        {
            await _ble.StartAsync(_config.TokenHex, _config.WatchName);
        }
        catch (Exception ex)
        {
            Log.Write($"BLE start failed: {ex.Message}");
            Notice("Bluetooth failed to start.");
        }
    }

    protected override void OnClosing(CancelEventArgs e)
    {
        if (!App.IsQuitting)
        {
            e.Cancel = true;
            HideToTray();
        }

        base.OnClosing(e);
    }

    private void UpdateStatus(LinkState state)
    {
        var (text, foreground, background) = state switch
        {
            LinkState.Connected => ("Connected", GoodBrush, GoodSoftBrush),
            LinkState.Connecting => ("Connecting", _accentBrush, _accentSoftBrush),
            LinkState.Disconnected => ("Disconnected", ErrorBrush, ErrorSoftBrush),
            _ => ("Not paired", MutedBrush, SurfaceVariantBrush),
        };

        StatusPill.Background = background;
        StatusPill.BorderBrush = foreground;
        StatusText.Foreground = foreground;
        StatusText.Text = text;
        StatusDot.Fill = foreground;
        ConnectionStateText.Foreground = state == LinkState.NotPaired ? MutedBrush : foreground;
        ConnectionStateText.Text = state switch
        {
            LinkState.Connected => "Connected and ready for input.",
            LinkState.Connecting => "Connecting to your watch…",
            LinkState.Disconnected => "Connection lost. Waiting for the watch.",
            _ => "Pair your watch to begin.",
        };

        var connected = state == LinkState.Connected;
        PrevButton.IsEnabled = connected;
        PlayButton.IsEnabled = connected;
        NextButton.IsEnabled = connected;
        CloseAllButton.IsEnabled = connected;
        MinimizeAllButton.IsEnabled = connected;
        LockButton.IsEnabled = connected;

        WatchNameText.Text = _config.WatchName ?? "No watch paired";
        if (state == LinkState.Connected) LastSeenText.Text = "Last seen just now";
        else if (_config.Paired) LastSeenText.Text = "Waiting for the watch.";
        else LastSeenText.Text = "Pair your watch to begin.";

        if (_config.Paired)
        {
            SensitivityText.Text = SensitivityName(_config.Sensitivity);
            UpdateSensitivityPills(_config.Sensitivity);
        }
        else
        {
            SensitivityText.Text = "—";
            UpdateSensitivityPills(-1);
            ResetBattery();
        }
    }

    private void OnHeartbeat(int sensitivity, int battery, bool charging)
    {
        var level = Math.Clamp(battery, 0, 100);
        BatteryText.Text = $"{level}%";
        BatteryStateText.Text = charging ? "Charging" : "";
        BatteryStateText.Visibility = charging ? Visibility.Visible : Visibility.Collapsed;
        BatteryFill.Width = Math.Round(76.0 * level / 100.0);
        BatteryFill.Background = level <= 15 ? ErrorBrush : level <= 30 ? WarnBrush : GoodBrush;
        SensitivityText.Text = SensitivityName(sensitivity);
        UpdateSensitivityPills(sensitivity);
        LastSeenText.Text = $"Last seen {DateTime.Now:HH:mm:ss}";

        if (_config.Sensitivity != sensitivity)
        {
            _config.Sensitivity = sensitivity;
            _store.Save(_config);
        }
    }

    private void UpdateSensitivityPills(int level)
    {
        SetPill(SensSlowPill, SensSlowText, level == 0);
        SetPill(SensNormalPill, SensNormalText, level == 1);
        SetPill(SensFastPill, SensFastText, level == 2);
    }

    private static void SetPill(Border pill, TextBlock label, bool active)
    {
        pill.Background = active ? _accentSoftBrush : SurfaceVariantBrush;
        pill.BorderBrush = active ? _accentBrush : System.Windows.Media.Brushes.Transparent;
        label.Foreground = active ? _accentBrush : MutedBrush;
        label.FontWeight = active ? FontWeights.SemiBold : FontWeights.Normal;
    }

    private void Accent_Click(object sender, RoutedEventArgs e)
    {
        if (sender is System.Windows.Controls.Button { Tag: string name })
        {
            ApplyAccent(name, save: true);
        }
    }

    private void ApplyAccent(string? rawName, bool save)
    {
        var key = AccentThemes.Keys.FirstOrDefault(k => k.Equals(rawName, StringComparison.OrdinalIgnoreCase)) ?? "Blue";
        var spec = AccentThemes[key];

        _accentBrush = new SolidColorBrush(spec.Primary);
        _accentSoftBrush = new SolidColorBrush(spec.Soft);

        var resources = System.Windows.Application.Current.Resources;
        resources["AccentBrush"] = new SolidColorBrush(spec.Primary);
        resources["AccentHoverBrush"] = new SolidColorBrush(spec.Hover);
        resources["AccentPressedBrush"] = new SolidColorBrush(spec.Pressed);
        resources["AccentInkBrush"] = new SolidColorBrush(spec.Ink);
        resources["AccentSoftBrush"] = new SolidColorBrush(spec.Soft);
        resources["WindowsBrush"] = new SolidColorBrush(spec.Primary);
        resources["SelectedItemBrush"] = new SolidColorBrush(spec.Soft);
        resources["SelectedItemBorderBrush"] = new SolidColorBrush(spec.Primary);
        resources["AccentBorderBrush"] = new SolidColorBrush(
            System.Windows.Media.Color.FromArgb(0x48, spec.Primary.R, spec.Primary.G, spec.Primary.B));
        resources["HeroGlowBrush"] = new LinearGradientBrush
        {
            StartPoint = new System.Windows.Point(0, 0),
            EndPoint = new System.Windows.Point(1, 1),
            GradientStops =
            {
                new GradientStop(spec.Soft, 0.0),
                new GradientStop(System.Windows.Media.Color.FromRgb(0x0E, 0x10, 0x15), 0.65),
                new GradientStop(System.Windows.Media.Color.FromRgb(0x0A, 0x0B, 0x0E), 1.0),
            },
        };

        var buttons = new[] { AccentBlueButton, AccentPinkButton, AccentPurpleButton, AccentTealButton };
        foreach (var btn in buttons)
        {
            var isSelected = (btn.Tag as string)?.Equals(key, StringComparison.OrdinalIgnoreCase) == true;
            btn.Background = isSelected ? _accentSoftBrush : SurfaceVariantBrush;
            btn.BorderBrush = isSelected
                ? _accentBrush
                : new SolidColorBrush(System.Windows.Media.Color.FromArgb(0x24, 0xFF, 0xFF, 0xFF));
            btn.Foreground = isSelected
                ? _accentBrush
                : new SolidColorBrush(System.Windows.Media.Color.FromRgb(0xF5, 0xF6, 0xFA));
        }

        UpdateSensitivityPills(_config.Paired ? _config.Sensitivity : -1);
        UpdateStatus(_ble.State);

        if (save && !string.Equals(_config.Accent, key, StringComparison.OrdinalIgnoreCase))
        {
            _config.Accent = key;
            _store.Save(_config);
        }
    }

    private void ResetBattery()
    {
        BatteryText.Text = "—";
        BatteryStateText.Text = "";
        BatteryStateText.Visibility = Visibility.Collapsed;
        BatteryFill.Width = 0;
    }

    private async Task HandlePairRejectedAsync()
    {
        try
        {
            _config.TokenHex = null;
            _config.WatchName = null;
            _store.Save(_config);
            await _ble.ForgetAsync();
            UpdatePairingVisibility();
            UpdateStatus(LinkState.NotPaired);
            ResetBattery();
            PairCodePanel.Visibility = Visibility.Collapsed;
            Notice("The watch forgot this PC. Pair again.");
        }
        catch (Exception ex)
        {
            Log.Write($"Pair rejection handling failed: {ex.Message}");
        }
    }

    private async void PairScan_Click(object sender, RoutedEventArgs e)
    {
        if (_busy) return;
        _busy = true;
        UpdatePairButtons();
        PairCodePanel.Visibility = Visibility.Collapsed;
        PairNoticeText.Text = "Scanning for watches…";
        WatchEmptyText.Text = "Scanning for nearby watches…";
        WatchEmptyText.Visibility = Visibility.Visible;

        try
        {
            await _ble.StopAsync();
            var watches = await _pairing.ScanAsync(TimeSpan.FromSeconds(8));
            WatchList.ItemsSource = watches;
            WatchList.SelectedIndex = watches.Count > 0 ? 0 : -1;
            WatchEmptyText.Text = "No watches found yet. Put the watch on its charger and try a scan.";
            WatchEmptyText.Visibility = watches.Count > 0 ? Visibility.Collapsed : Visibility.Visible;
            PairNoticeText.Text = watches.Count > 0
                ? "Select your watch, then pair."
                : "No Orbit watch found. Open Orbit on the watch and tap Pair Windows.";
        }
        catch (Exception ex)
        {
            Log.Write($"Pair scan failed: {ex.GetType().Name}: {ex.Message} (0x{ex.HResult:X8})");
            PairNoticeText.Text = "Scan failed. Check Bluetooth and try again.";
            WatchEmptyText.Text = "Scan failed. Check Bluetooth and try again.";
            WatchEmptyText.Visibility = Visibility.Visible;
        }
        finally
        {
            _busy = false;
            UpdatePairButtons();
        }
    }

    private async void PairSelected_Click(object sender, RoutedEventArgs e)
    {
        if (_busy || WatchList.SelectedItem is not WatchDevice device) return;

        _busy = true;
        UpdatePairButtons();
        PairCodePanel.Visibility = Visibility.Collapsed;
        PairNoticeText.Text = "Pairing…";
        await _ble.StopAsync();

        try
        {
            var result = await _pairing.PairAsync(device, Environment.MachineName);
            if (!result.Success || string.IsNullOrWhiteSpace(result.TokenHex))
            {
                PairNoticeText.Text = result.Message;
                return;
            }

            _config.TokenHex = result.TokenHex;
            _config.WatchName = result.WatchName ?? device.Name;
            _store.Save(_config);
            PairCodePanel.Visibility = Visibility.Collapsed;
            UpdatePairingVisibility();
            UpdateStatus(LinkState.Connecting);
            Notice($"Paired with {_config.WatchName}.");
            await _ble.StartAsync(_config.TokenHex, _config.WatchName);
        }
        catch (Exception ex)
        {
            Log.Write($"Pairing failed: {ex.Message}");
            PairNoticeText.Text = "Pairing failed. Try again.";
        }
        finally
        {
            _busy = false;
            UpdatePairButtons();
        }
    }

    private void WatchList_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (PairSelectedButton is not null) UpdatePairButtons();
    }

    private void UpdatePairButtons()
    {
        PairScanButton.IsEnabled = !_busy;
        PairSelectedButton.IsEnabled = !_busy && !_config.Paired && WatchList.SelectedItem is WatchDevice;
        ForgetButton.IsEnabled = !_busy && _config.Paired;
    }

    private void UpdatePairingVisibility()
    {
        PairingCard.Visibility = _config.Paired ? Visibility.Collapsed : Visibility.Visible;
        if (_config.Paired) PairCodePanel.Visibility = Visibility.Collapsed;
        UpdatePairButtons();
    }

    private async void Forget_Click(object sender, RoutedEventArgs e)
    {
        if (_busy) return;
        _busy = true;
        UpdatePairButtons();

        try
        {
            if (_ble.State == LinkState.Connected)
            {
                try
                {
                    await _ble.WriteAsync(BleProtocol.Unpair());
                }
                catch (Exception ex)
                {
                    Log.Write($"Unpair write failed: {ex.Message}");
                }
            }

            _config.TokenHex = null;
            _config.WatchName = null;
            _store.Save(_config);
            await _ble.ForgetAsync();
            UpdateStatus(LinkState.NotPaired);
            UpdatePairingVisibility();
            ResetBattery();
            PairCodePanel.Visibility = Visibility.Collapsed;
            LastSeenText.Text = "Pair your watch to begin.";
            PairNoticeText.Text = "Watch forgotten. Pair again.";
            Notice("Watch forgotten.");
        }
        finally
        {
            _busy = false;
            UpdatePairButtons();
        }
    }

    private void Prev_Click(object sender, RoutedEventArgs e) => _router.Handle(PcCommands.MediaPrev);

    private void Play_Click(object sender, RoutedEventArgs e) => _router.Handle(PcCommands.MediaPlayPause);

    private void Next_Click(object sender, RoutedEventArgs e) => _router.Handle(PcCommands.MediaNext);

    private void CloseAll_Click(object sender, RoutedEventArgs e) => _router.Handle(PcCommands.CloseAll);

    private void MinimizeAll_Click(object sender, RoutedEventArgs e) => _router.Handle(PcCommands.MinimizeAll);

    private void Lock_Click(object sender, RoutedEventArgs e) => _router.Handle(PcCommands.Lock);

    private void Autostart_Changed(object sender, RoutedEventArgs e)
    {
        if (!IsLoaded) return;
        var enabled = AutostartCheck.IsChecked == true;
        Autostart.SetEnabled(enabled);
        Notice(enabled ? "Orbit starts with Windows." : "Autostart turned off.");
    }

    private void OnTextStatus(int code)
    {
        Dispatcher.BeginInvoke(new Action(() =>
        {
            var (text, brush) = code switch
            {
                TextStatus.Inserted => ("Inserted into the focused field.", GoodBrush),
                TextStatus.Copied => ("No editable field — text copied to the clipboard.", GoodBrush),
                TextStatus.PasswordField => ("Password fields are not filled from the watch.", WarnBrush),
                TextStatus.TooLong => ("Text too long to transfer.", WarnBrush),
                TextStatus.Error => ("Text transfer failed.", ErrorBrush),
                _ => ("Ready for text from the watch.", MutedBrush),
            };

            TextStateText.Text = text;
            TextStateText.Foreground = brush;
        }));

        _ = SendTextStatusAsync(code);
    }

    /// <summary>Sends the outcome to the watch for its short status toast.</summary>
    private async Task SendTextStatusAsync(int code)
    {
        try
        {
            if (_ble.State != LinkState.Connected) return;
            await _ble.WriteAsync(BleProtocol.TextStatusPacket(code));
        }
        catch
        {
            // Cosmetic only; never surface a status-write failure to the user.
        }
    }

    private async Task SendPcAppsAsync()
    {
        try
        {
            if (_ble.State != LinkState.Connected) return;
            var apps = await Task.Run(() => _apps.Refresh());
            var json = _apps.ToCompactJson(apps);
            var session = Interlocked.Increment(ref _appsSession) & 0xFFFF;
            var chunks = BleProtocol.PcAppsChunks(session, json, _ble.LastMtu);
            foreach (var chunk in chunks)
            {
                if (_ble.State != LinkState.Connected) return;
                await _ble.WriteAsync(chunk);
            }
        }
        catch (Exception ex)
        {
            Log.Write($"Send PC apps failed: {ex.Message}");
        }
    }

    private void CopyToClipboard(string text)
    {
        if (Dispatcher.CheckAccess()) System.Windows.Clipboard.SetText(text);
        else Dispatcher.Invoke(new Action(() => System.Windows.Clipboard.SetText(text)));
    }

    private void OpenLog_Click(object sender, RoutedEventArgs e)
    {
        try
        {
            var directory = Path.GetDirectoryName(Log.Path);
            if (!string.IsNullOrEmpty(directory)) Process.Start("explorer.exe", $"\"{directory}\"");
        }
        catch (Exception ex)
        {
            Log.Write($"Open log folder failed: {ex.Message}");
            Notice("Could not open the log folder.");
        }
    }

    private void MinimizeWindow_Click(object sender, RoutedEventArgs e) => WindowState = WindowState.Minimized;

    private void CloseWindow_Click(object sender, RoutedEventArgs e) => HideToTray();

    private void HideToTray()
    {
        Hide();
        HiddenToTray?.Invoke();
    }

    private void DragArea_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
    {
        if (e.ButtonState == MouseButtonState.Pressed) DragMove();
    }

    private void Notice(string message)
    {
        NoticeText.Text = message;
        NoticeText.Visibility = Visibility.Visible;
        _noticeTimer.Stop();
        _noticeTimer.Start();
    }

    private static string SensitivityName(int level) => level switch
    {
        0 => "Slow",
        2 => "Fast",
        _ => "Normal",
    };
}
