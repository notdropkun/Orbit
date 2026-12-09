using System;
using System.IO;
using Xunit;

namespace OrbitPC.Tests;

public class LogTests
{
    [Fact]
    public void WritesTimestampedLine()
    {
        var path = Path.Combine(Path.GetTempPath(), $"orbit-{Guid.NewGuid():N}.log");
        try
        {
            Log.Init(path);
            Log.Write("hello");
            var text = File.ReadAllText(path);
            Assert.Contains("hello", text);
            Assert.Matches(@"^\[\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\] hello", text.Trim());
            Assert.Equal(path, Log.Path);
        }
        finally
        {
            File.Delete(path);
        }
    }

    [Fact]
    public void RotatesWhenOverOneMegabyte()
    {
        var path = Path.Combine(Path.GetTempPath(), $"orbit-{Guid.NewGuid():N}.log");
        var old = Path.ChangeExtension(path, ".old.log");
        try
        {
            File.WriteAllBytes(path, new byte[1_048_577]);
            Log.Init(path);
            Log.Write("after rotation");
            Assert.True(File.Exists(old));
            Assert.Contains("after rotation", File.ReadAllText(path));
        }
        finally
        {
            File.Delete(path);
            File.Delete(old);
        }
    }
}
