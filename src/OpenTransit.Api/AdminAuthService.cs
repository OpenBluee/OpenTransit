using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace OpenTransit.Api;

public sealed record AdminSessionInfo(
    string   Email,
    string   Name,
    string?  Picture,
    DateTime ExpiresAtUtc
);

public sealed record GoogleAuthVerifyResult(
    bool              Ok,
    int               StatusCode,
    string?           Error,
    AdminSessionInfo? Session,
    string?           Token
);

public sealed class AdminAuthService {
    public const string CookieName = "ot_admin_session";
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(10) };

    private readonly byte[] _hmacSecret;
    private readonly HashSet<string> _allowedEmails;
    private readonly List<string> _googleClientIds;

    public string PrimaryGoogleClientId => _googleClientIds.FirstOrDefault() ?? "";
    public bool IsGoogleConfigured => _googleClientIds.Count > 0;
    public IReadOnlyCollection<string> AllowedEmails => _allowedEmails;

    public AdminAuthService(string cacheDir) {
        Directory.CreateDirectory(cacheDir);

        string envEmails = Environment.GetEnvironmentVariable("OPENTRANSIT_ADMIN_EMAILS")
            ?? "itsmeteddyhere@gmail.com,openblueorg@gmail.com";
        _allowedEmails = envEmails
            .Split([',', ';', ' '], StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
            .Select(e => e.ToLowerInvariant())
            .ToHashSet(StringComparer.OrdinalIgnoreCase);

        string envClientIds = Environment.GetEnvironmentVariable("OPENTRANSIT_GOOGLE_CLIENT_ID") ?? "";
        _googleClientIds = envClientIds
            .Split([',', ';', ' '], StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
            .Distinct(StringComparer.Ordinal)
            .ToList();

        // Also support local cacheDir/admin_config.json (no root/systemd edit required)
        string cfgPath = Path.Combine(cacheDir, "admin_config.json");
        if (File.Exists(cfgPath)) {
            try {
                using var doc = JsonDocument.Parse(File.ReadAllText(cfgPath));
                var root = doc.RootElement;
                if (_googleClientIds.Count == 0 && root.TryGetProperty("googleClientId", out var cidEl)) {
                    string cid = cidEl.GetString()?.Trim() ?? "";
                    if (!string.IsNullOrWhiteSpace(cid)) _googleClientIds.Add(cid);
                }
                if (root.TryGetProperty("adminEmails", out var emArr) && emArr.ValueKind == JsonValueKind.Array) {
                    foreach (var em in emArr.EnumerateArray()) {
                        string? e = em.GetString()?.Trim().ToLowerInvariant();
                        if (!string.IsNullOrWhiteSpace(e)) _allowedEmails.Add(e);
                    }
                }
            } catch { /* ignore malformed config */ }
        }

        string? envSecret = Environment.GetEnvironmentVariable("OPENTRANSIT_ADMIN_SECRET");
        if (!string.IsNullOrWhiteSpace(envSecret) && envSecret.Length >= 32) {
            _hmacSecret = SHA256.HashData(Encoding.UTF8.GetBytes(envSecret));
        } else {
            string keyPath = Path.Combine(cacheDir, "admin_secret.key");
            if (File.Exists(keyPath)) {
                _hmacSecret = Convert.FromBase64String(File.ReadAllText(keyPath).Trim());
            } else {
                _hmacSecret = RandomNumberGenerator.GetBytes(32);
                File.WriteAllText(keyPath, Convert.ToBase64String(_hmacSecret));
                try {
                    if (!OperatingSystem.IsWindows()) {
                        File.SetUnixFileMode(keyPath, UnixFileMode.UserRead | UnixFileMode.UserWrite);
                    }
                } catch { /* best-effort */ }
            }
        }
    }

    public async Task<GoogleAuthVerifyResult> VerifyGoogleIdTokenAsync(string idToken, CancellationToken ct) {
        if (!IsGoogleConfigured) {
            return new(false, 503, "Google OAuth Client ID is not configured on the server (set OPENTRANSIT_GOOGLE_CLIENT_ID).", null, null);
        }
        if (string.IsNullOrWhiteSpace(idToken) || idToken.Length > 8192) {
            return new(false, 400, "Missing or invalid Google ID token.", null, null);
        }

        try {
            string url = $"https://oauth2.googleapis.com/tokeninfo?id_token={Uri.EscapeDataString(idToken.Trim())}";
            using var resp = await Http.GetAsync(url, ct);
            if (!resp.IsSuccessStatusCode) {
                return new(false, 401, "Google rejected this ID token (expired or invalid).", null, null);
            }

            using var doc = await JsonDocument.ParseAsync(await resp.Content.ReadAsStreamAsync(ct), cancellationToken: ct);
            var root = doc.RootElement;

            string aud = root.TryGetProperty("aud", out var audEl) ? (audEl.GetString() ?? "") : "";
            if (!_googleClientIds.Contains(aud, StringComparer.Ordinal)) {
                return new(false, 401, "Token audience does not match OpenTransit Admin Client ID.", null, null);
            }

            string emailVerified = root.TryGetProperty("email_verified", out var evEl)
                ? (evEl.ValueKind == JsonValueKind.True ? "true" : (evEl.GetString() ?? ""))
                : "";
            if (!string.Equals(emailVerified, "true", StringComparison.OrdinalIgnoreCase)) {
                return new(false, 403, "Google account email is not verified.", null, null);
            }

            string email = (root.TryGetProperty("email", out var emEl) ? emEl.GetString() : null)?.Trim().ToLowerInvariant() ?? "";
            if (string.IsNullOrWhiteSpace(email) || !_allowedEmails.Contains(email)) {
                return new(false, 403, $"Access denied: {email} is not an authorized OpenTransit administrator.", null, null);
            }

            string name = (root.TryGetProperty("name", out var nEl) ? nEl.GetString() : null) ?? email;
            string? picture = root.TryGetProperty("picture", out var pEl) ? pEl.GetString() : null;

            DateTime exp = DateTime.UtcNow.AddDays(7);
            var session = new AdminSessionInfo(email, name, picture, exp);
            string token = SignSession(session);
            return new(true, 200, null, session, token);
        } catch (Exception ex) {
            return new(false, 502, $"Could not verify Google token: {ex.Message}", null, null);
        }
    }

    public AdminSessionInfo? TryAuthenticateRequest(HttpRequest req) {
        string? rawToken = null;
        string? authHeader = req.Headers.Authorization.FirstOrDefault();
        if (!string.IsNullOrWhiteSpace(authHeader) && authHeader.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase)) {
            rawToken = authHeader["Bearer ".Length..].Trim();
        } else if (req.Cookies.TryGetValue(CookieName, out string? cookieVal) && !string.IsNullOrWhiteSpace(cookieVal)) {
            rawToken = cookieVal.Trim();
        }

        if (string.IsNullOrWhiteSpace(rawToken)) return null;
        return VerifySignedSession(rawToken);
    }

    private string SignSession(AdminSessionInfo session) {
        byte[] payloadBytes = JsonSerializer.SerializeToUtf8Bytes(session);
        string payloadB64 = Base64UrlEncode(payloadBytes);
        byte[] sig = HMACSHA256.HashData(_hmacSecret, Encoding.UTF8.GetBytes(payloadB64));
        return $"{payloadB64}.{Base64UrlEncode(sig)}";
    }

    private AdminSessionInfo? VerifySignedSession(string token) {
        int dot = token.IndexOf('.');
        if (dot <= 0 || dot >= token.Length - 1) return null;
        string payloadB64 = token[..dot];
        string sigB64 = token[(dot + 1)..];
        try {
            byte[] expectedSig = HMACSHA256.HashData(_hmacSecret, Encoding.UTF8.GetBytes(payloadB64));
            byte[] providedSig = Base64UrlDecode(sigB64);
            if (!CryptographicOperations.FixedTimeEquals(expectedSig, providedSig)) return null;

            byte[] payloadBytes = Base64UrlDecode(payloadB64);
            var session = JsonSerializer.Deserialize<AdminSessionInfo>(payloadBytes);
            if (session is null || session.ExpiresAtUtc <= DateTime.UtcNow) return null;
            if (!_allowedEmails.Contains(session.Email)) return null;
            return session;
        } catch {
            return null;
        }
    }

    private static string Base64UrlEncode(byte[] data) =>
        Convert.ToBase64String(data).TrimEnd('=').Replace('+', '-').Replace('/', '_');

    private static byte[] Base64UrlDecode(string s) {
        string padded = s.Replace('-', '+').Replace('_', '/');
        switch (padded.Length % 4) {
            case 2: padded += "=="; break;
            case 3: padded += "="; break;
        }
        return Convert.FromBase64String(padded);
    }
}

