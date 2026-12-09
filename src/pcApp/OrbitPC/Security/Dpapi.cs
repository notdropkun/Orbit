using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Text;

namespace OrbitPC.Security;

/// <summary>
/// Windows DPAPI protection for the cloud transcription key. The ciphertext is
/// tied to the current Windows user; there is no plaintext fallback.
/// </summary>
public static class Dpapi
{
    private const uint UiForbidden = 0x1;

    public static string Protect(string plainText)
    {
        if (string.IsNullOrEmpty(plainText)) throw new ArgumentException("Text is empty.", nameof(plainText));
        var cipher = Transform(Encoding.UTF8.GetBytes(plainText), protect: true);
        return Convert.ToBase64String(cipher);
    }

    public static string Unprotect(string protectedBase64)
    {
        if (string.IsNullOrWhiteSpace(protectedBase64))
            throw new ArgumentException("Protected text is empty.", nameof(protectedBase64));
        var plain = Transform(Convert.FromBase64String(protectedBase64), protect: false);
        return Encoding.UTF8.GetString(plain);
    }

    private static byte[] Transform(byte[] input, bool protect)
    {
        var source = new DataBlob
        {
            CbData = input.Length,
            PbData = Marshal.AllocHGlobal(input.Length),
        };
        try
        {
            Marshal.Copy(input, 0, source.PbData, input.Length);
            var output = new DataBlob();
            bool ok;
            if (protect)
            {
                ok = CryptProtectData(
                    ref source,
                    null,
                    IntPtr.Zero,
                    IntPtr.Zero,
                    IntPtr.Zero,
                    UiForbidden,
                    ref output);
            }
            else
            {
                ok = CryptUnprotectData(
                    ref source,
                    out var description,
                    IntPtr.Zero,
                    IntPtr.Zero,
                    IntPtr.Zero,
                    UiForbidden,
                    ref output);
                if (description != IntPtr.Zero) LocalFree(description);
            }

            if (!ok) throw new Win32Exception(Marshal.GetLastWin32Error());
            try
            {
                var result = new byte[output.CbData];
                Marshal.Copy(output.PbData, result, 0, result.Length);
                return result;
            }
            finally
            {
                LocalFree(output.PbData);
            }
        }
        finally
        {
            Marshal.FreeHGlobal(source.PbData);
        }
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct DataBlob
    {
        public int CbData;
        public IntPtr PbData;
    }

    [DllImport("crypt32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
    private static extern bool CryptProtectData(
        ref DataBlob dataIn,
        string? description,
        IntPtr optionalEntropy,
        IntPtr reserved,
        IntPtr promptStruct,
        uint flags,
        ref DataBlob dataOut);

    [DllImport("crypt32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
    private static extern bool CryptUnprotectData(
        ref DataBlob dataIn,
        out IntPtr description,
        IntPtr optionalEntropy,
        IntPtr reserved,
        IntPtr promptStruct,
        uint flags,
        ref DataBlob dataOut);

    [DllImport("kernel32.dll")]
    private static extern IntPtr LocalFree(IntPtr memory);
}
