using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Runtime.InteropServices;
using System.Windows.Forms;
using OrbitPC.Config;

namespace OrbitPC.Tray;

public sealed class TrayIcon : IDisposable
{
    private readonly MainWindow _window;
    private readonly NotifyIcon _icon;
    private readonly Icon _generatedIcon;
    private readonly ToolStripMenuItem _autostart;
    private bool _balloonShown;

    public TrayIcon(MainWindow window)
    {
        _window = window;
        _generatedIcon = CreateIcon();
        _icon = new NotifyIcon
        {
            Text = "Orbit",
            Icon = _generatedIcon,
            Visible = true,
        };

        _autostart = new ToolStripMenuItem("Start with Windows")
        {
            Checked = Autostart.IsEnabled(),
            CheckOnClick = true,
        };
        _autostart.Click += (_, _) => Autostart.SetEnabled(_autostart.Checked);

        var menu = new ContextMenuStrip();
        menu.Items.Add("Open", null, (_, _) => Open());
        menu.Items.Add("Pair watch", null, (_, _) => OpenPairing());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(_autostart);
        menu.Items.Add("Open log", null, (_, _) => OpenLog());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Quit", null, (_, _) => Quit());

        _icon.ContextMenuStrip = menu;
        _icon.DoubleClick += (_, _) => Open();
        _window.HiddenToTray += ShowBalloon;
    }

    public void Dispose()
    {
        _window.HiddenToTray -= ShowBalloon;
        _icon.Visible = false;
        _icon.Dispose();
        _generatedIcon.Dispose();
    }

    private void Open()
    {
        _window.Show();
        _window.WindowState = System.Windows.WindowState.Normal;
        _window.Activate();
    }

    private void OpenPairing()
    {
        Open();
        _window.ShowPairing();
    }

    private void OpenLog()
    {
        try
        {
            var directory = Path.GetDirectoryName(Log.Path);
            if (!string.IsNullOrEmpty(directory)) Process.Start("explorer.exe", $"\"{directory}\"");
        }
        catch (Exception ex)
        {
            Log.Write($"Tray open log failed: {ex.Message}");
        }
    }

    private async void Quit()
    {
        App.IsQuitting = true;
        Dispose();
        await _window.StopBleAsync();
        System.Windows.Application.Current.Shutdown();
    }

    private void ShowBalloon()
    {
        if (_balloonShown) return;
        _balloonShown = true;
        _icon.BalloonTipTitle = "Orbit";
        _icon.BalloonTipText = "Orbit is still running in the tray.";
        _icon.ShowBalloonTip(3000);
    }

    private static Icon CreateIcon()
    {
        using var bitmap = new Bitmap(32, 32);
        using (var graphics = Graphics.FromImage(bitmap))
        {
            graphics.SmoothingMode = SmoothingMode.AntiAlias;
            graphics.Clear(Color.Transparent);

            using var bgPath = new GraphicsPath();
            bgPath.AddArc(1f, 1f, 12f, 12f, 180f, 90f);
            bgPath.AddArc(19f, 1f, 12f, 12f, 270f, 90f);
            bgPath.AddArc(19f, 19f, 12f, 12f, 0f, 90f);
            bgPath.AddArc(1f, 19f, 12f, 12f, 90f, 90f);
            bgPath.CloseFigure();

            using var bgBrush = new SolidBrush(Color.FromArgb(0x08, 0x0B, 0x12));
            graphics.FillPath(bgBrush, bgPath);

            var orbitCyan = Color.FromArgb(0x64, 0xD2, 0xFF);
            using var ring = new Pen(orbitCyan, 2.5f);
            graphics.DrawEllipse(ring, 7.5f, 7.5f, 17f, 17f);

            using var satellite = new SolidBrush(orbitCyan);
            graphics.FillEllipse(satellite, 19.8f, 9.2f, 5f, 5f);
        }

        var handle = bitmap.GetHicon();
        try
        {
            using var temporary = Icon.FromHandle(handle);
            return (Icon)temporary.Clone();
        }
        finally
        {
            DestroyIcon(handle);
        }
    }

    [DllImport("user32.dll")]
    private static extern bool DestroyIcon(IntPtr handle);
}
