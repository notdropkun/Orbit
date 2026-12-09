using System.Diagnostics;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace OrbitPC.Windows;

public sealed record PcAppEntry(string Id, string Name, string ShellPath);

/// <summary>
/// Discovers launchable Windows applications (Start Menu + Store/UWP) via
/// shell:AppsFolder and launches only entries present in the discovered map.
/// </summary>
public sealed class PcAppRegistry
{
    private static readonly string[] ExcludedTerms =
    {
        "uninstall", "readme", "documentation", "manual", "faq", "website",
        "release notes", "license", "help", "changelog",
    };

    private readonly object _lock = new();
    private Dictionary<string, PcAppEntry> _entries = new(StringComparer.Ordinal);
    private List<PcAppEntry> _ordered = new();

    public IReadOnlyList<PcAppEntry> Refresh()
    {
        var discovered = EnumerateAppsSta();
        var map = new Dictionary<string, PcAppEntry>(discovered.Count, StringComparer.Ordinal);
        foreach (var entry in discovered)
        {
            map[entry.Id] = entry;
        }
        lock (_lock)
        {
            _entries = map;
            _ordered = discovered;
        }
        return discovered;
    }

    public string ToCompactJson(IReadOnlyList<PcAppEntry> apps)
    {
        var payload = apps.Select(a => new { i = a.Id, n = a.Name });
        return JsonSerializer.Serialize(payload);
    }

    public bool Launch(string id)
    {
        PcAppEntry? entry;
        lock (_lock)
        {
            if (!_entries.TryGetValue(id, out entry)) return false;
        }

        try
        {
            var info = new ProcessStartInfo("explorer.exe")
            {
                UseShellExecute = false,
            };
            info.ArgumentList.Add($@"shell:AppsFolder\{entry.ShellPath}");
            Process.Start(info);
            Log.Write($"Launched PC app: {entry.Name}");
            return true;
        }
        catch (Exception ex)
        {
            Log.Write($"Launch PC app failed ({entry.Name}): {ex.Message}");
            return false;
        }
    }

    public static bool IsLaunchableCandidate(string? name, string? path)
    {
        if (string.IsNullOrWhiteSpace(name) || string.IsNullOrWhiteSpace(path)) return false;
        var trimmedPath = path.Trim();
        if (trimmedPath.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
            trimmedPath.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
        {
            return false;
        }
        var lowerName = name.Trim().ToLowerInvariant();
        foreach (var term in ExcludedTerms)
        {
            if (lowerName.Contains(term, StringComparison.Ordinal)) return false;
        }
        return true;
    }

    public static string MakeId(string shellPath)
    {
        var hash = SHA256.HashData(Encoding.UTF8.GetBytes(shellPath));
        return Convert.ToHexString(hash, 0, 4).ToLowerInvariant();
    }

    private static List<PcAppEntry> EnumerateAppsSta()
    {
        List<PcAppEntry>? result = null;
        Exception? failure = null;
        var thread = new Thread(() =>
        {
            try
            {
                result = EnumerateShellApps();
            }
            catch (Exception ex)
            {
                failure = ex;
            }
        });
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
        thread.Join(TimeSpan.FromSeconds(5));
        if (failure is not null)
        {
            Log.Write($"App discovery fallback: {failure.Message}");
        }
        return result ?? EnumerateStartMenuFallback();
    }

    private static List<PcAppEntry> EnumerateShellApps()
    {
        var shellType = Type.GetTypeFromProgID("Shell.Application")
            ?? throw new InvalidOperationException("Shell.Application unavailable.");
        dynamic shell = Activator.CreateInstance(shellType)
            ?? throw new InvalidOperationException("Could not create Shell.Application.");
        dynamic folder = shell.NameSpace("shell:AppsFolder")
            ?? throw new InvalidOperationException("AppsFolder unavailable.");
        dynamic items = folder.Items();

        var seenNames = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var list = new List<PcAppEntry>();
        foreach (dynamic item in items)
        {
            string? name = item.Name as string;
            string? path = item.Path as string;
            if (!IsLaunchableCandidate(name, path)) continue;
            var cleanName = name!.Trim();
            if (!seenNames.Add(cleanName)) continue;
            var cleanPath = path!.Trim();
            list.Add(new PcAppEntry(MakeId(cleanPath), cleanName, cleanPath));
        }

        list.Sort((a, b) => string.Compare(a.Name, b.Name, StringComparison.OrdinalIgnoreCase));
        if (list.Count > 160) list.RemoveRange(160, list.Count - 160);
        return list;
    }

    private static List<PcAppEntry> EnumerateStartMenuFallback()
    {
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var list = new List<PcAppEntry>();
        var roots = new[]
        {
            Environment.GetFolderPath(Environment.SpecialFolder.CommonPrograms),
            Environment.GetFolderPath(Environment.SpecialFolder.Programs),
        };
        foreach (var root in roots)
        {
            if (string.IsNullOrEmpty(root) || !Directory.Exists(root)) continue;
            foreach (var file in Directory.EnumerateFiles(root, "*.lnk", SearchOption.AllDirectories))
            {
                var name = Path.GetFileNameWithoutExtension(file);
                if (!IsLaunchableCandidate(name, file) || !seen.Add(name)) continue;
                list.Add(new PcAppEntry(MakeId(file), name, file));
            }
        }
        list.Sort((a, b) => string.Compare(a.Name, b.Name, StringComparison.OrdinalIgnoreCase));
        if (list.Count > 160) list.RemoveRange(160, list.Count - 160);
        return list;
    }
}
