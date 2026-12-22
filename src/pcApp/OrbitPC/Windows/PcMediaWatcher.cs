using Windows.Media.Control;

namespace OrbitPC.Windows;

public sealed record PcNowPlayingInfo(
    string Title,
    string? Artist,
    bool Playing,
    string? PackageName);

/// <summary>
/// Polls the Windows global media session (the same source the media keys
/// control) and reports when the now-playing summary changes. Only the compact
/// title, artist, play state and app id leave the PC.
/// </summary>
public sealed class PcMediaWatcher : IDisposable
{
    private static readonly TimeSpan PollInterval = TimeSpan.FromSeconds(2);

    private readonly CancellationTokenSource _cts = new();
    private readonly object _lock = new();
    private GlobalSystemMediaTransportControlsSessionManager? _manager;
    private PcNowPlayingInfo? _last;
    private Task? _loop;
    private string? _lastError;
    private bool _disposed;

    public event Action<PcNowPlayingInfo?>? Changed;

    public PcNowPlayingInfo? Current
    {
        get
        {
            lock (_lock) return _last;
        }
    }

    public void Start()
    {
        lock (_lock)
        {
            if (_disposed || _loop is not null) return;
            _loop = Task.Run(() => RunAsync(_cts.Token));
        }
    }

    private async Task RunAsync(CancellationToken token)
    {
        while (!token.IsCancellationRequested)
        {
            try
            {
                _manager ??= await GlobalSystemMediaTransportControlsSessionManager.RequestAsync();
                await PollAsync();
                _lastError = null;
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch (Exception ex)
            {
                var message = ex.GetType().Name + ": " + ex.Message;
                if (_lastError != message)
                {
                    _lastError = message;
                    Log.Write($"Media watcher unavailable: {message}");
                }
            }

            try
            {
                await Task.Delay(PollInterval, token);
            }
            catch (OperationCanceledException)
            {
                break;
            }
        }
    }

    private async Task PollAsync()
    {
        var manager = _manager;
        PcNowPlayingInfo? info = null;
        var session = manager?.GetCurrentSession();
        if (session is not null)
        {
            var playing = false;
            try
            {
                var playback = session.GetPlaybackInfo();
                playing = playback?.PlaybackStatus ==
                    GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing;
            }
            catch
            {
                // A closing session can reject playback queries; treat as paused.
            }

            try
            {
                var props = await session.TryGetMediaPropertiesAsync();
                var title = props?.Title?.Trim();
                if (!string.IsNullOrWhiteSpace(title))
                {
                    var artist = props?.Artist?.Trim();
                    var app = session.SourceAppUserModelId?.Trim();
                    info = new PcNowPlayingInfo(
                        title,
                        string.IsNullOrWhiteSpace(artist) ? null : artist,
                        playing,
                        string.IsNullOrWhiteSpace(app) ? null : app);
                }
            }
            catch
            {
                info = null;
            }
        }

        var changed = false;
        lock (_lock)
        {
            if (!Equals(_last, info))
            {
                _last = info;
                changed = true;
            }
        }
        if (!changed) return;

        try
        {
            Changed?.Invoke(info);
        }
        catch (Exception ex)
        {
            Log.Write($"Now-playing handler failed: {ex.Message}");
        }
    }

    public void Dispose()
    {
        Task? loop;
        lock (_lock)
        {
            if (_disposed) return;
            _disposed = true;
            loop = _loop;
            _loop = null;
        }
        try { _cts.Cancel(); } catch { }
        try { loop?.Wait(300); } catch { }
        _cts.Dispose();
    }
}
