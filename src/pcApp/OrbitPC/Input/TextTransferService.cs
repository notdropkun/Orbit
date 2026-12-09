using System.IO;
using System.Text;
using OrbitPC.Ble;

namespace OrbitPC.Input;

public enum TextAssembleStatus
{
    Pending,
    Complete,
    TooLong,
    Invalid,
}

public sealed record TextAssembleResult(TextAssembleStatus Status, string? Text = null);

/// <summary>
/// Reassembles chunked UTF-8 text packets from the watch in memory.
/// </summary>
public sealed class TextAssembler
{
    public const int MaxTextBytes = 8192;
    public const int MaxChunks = 1024;

    private readonly object _lock = new();
    private int _session = -1;
    private int _totalChunks;
    private int _totalBytes;
    private byte[]?[]? _chunks;
    private int _received;

    public TextAssembleResult Add(TextChunk chunk)
    {
        lock (_lock)
        {
            if (chunk.TotalChunks <= 0 || chunk.TotalChunks > MaxChunks ||
                chunk.Sequence < 0 || chunk.Sequence >= chunk.TotalChunks ||
                chunk.Data.Length == 0)
            {
                ResetLocked();
                return new TextAssembleResult(TextAssembleStatus.Invalid);
            }

            if (chunk.Session != _session || _chunks is null || _totalChunks != chunk.TotalChunks)
            {
                ResetLocked();
                _session = chunk.Session;
                _totalChunks = chunk.TotalChunks;
                _chunks = new byte[chunk.TotalChunks][];
            }

            var existing = _chunks[chunk.Sequence];
            if (existing is null)
            {
                if (_totalBytes + chunk.Data.Length > MaxTextBytes)
                {
                    ResetLocked();
                    return new TextAssembleResult(TextAssembleStatus.TooLong);
                }
                _chunks[chunk.Sequence] = chunk.Data;
                _totalBytes += chunk.Data.Length;
                _received++;
            }

            if (_received < _totalChunks)
            {
                return new TextAssembleResult(TextAssembleStatus.Pending);
            }

            using var buffer = new MemoryStream(_totalBytes);
            foreach (var part in _chunks)
            {
                if (part is null)
                {
                    ResetLocked();
                    return new TextAssembleResult(TextAssembleStatus.Invalid);
                }
                buffer.Write(part, 0, part.Length);
            }

            ResetLocked();
            var text = Encoding.UTF8.GetString(buffer.ToArray())
                .Replace("\r\n", "\n")
                .Replace('\r', '\n');
            return text.Length == 0
                ? new TextAssembleResult(TextAssembleStatus.Invalid)
                : new TextAssembleResult(TextAssembleStatus.Complete, text);
        }
    }

    public void Reset()
    {
        lock (_lock)
        {
            ResetLocked();
        }
    }

    private void ResetLocked()
    {
        _session = -1;
        _totalChunks = 0;
        _totalBytes = 0;
        _chunks = null;
        _received = 0;
    }
}

/// <summary>
/// Receives plain text from the watch keyboard (Gboard / voice typing),
/// verifies the focused Windows target, and types it or copies it safely.
/// </summary>
public sealed class TextTransferService
{
    private readonly Func<FocusTarget> _classifyFocus;
    private readonly Func<string, bool> _typeText;
    private readonly Action<string> _copyText;
    private readonly Action<int> _status;
    private readonly TextAssembler _assembler = new();

    public TextTransferService(
        Func<FocusTarget> classifyFocus,
        Func<string, bool> typeText,
        Action<string> copyText,
        Action<int> status)
    {
        _classifyFocus = classifyFocus;
        _typeText = typeText;
        _copyText = copyText;
        _status = status;
    }

    public void OnTextChunk(TextChunk chunk)
    {
        var result = _assembler.Add(chunk);
        switch (result.Status)
        {
            case TextAssembleStatus.Pending:
                return;
            case TextAssembleStatus.TooLong:
                Report(TextStatus.TooLong);
                return;
            case TextAssembleStatus.Invalid:
                Report(TextStatus.Error);
                return;
            case TextAssembleStatus.Complete when result.Text is { Length: > 0 } text:
                _ = Task.Run(() => Deliver(text));
                return;
        }
    }

    public void CancelCurrent() => _assembler.Reset();

    public void Deliver(string text)
    {
        try
        {
            var target = _classifyFocus();
            if (target == FocusTarget.Password)
            {
                Report(TextStatus.PasswordField);
                return;
            }
            if (target == FocusTarget.Editable && _typeText(text))
            {
                Report(TextStatus.Inserted);
                return;
            }

            _copyText(text);
            Report(TextStatus.Copied);
        }
        catch (Exception ex)
        {
            Log.Write($"Text delivery failed: {ex.Message}");
            Report(TextStatus.Error);
        }
    }

    private void Report(int code)
    {
        try
        {
            _status(code);
        }
        catch (Exception ex)
        {
            Log.Write($"Text status callback failed: {ex.Message}");
        }
    }
}
