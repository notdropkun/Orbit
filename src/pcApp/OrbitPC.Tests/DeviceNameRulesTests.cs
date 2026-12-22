using System;
using System.Globalization;
using System.Linq;
using OrbitPC.Config;
using Xunit;

namespace OrbitPC.Tests;

public class DeviceNameRulesTests
{
    [Fact]
    public void NormalizesWhitespaceAndControlChars()
    {
        Assert.Equal("Desk PC", DeviceNameRules.Normalize("  Desk\t\n  PC  "));
        Assert.Equal("Orbit Watch", DeviceNameRules.Normalize("Orbit\0 Watch"));
        Assert.Null(DeviceNameRules.Normalize("   \t\n "));
        Assert.Null(DeviceNameRules.Normalize(null));
    }

    [Fact]
    public void CapsAt24CodePointsWithoutSplittingEmoji()
    {
        const string emoji = "\U0001F680";
        var raw = new string('a', 23) + emoji + "tail";
        var normalized = DeviceNameRules.Normalize(raw)!;
        Assert.Equal(24, new StringInfo(normalized).LengthInTextElements);
        Assert.EndsWith(emoji, normalized);
    }

    [Fact]
    public void DisplayUsesFallbackWhenBlank()
    {
        Assert.Equal("Wear OS", DeviceNameRules.Display("  ", "Wear OS"));
        Assert.Equal("Pixel 9", DeviceNameRules.Display(" Pixel   9 ", "Wear OS"));
    }

    [Fact]
    public void BleSafeStaysWithin16BytesAndNeverSplitsCodePoint()
    {
        var cjk = DeviceNameRules.BleSafe("一二三四五六七八九十", "Watch");
        Assert.True(System.Text.Encoding.UTF8.GetByteCount(cjk) <= 16);
        Assert.Equal("一二三四五", cjk);

        var emoji = string.Concat(Enumerable.Repeat("\U0001F680", 6));
        var safe = DeviceNameRules.BleSafe(emoji, "Watch");
        Assert.True(System.Text.Encoding.UTF8.GetByteCount(safe) <= 16);
        Assert.Equal(string.Concat(Enumerable.Repeat("\U0001F680", 4)), safe);

        var longAscii = DeviceNameRules.BleSafe("Galaxy Watch 6 Classic", "Watch");
        Assert.True(System.Text.Encoding.UTF8.GetByteCount(longAscii) <= 16);
        Assert.Equal("Galaxy Watch 6 C", longAscii);
    }

    [Fact]
    public void ParsesOptionalTrailingNamesAndRejectsMalformedBytes()
    {
        Assert.Null(DeviceNameRules.ParseOptionalUtf8(Array.Empty<byte>()));
        Assert.Null(DeviceNameRules.ParseOptionalUtf8(System.Text.Encoding.UTF8.GetBytes("   ")));
        Assert.Null(DeviceNameRules.ParseOptionalUtf8(new byte[] { 0xFF, 0xFE }));
        var packet = new byte[] { 1, 0x40, 80, 90, 1 }
            .Concat(System.Text.Encoding.UTF8.GetBytes(" Desk PC "))
            .ToArray();
        Assert.Equal("Desk PC", DeviceNameRules.ParseOptionalUtf8(packet, 5, 16));
    }
}
