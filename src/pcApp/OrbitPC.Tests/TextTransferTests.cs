using System;
using System.Text;
using OrbitPC.Ble;
using OrbitPC.Input;
using Xunit;

namespace OrbitPC.Tests;

public class TextTransferTests
{
    [Fact]
    public void AssemblesMultiChunkUtf8HindiAndMultiline()
    {
        const string expected = "Hello, नमस्ते!\nSecond line · 🚀";
        var bytes = Encoding.UTF8.GetBytes(expected.Replace("\n", "\r\n"));
        var assembler = new TextAssembler();

        // Split right inside multi-byte Devanagari and emoji sequences to prove lossless assembly.
        var part1 = bytes[..7];
        var part2 = bytes[7..19];
        var part3 = bytes[19..];

        Assert.Equal(TextAssembleStatus.Pending, assembler.Add(new TextChunk(1, 0, 3, part1)).Status);
        Assert.Equal(TextAssembleStatus.Pending, assembler.Add(new TextChunk(1, 1, 3, part2)).Status);
        var final = assembler.Add(new TextChunk(1, 2, 3, part3));
        Assert.Equal(TextAssembleStatus.Complete, final.Status);
        Assert.Equal(expected, final.Text);
    }

    [Fact]
    public void RejectsOversizedText()
    {
        var assembler = new TextAssembler();
        var tooBig = new byte[TextAssembler.MaxTextBytes + 1];
        Array.Fill(tooBig, (byte)'a');
        var result = assembler.Add(new TextChunk(2, 0, 1, tooBig));
        Assert.Equal(TextAssembleStatus.TooLong, result.Status);
    }

    [Fact]
    public void RefusesPasswordFieldAndFallsBackToClipboardWhenNotEditable()
    {
        string? typed = null;
        string? copied = null;
        int? lastStatus = null;

        var passwordService = new TextTransferService(
            classifyFocus: () => FocusTarget.Password,
            typeText: s => { typed = s; return true; },
            copyText: s => copied = s,
            status: code => lastStatus = code);
        passwordService.Deliver("secret");
        Assert.Null(typed);
        Assert.Null(copied);
        Assert.Equal(TextStatus.PasswordField, lastStatus);

        var nonEditableService = new TextTransferService(
            classifyFocus: () => FocusTarget.None,
            typeText: s => { typed = s; return true; },
            copyText: s => copied = s,
            status: code => lastStatus = code);
        nonEditableService.Deliver("नमस्ते");
        Assert.Null(typed);
        Assert.Equal("नमस्ते", copied);
        Assert.Equal(TextStatus.Copied, lastStatus);

        var editableService = new TextTransferService(
            classifyFocus: () => FocusTarget.Editable,
            typeText: s => { typed = s; return true; },
            copyText: s => copied = s,
            status: code => lastStatus = code);
        editableService.Deliver("Hello\nWorld");
        Assert.Equal("Hello\nWorld", typed);
        Assert.Equal(TextStatus.Inserted, lastStatus);
    }
}
