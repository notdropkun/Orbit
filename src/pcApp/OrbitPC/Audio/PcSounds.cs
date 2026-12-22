using System.Collections.Generic;
using System.IO;
using System.Media;
using System.Reflection;

namespace OrbitPC.Audio;

/// <summary>
/// Optional link feedback on the PC.
///
/// Off by default, and deliberately so: the watch already announces the link, so a
/// desktop that beeps on its own is worse than one that stays quiet. The toggle in
/// Settings is for people who keep the PC's speakers up and glance at the screen,
/// not at their wrist. The three clips are the same masters the watch plays, so both
/// devices sound like one product.
/// </summary>
public static class PcSounds
{
    public enum Cue
    {
        Connecting,
        Connected,
        Disconnected,
    }

    private static readonly Dictionary<Cue, SoundPlayer> Players = new();
    private static readonly object Gate = new();

    public static bool Enabled { get; set; }

    public static void Play(Cue cue)
    {
        if (!Enabled) return;

        try
        {
            // SoundPlayer.Play is asynchronous, so a slow disk never stalls the UI thread.
            PlayerFor(cue)?.Play();
        }
        catch
        {
            // A machine with no output device must never break the link.
        }
    }

    private static SoundPlayer? PlayerFor(Cue cue)
    {
        lock (Gate)
        {
            if (Players.TryGetValue(cue, out var existing)) return existing;

            var name = cue switch
            {
                Cue.Connecting => "orbit_connecting.wav",
                Cue.Connected => "orbit_connected.wav",
                _ => "orbit_disconnected.wav",
            };

            using var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream(name);
            if (stream is null) return null;

            // SoundPlayer needs a seekable stream, and the assembly stream is not
            // guaranteed to be one, so copy it into memory once.
            var buffer = new MemoryStream();
            stream.CopyTo(buffer);
            buffer.Position = 0;

            var player = new SoundPlayer(buffer);
            try
            {
                player.Load();
            }
            catch
            {
                return null;
            }

            Players[cue] = player;
            return player;
        }
    }
}
