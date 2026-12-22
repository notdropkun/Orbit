using System.Runtime.InteropServices;
using OrbitPC.Ble;

namespace OrbitPC.Input;

public sealed class InputController
{
    private const uint InputMouse = 0;
    private const uint InputKeyboard = 1;

    private const uint MouseMove = 0x0001;
    private const uint LeftDown = 0x0002;
    private const uint LeftUp = 0x0004;
    private const uint RightDown = 0x0008;
    private const uint RightUp = 0x0010;
    private const uint MouseAbsolute = 0x8000;
    private const uint MouseVirtualDesk = 0x4000;
    private const uint MouseWheel = 0x0800;
    private const uint KeyUp = 0x0002;
    private const uint KeyUnicode = 0x0004;

    private const int SmCxScreen = 0;
    private const int SmCyScreen = 1;
    private const int SmXVirtualScreen = 76;
    private const int SmYVirtualScreen = 77;
    private const int SmCxVirtualScreen = 78;
    private const int SmCyVirtualScreen = 79;

    private double _remX;
    private double _remY;

    private const ushort VkReturn = 0x0D;
    private const ushort VkMediaNextTrack = 0xB0;
    private const ushort VkMediaPrevTrack = 0xB1;
    private const ushort VkMediaPlayPause = 0xB3;

    /// <summary>
    /// Moves the cursor by a relative delta using absolute injection. This keeps
    /// the mapping independent of Windows pointer acceleration and the cursor's
    /// current position, so fast and slow movement share one predictable gain.
    /// </summary>
    public void MoveRelative(int dx, int dy)
    {
        if (dx == 0 && dy == 0) return;
        if (!GetCursorPos(out var current)) return;

        var left = GetSystemMetrics(SmXVirtualScreen);
        var top = GetSystemMetrics(SmYVirtualScreen);
        var width = GetSystemMetrics(SmCxVirtualScreen);
        var height = GetSystemMetrics(SmCyVirtualScreen);
        if (width <= 0 || height <= 0) return;

        var primaryHeight = GetSystemMetrics(SmCyScreen);
        var resScale = primaryHeight > 0 ? Math.Clamp(primaryHeight / 1080.0, 0.70, 2.5) : 1.0;
        _remX += dx * resScale;
        _remY += dy * resScale;
        var scaledDx = (int)Math.Truncate(_remX);
        var scaledDy = (int)Math.Truncate(_remY);
        _remX -= scaledDx;
        _remY -= scaledDy;
        if (scaledDx == 0 && scaledDy == 0) return;

        var (x, y) = CursorMath.Step(current.X, current.Y, scaledDx, scaledDy, left, top, width, height);
        var (nx, ny) = CursorMath.ToAbsolute(x, y, left, top, width, height);
        Send(new Input
        {
            Type = InputMouse,
            Data = new InputUnion
            {
                Mouse = new MouseInput
                {
                    Dx = nx,
                    Dy = ny,
                    Flags = MouseMove | MouseAbsolute | MouseVirtualDesk,
                },
            },
        });
    }

    public void Click(bool right)
    {
        Send(
            new Input
            {
                Type = InputMouse,
                Data = new InputUnion
                {
                    Mouse = new MouseInput { Flags = right ? RightDown : LeftDown },
                },
            },
            new Input
            {
                Type = InputMouse,
                Data = new InputUnion
                {
                    Mouse = new MouseInput { Flags = right ? RightUp : LeftUp },
                },
            });
    }

    /// <summary>
    /// Moves to the watch's normalized position (0..65535 over the virtual
    /// desktop). Absolute injection ignores Windows pointer acceleration.
    /// </summary>
    public void MoveAbsolute(int nx, int ny)
    {
        Send(new Input
        {
            Type = InputMouse,
            Data = new InputUnion
            {
                Mouse = new MouseInput
                {
                    Dx = Math.Clamp(nx, 0, 65535),
                    Dy = Math.Clamp(ny, 0, 65535),
                    Flags = MouseMove | MouseAbsolute | MouseVirtualDesk,
                },
            },
        });
    }

    public void MouseButton(bool right, bool down)
    {
        var flags = right
            ? (down ? RightDown : RightUp)
            : (down ? LeftDown : LeftUp);
        Send(new Input
        {
            Type = InputMouse,
            Data = new InputUnion { Mouse = new MouseInput { Flags = flags } },
        });
    }

