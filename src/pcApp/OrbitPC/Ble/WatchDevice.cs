namespace OrbitPC.Ble;

public sealed record WatchDevice(string Name, ulong Address);

public sealed record PairingResult(
    bool Success,
    string? TokenHex,
    string? WatchName,
    string Message);
