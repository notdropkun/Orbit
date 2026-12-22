using System.Buffers.Binary;
using System.Security.Cryptography;
using System.Text;

namespace OrbitPC.Lan;

/// <summary>
/// ECDH P-256 + AES-GCM helpers shared with the watch-side protocol.
/// The shared secret is SHA-256(ECDH raw secret), exactly like the watch.
/// </summary>
public static class LanCrypto
{
    public static ECDiffieHellman GenerateKeyPair()
    {
        var ecdh = ECDiffieHellman.Create(ECCurve.NamedCurves.nistP256);
        return ecdh;
    }

    public static byte[] DeriveSharedKey(ECDiffieHellman mine, byte[] peerSubjectPublicKeyInfo)
    {
        using var peer = ECDiffieHellman.Create();
        peer.ImportSubjectPublicKeyInfo(peerSubjectPublicKeyInfo, out _);
        var raw = mine.DeriveRawSecretAgreement(peer.PublicKey);
        return SHA256.HashData(raw);
    }

    public static string SasCode(byte[] sharedKey, byte[] aPub, byte[] bPub)
    {
        var (first, second) = Compare(aPub, bPub) <= 0 ? (aPub, bPub) : (bPub, aPub);
        var input = new byte[sharedKey.Length + first.Length + second.Length];
        Buffer.BlockCopy(sharedKey, 0, input, 0, sharedKey.Length);
        Buffer.BlockCopy(first, 0, input, sharedKey.Length, first.Length);
        Buffer.BlockCopy(second, 0, input, sharedKey.Length + first.Length, second.Length);
        var digest = SHA256.HashData(input);
        var num = BinaryPrimitives.ReadInt32BigEndian(digest) & 0x7FFFFFFF;
        return (num % 1_000_000).ToString("D6");
    }

    public static byte[] Hmac16(byte[] key, byte opcode, byte[] payload)
    {
        var input = new byte[1 + payload.Length];
        input[0] = opcode;
        Buffer.BlockCopy(payload, 0, input, 1, payload.Length);
        return HMACSHA256.HashData(key, input)[..16];
    }

    public static bool Verify(byte[] expected, byte[] actual) =>
        expected.Length == actual.Length && CryptographicOperations.FixedTimeEquals(expected, actual);

    public static byte[] Seal(byte[] key, byte opcode, byte[] payload, byte[]? nonce = null)
    {
        nonce ??= RandomNumberGenerator.GetBytes(12);
        var body = new byte[nonce.Length + payload.Length + 16];
        Buffer.BlockCopy(nonce, 0, body, 0, nonce.Length);
        using var aes = new AesGcm(key, 16);
        aes.Encrypt(nonce, payload, body.AsSpan(nonce.Length, payload.Length), body.AsSpan(nonce.Length + payload.Length, 16), new[] { opcode });
        return body;
    }

    public static byte[]? Open(byte[] key, byte opcode, byte[] body)
    {
        if (body.Length < 12 + 16) return null;
        try
        {
            var nonce = body.AsSpan(0, 12);
            var tag = body.AsSpan(body.Length - 16, 16);
            var cipher = body.AsSpan(12, body.Length - 12 - 16);
            var plain = new byte[cipher.Length];
            using var aes = new AesGcm(key, 16);
            aes.Decrypt(nonce, cipher, tag, plain, new[] { opcode });
            return plain;
        }
        catch (CryptographicException)
        {
            return null;
        }
    }

    public static byte[] RandomBytes(int size) => RandomNumberGenerator.GetBytes(size);

    public static string ToHex(byte[] bytes) => Convert.ToHexString(bytes).ToLowerInvariant();

    public static byte[]? FromHex(string hex) => Convert.FromHexString(hex.Replace("-", string.Empty));

    public static int Compare(byte[] a, byte[] b)
    {
        var min = Math.Min(a.Length, b.Length);
        for (var i = 0; i < min; i++)
        {
            var cmp = a[i] - b[i];
            if (cmp != 0) return cmp;
        }
        return a.Length - b.Length;
    }
}
