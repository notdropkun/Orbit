using System.IO;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace OrbitPC.Config;

public sealed class OrbitConfig
{
    public string? WatchName { get; set; }
    public string? PcName { get; set; }
    public string? TokenHex { get; set; }
    public int Sensitivity { get; set; } = 1;
    public string Accent { get; set; } = "Blue";
    public bool PcSounds { get; set; }

    [JsonIgnore]
    public bool Paired => !string.IsNullOrEmpty(TokenHex);
}

public sealed class ConfigStore
{
    private static readonly JsonSerializerOptions Options = new() { WriteIndented = true };
    private readonly string _path;

    public ConfigStore(string path) => _path = path;

    public OrbitConfig Load()
    {
        try
        {
            if (!File.Exists(_path)) return new OrbitConfig();
            var json = File.ReadAllText(_path);
            return JsonSerializer.Deserialize<OrbitConfig>(json) ?? new OrbitConfig();
        }
        catch
        {
            return new OrbitConfig();
        }
    }

    public void Save(OrbitConfig config)
    {
        var directory = Path.GetDirectoryName(_path);
        if (!string.IsNullOrEmpty(directory)) Directory.CreateDirectory(directory);
        File.WriteAllText(_path, JsonSerializer.Serialize(config, Options));
    }
}
