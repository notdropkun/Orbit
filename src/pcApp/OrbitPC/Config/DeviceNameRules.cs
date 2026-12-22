using System.Globalization;
using System.Text;

namespace OrbitPC.Config;

public static class DeviceNameRules
{
    public const int MaxDisplayChars = 24;
    public const int MaxBleNameBytes = 16;

    public static string? Normalize(string? raw)
    {
        if (raw is null) return null;
        var builder = new StringBuilder();
        var count = 0;
        var pendingSpace = false;
        for (var i = 0; i < raw.Length; i++)
        {
            int codePoint;
            if (char.IsHighSurrogate(raw[i]) && i + 1 < raw.Length && char.IsLowSurrogate(raw[i + 1]))
            {
                codePoint = char.ConvertToUtf32(raw[i], raw[i + 1]);
                i++;
            }
            else if (char.IsSurrogate(raw[i]))
            {
                continue;
            }
            else
            {
                codePoint = raw[i];
            }

            if (codePoint is 0x00AD or 0x200B or 0x200C or 0x200D or 0xFEFF) continue;
            if (codePoint < 0x20 || (codePoint >= 0x7F && codePoint <= 0x9F)) continue;
            if (Rune.IsWhiteSpace(new Rune(codePoint)))
            {
                if (builder.Length > 0) pendingSpace = true;
                continue;
            }
            if (builder.Length == 0 && codePoint == 0x20) continue;
            if (pendingSpace)
            {
                if (count >= MaxDisplayChars) break;
                builder.Append(' ');
                count++;
                pendingSpace = false;
            }
            if (count >= MaxDisplayChars) break;
            builder.Append(char.ConvertFromUtf32(codePoint));
            count++;
        }
        return builder.Length > 0 ? builder.ToString() : null;
    }

    public static string Display(string? raw, string fallback) =>
        Normalize(raw) ?? Normalize(fallback) ?? "";

    public static string BleSafe(string? raw, string fallback)
    {
        var text = Display(raw, fallback);
        var builder = new StringBuilder();
        var bytes = 0;
        for (var i = 0; i < text.Length; i++)
        {
            int codePoint;
            int chars;
            if (char.IsHighSurrogate(text[i]) && i + 1 < text.Length && char.IsLowSurrogate(text[i + 1]))
            {
                codePoint = char.ConvertToUtf32(text[i], text[i + 1]);
                chars = 2;
            }
            else if (char.IsSurrogate(text[i]))
            {
                continue;
            }
            else
            {
                codePoint = text[i];
                chars = 1;
            }
            var piece = text.Substring(i, chars);
            var size = Encoding.UTF8.GetByteCount(piece);
            if (bytes + size > MaxBleNameBytes) break;
            builder.Append(piece);
            bytes += size;
            if (chars == 2) i++;
        }
        return builder.ToString();
    }

    public static string? ParseOptionalUtf8(byte[] payload, int offset = 0, int maxBytes = MaxBleNameBytes)
    {
        if (payload is null || offset < 0 || offset >= payload.Length || maxBytes <= 0) return null;
        var length = Math.Min(maxBytes, payload.Length - offset);
        if (length <= 0) return null;
        try
        {
            var strict = new UTF8Encoding(encoderShouldEmitUTF8Identifier: false, throwOnInvalidBytes: true);
            var decoded = strict.GetString(payload, offset, length);
            return Normalize(decoded);
        }
        catch (DecoderFallbackException)
        {
            return null;
        }
        catch (ArgumentException)
        {
            return null;
        }
    }
}
