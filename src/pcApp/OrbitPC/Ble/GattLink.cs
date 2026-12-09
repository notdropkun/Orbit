using Windows.Devices.Bluetooth;
using Windows.Devices.Bluetooth.GenericAttributeProfile;
using Windows.Security.Cryptography;

namespace OrbitPC.Ble;

internal sealed class GattLink : IDisposable
{
    private GattLink(
        BluetoothLEDevice device,
        GattDeviceService service,
        GattCharacteristic characteristic,
        GattSession session)
    {
        Device = device;
        Service = service;
        Characteristic = characteristic;
        Session = session;
    }

    public BluetoothLEDevice Device { get; }
    public GattDeviceService Service { get; }
    public GattCharacteristic Characteristic { get; }
    public GattSession Session { get; }

    public int MaxPduSize => Session.MaxPduSize;
    public string? LastDisconnectReason { get; private set; }

    /// <summary>
    /// Opens the device, service, characteristic, and session. Notifications are
    /// not enabled yet; call <see cref="SubscribeAsync"/> after attaching the
    /// ValueChanged handler so the first notification cannot be missed.
    /// </summary>
    public static async Task<GattLink?> ConnectAsync(ulong address)
    {
        BluetoothLEDevice? device = null;
        GattDeviceService? service = null;
        GattSession? session = null;
        try
        {
            device = await BluetoothLEDevice.FromBluetoothAddressAsync(address);
            if (device is null)
            {
                Log.Write("BLE connect failed: device not found.");
                return null;
            }

            var services = await device.GetGattServicesForUuidAsync(
                new Guid(PcUuid.Service),
                BluetoothCacheMode.Uncached);
            if (services.Status != GattCommunicationStatus.Success || services.Services.Count == 0)
            {
                Log.Write($"BLE service discovery failed: {services.Status}.");
                return null;
            }
            service = services.Services[0];

            var characteristics = await service.GetCharacteristicsForUuidAsync(
                new Guid(PcUuid.Control),
                BluetoothCacheMode.Uncached);
            if (characteristics.Status != GattCommunicationStatus.Success ||
                characteristics.Characteristics.Count == 0)
            {
                Log.Write($"BLE characteristic discovery failed: {characteristics.Status}.");
                return null;
            }
            var characteristic = characteristics.Characteristics[0];

            session = await GattSession.FromDeviceIdAsync(device.BluetoothDeviceId);
            if (session is null)
            {
                Log.Write("BLE session creation failed.");
                return null;
            }
            session.MaintainConnection = true;

            var link = new GattLink(device, service, characteristic, session);
            device = null;
            service = null;
            session = null;
            return link;
        }
        catch (Exception ex)
        {
            Log.Write($"BLE connect failed: {ex.Message}");
            return null;
        }
        finally
        {
            session?.Dispose();
            service?.Dispose();
            device?.Dispose();
        }
    }

    public async Task<bool> SubscribeAsync()
    {
        try
        {
            var status = await Characteristic.WriteClientCharacteristicConfigurationDescriptorAsync(
                GattClientCharacteristicConfigurationDescriptorValue.Notify);
            if (status != GattCommunicationStatus.Success)
                Log.Write($"BLE notification subscription failed: {status}.");
            return status == GattCommunicationStatus.Success;
        }
        catch (Exception ex)
        {
            Log.Write($"BLE notification subscription failed: {ex.Message}");
            return false;
        }
    }

    public async Task<bool> WriteAsync(byte[] data)
    {
        var buffer = CryptographicBuffer.CreateFromByteArray(data);
        var result = await Characteristic.WriteValueWithResultAsync(
            buffer,
            GattWriteOption.WriteWithResponse);
        return result.Status == GattCommunicationStatus.Success;
    }

    /// <summary>
    /// Blocks until the device or GATT session actually drops. WinRT raises both
    /// events; the 500 ms poll is a safety net for stacks that do not deliver
    /// them reliably.
    /// </summary>
    public async Task WaitForDisconnectAsync(CancellationToken token)
    {
        var closed = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
        var sessionWasActive = Session.SessionStatus == GattSessionStatus.Active ? 1 : 0;

        void OnConnectionStatusChanged(BluetoothLEDevice sender, object args)
        {
            if (sender.ConnectionStatus == BluetoothConnectionStatus.Connected) return;
            LastDisconnectReason ??= $"device status {sender.ConnectionStatus}";
            closed.TrySetResult(true);
        }

        void OnSessionStatusChanged(GattSession sender, GattSessionStatusChangedEventArgs args)
        {
            if (args.Status == GattSessionStatus.Active)
            {
                Interlocked.Exchange(ref sessionWasActive, 1);
                return;
            }
            // Ignore the initial Closed -> Active transition on some stacks.
            if (Volatile.Read(ref sessionWasActive) == 0) return;
            LastDisconnectReason ??= $"session status {args.Status}";
            closed.TrySetResult(true);
        }

        Device.ConnectionStatusChanged += OnConnectionStatusChanged;
        Session.SessionStatusChanged += OnSessionStatusChanged;
        try
        {
            while (!token.IsCancellationRequested)
            {
                if (Device.ConnectionStatus != BluetoothConnectionStatus.Connected)
                {
                    LastDisconnectReason ??= "device disconnected";
                    return;
                }
                if (Session.SessionStatus == GattSessionStatus.Active)
                {
                    Interlocked.Exchange(ref sessionWasActive, 1);
                }
                else if (Volatile.Read(ref sessionWasActive) == 1)
                {
                    LastDisconnectReason ??= "session closed";
                    return;
                }

                var delay = Task.Delay(TimeSpan.FromMilliseconds(500), token);
                await Task.WhenAny(closed.Task, delay);
                if (closed.Task.IsCompleted) return;
            }
        }
        catch (OperationCanceledException)
        {
            // Normal shutdown.
        }
        finally
        {
            Device.ConnectionStatusChanged -= OnConnectionStatusChanged;
            Session.SessionStatusChanged -= OnSessionStatusChanged;
        }
    }

    public void Dispose()
    {
        try
        {
            Session.MaintainConnection = false;
        }
        catch
        {
            // Session may already be closed by the stack.
        }

        Session.Dispose();
        Service.Dispose();
        Device.Dispose();
    }
}
