namespace OrbitPC.Ble;

public sealed class CommandRouter
{
    private readonly Action _playPause;
    private readonly Action _next;
    private readonly Action _previous;
    private readonly Func<int> _closeAll;
    private readonly Action _minimizeAll;
    private readonly Action _lockPc;
    private readonly Action? _getApps;
    private readonly Func<string, bool>? _openApp;
    private readonly Action? _findPc;

    public CommandRouter(
        Action playPause,
        Action next,
        Action previous,
        Func<int> closeAll,
        Action minimizeAll,
        Action lockPc,
        Action? getApps = null,
        Func<string, bool>? openApp = null,
        Action? findPc = null)
    {
        _playPause = playPause;
        _next = next;
        _previous = previous;
        _closeAll = closeAll;
        _minimizeAll = minimizeAll;
        _lockPc = lockPc;
        _getApps = getApps;
        _openApp = openApp;
        _findPc = findPc;
    }

    public event Action<int>? CloseAllCompleted;

    public bool Handle(string command)
    {
        if (command.StartsWith(PcCommands.OpenAppPrefix, StringComparison.Ordinal))
        {
            var id = command[PcCommands.OpenAppPrefix.Length..];
            return _openApp is not null && id.Length > 0 && _openApp(id);
        }
        switch (command)
        {
            case PcCommands.MediaPlayPause:
                _playPause();
                return true;
            case PcCommands.MediaNext:
                _next();
                return true;
            case PcCommands.MediaPrev:
                _previous();
                return true;
            case PcCommands.CloseAll:
                var closed = _closeAll();
                CloseAllCompleted?.Invoke(closed);
                return true;
            case PcCommands.MinimizeAll:
                _minimizeAll();
                return true;
            case PcCommands.Lock:
                _lockPc();
                return true;
            case PcCommands.GetApps:
                _getApps?.Invoke();
                return _getApps is not null;
            case PcCommands.FindPc:
                _findPc?.Invoke();
                return _findPc is not null;
            default:
                return false;
        }
    }
}