    /// <summary>
    /// Sends a Windows wheel delta. A detent is 120; positive scrolls up.
    /// </summary>
    public void Wheel(int delta)
    {
        if (delta == 0) return;
        Send(new Input
        {
            Type = InputMouse,
            Data = new InputUnion
            {
                Mouse = new MouseInput
                {
                    MouseData = unchecked((uint)delta),
                    Flags = MouseWheel,
                },
            },
        });
    }

    /// <summary>Belt-and-braces release for disconnect, app stop and voice.</summary>
    public void ReleaseButtons()
    {
        Send(
            new Input
            {
                Type = InputMouse,
                Data = new InputUnion { Mouse = new MouseInput { Flags = LeftUp } },
            },
            new Input
            {
                Type = InputMouse,
                Data = new InputUnion { Mouse = new MouseInput { Flags = RightUp } },
            });
    }

    /// <summary>
    /// Types plain Unicode text into the focused window without touching the
    /// clipboard or interpreting commands. Newlines send Return; surrogate pairs
    /// stay in the same SendInput batch.
    /// </summary>
    public bool TypeText(string text)
    {
        if (string.IsNullOrEmpty(text)) return false;
        var normalized = text.Replace("\r\n", "\n").Replace('\r', '\n');
        const int chunkSize = 64;
        var ok = true;
        var start = 0;
        while (start < normalized.Length)
        {
            var count = Math.Min(chunkSize, normalized.Length - start);
            if (count > 1 && char.IsHighSurrogate(normalized[start + count - 1]))
            {
                count--;
            }

            var inputs = new Input[count * 2];
            for (var i = 0; i < count; i++)
            {
                var ch = normalized[start + i];
                if (ch == '\n')
                {
                    inputs[i * 2] = new Input
                    {
                        Type = InputKeyboard,
                        Data = new InputUnion { Keyboard = new KeyboardInput { VirtualKey = VkReturn } },
                    };
                    inputs[i * 2 + 1] = new Input
                    {
                        Type = InputKeyboard,
                        Data = new InputUnion
                        {
                            Keyboard = new KeyboardInput { VirtualKey = VkReturn, Flags = KeyUp },
                        },
                    };
                }
                else
                {
                    inputs[i * 2] = new Input
                    {
                        Type = InputKeyboard,
                        Data = new InputUnion
                        {
                            Keyboard = new KeyboardInput { ScanCode = ch, Flags = KeyUnicode },
                        },
                    };
                    inputs[i * 2 + 1] = new Input
                    {
                        Type = InputKeyboard,
                        Data = new InputUnion
                        {
                            Keyboard = new KeyboardInput
                            {
                                ScanCode = ch,
                                Flags = KeyUnicode | KeyUp,
                            },
                        },
                    };
                }
            }

            if (SendInput((uint)inputs.Length, inputs, Marshal.SizeOf<Input>()) != inputs.Length)
                ok = false;
            start += count;
        }
        return ok;
    }

    public void MediaKey(string command)
    {
        var key = command switch
        {
            PcCommands.MediaPlayPause => VkMediaPlayPause,
            PcCommands.MediaNext => VkMediaNextTrack,
            PcCommands.MediaPrev => VkMediaPrevTrack,
            _ => (ushort)0,
        };
        if (key == 0) return;

        Send(
            new Input
            {
                Type = InputKeyboard,
                Data = new InputUnion { Keyboard = new KeyboardInput { VirtualKey = key } },
            },
            new Input
            {
                Type = InputKeyboard,
                Data = new InputUnion
                {
                    Keyboard = new KeyboardInput { VirtualKey = key, Flags = KeyUp },
                },
            });
    }

    private static void Send(params Input[] inputs)
    {
        if (inputs.Length == 0) return;
        SendInput((uint)inputs.Length, inputs, Marshal.SizeOf<Input>());
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct Input
    {
        public uint Type;
        public InputUnion Data;
    }

    [StructLayout(LayoutKind.Explicit)]
    private struct InputUnion
    {
        [FieldOffset(0)] public MouseInput Mouse;
        [FieldOffset(0)] public KeyboardInput Keyboard;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MouseInput
    {
        public int Dx;
        public int Dy;
        public uint MouseData;
        public uint Flags;
        public uint Time;
        public IntPtr ExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct KeyboardInput
    {
        public ushort VirtualKey;
        public ushort ScanCode;
        public uint Flags;
        public uint Time;
        public IntPtr ExtraInfo;
    }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint count, Input[] inputs, int size);

    [StructLayout(LayoutKind.Sequential)]
    private struct Point
    {
        public int X;
        public int Y;
    }

    [DllImport("user32.dll")]
    private static extern bool GetCursorPos(out Point point);

    [DllImport("user32.dll")]
    private static extern int GetSystemMetrics(int index);
}
