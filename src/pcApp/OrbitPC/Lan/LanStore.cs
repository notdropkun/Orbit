using System.IO;
using System.Security.Cryptography;
using System.Text.Json;

namespace OrbitPC.Lan;

public sealed class LanPairingRecord
{
    public string PcId { get; set; } = "";
    public string PcName { get; set; } = "";
    public string WatchId { get; set; } = "";
    public string WatchName { get; set; } = "";
    public string KeyHex { get; set; } = "";
}

/// <summary>
/// Stores the Windows LAN pairing separately from the BLE token so both links
/// can be paired and forgotten independently without touching user data.
/// </summary>
public sealed class LanStore
{
    private static readonly JsonSerializerOptions Options = new() { WriteIndented = true };
    private readonly string _path;
    private readonly object _lock = new();

    public LanStore(string path) => _path = path;

    public LanPairingRecord Load()
    {
        lock (_lock)
        {
            try
            {
                if (File.Exists(_path))
                {
                    var json = File.ReadAllText(_path);
                    var record = JsonSerializer.Deserialize<LanPairingRecord>(json);
                    if (record is not null && EnsureIdentity(record))
                    {
                        return record;
                    }
                }
            }
            catch
            {
                // A corrupt record simply means "pair again".
            }

            var fresh = new LanPairingRecord();
            EnsureIdentity(fresh);
            return fresh;
        }
    }

    public void Save(LanPairingRecord record)
    {
        lock (_lock)
        {
            EnsureIdentity(record);
            var dir = Path.GetDirectoryName(_path);
            if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
            File.WriteAllText(_path, JsonSerializer.Serialize(record, Options));
        }
    }

    public void Clear()
    {
        lock (_lock)
        {
            var record = new LanPairingRecord();
            EnsureIdentity(record);
            Save(record);
        }
    }

    public static bool EnsureIdentity(LanPairingRecord record, string? defaultPcName = null)
    {
        if (string.IsNullOrWhiteSpace(record.PcId) || record.PcId.Length < 4)
        {
            record.PcId = Convert.ToHexString(RandomNumberGenerator.GetBytes(4)).ToLowerInvariant();
        }
        if (string.IsNullOrWhiteSpace(record.PcName))
        {
            record.PcName = OrbitPC.Config.DeviceNameRules.Normalize(defaultPcName)
                ?? OrbitPC.Config.DeviceNameRules.Normalize(Environment.MachineName)
                ?? "PC";
        }
        return true;
    }
}
