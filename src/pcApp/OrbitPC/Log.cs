using System.IO;

namespace OrbitPC;

public static class Log
{
    private const long MaxBytes = 1_048_576;
    private static readonly object Gate = new();
    private static string _path = System.IO.Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "Orbit",
        "orbit.log");

    public static string Path => _path;

    public static void Init(string path)
    {
        lock (Gate)
        {
            _path = path;
        }
    }

    public static void Write(string message)
    {
        lock (Gate)
        {
            try
            {
                var directory = System.IO.Path.GetDirectoryName(_path);
                if (!string.IsNullOrEmpty(directory)) Directory.CreateDirectory(directory);

                var file = new FileInfo(_path);
                if (file.Exists && file.Length > MaxBytes)
                {
                    var old = System.IO.Path.ChangeExtension(_path, ".old.log");
                    File.Move(_path, old, overwrite: true);
                }

                File.AppendAllText(
                    _path,
                    $"[{DateTime.Now:yyyy-MM-dd HH:mm:ss}] {message}{Environment.NewLine}");
            }
            catch
            {
                // Logging must never crash the app.
            }
        }
    }
}
