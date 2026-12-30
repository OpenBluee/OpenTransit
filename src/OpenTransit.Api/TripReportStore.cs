using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace OpenTransit.Api;

public sealed record TripReportDto(
    string   Id,
    string   Country,
    int      TripId,
    string   Date,
    string   Category,
    string?  SubCategory,
    string?  Note,
    bool     OnSite,
    DateTime CreatedAtUtc,
    DateTime ExpiresAtUtc,
    int      Confirms,
    int      Resolved
);

public sealed record TripReportCreateRequest(
    string? Country,
    int     TripId,
    string? Date,
    string  Category,
    string? SubCategory,
    string? Note,
    bool    OnSite = false,
    double? Lat = null,
    double? Lon = null,
    int?    TtlMinutes = null
);

public sealed record TripReportVoteRequest(
    string Action // "confirm" | "resolve"
);

internal sealed class StoredTripReport {
    public string Id { get; set; } = "";
    public string Country { get; set; } = "cz";
    public int TripId { get; set; }
    public string Date { get; set; } = "";
    public string Category { get; set; } = "";
    public string? SubCategory { get; set; }
    public string? Note { get; set; }
    public bool OnSite { get; set; }
    public DateTime CreatedAtUtc { get; set; }
    public DateTime ExpiresAtUtc { get; set; }
    public Dictionary<string, string> Votes { get; set; } = new(StringComparer.Ordinal);
}

public sealed class TripReportStore {
    private static readonly HashSet<string> AllowedCategories = new(StringComparer.OrdinalIgnoreCase) {
        "crowded", "no_wifi", "no_power", "ac_issue",
        "platform_change", "disruption", "passenger_issue", "staff_issue"
    };

    private readonly string _filePath;
    private readonly object _lock = new();
    private readonly List<StoredTripReport> _reports = [];
    private readonly Dictionary<string, List<DateTime>> _rateLimits = new(StringComparer.Ordinal);

    private static readonly JsonSerializerOptions JsonOpts = new() {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
        WriteIndented = false
    };

    public TripReportStore(string cacheDir) {
        Directory.CreateDirectory(cacheDir);
        _filePath = Path.Combine(cacheDir, "trip_reports.json");
        LoadFromDisk();
    }

    public static string HashVoter(string rawIdentity) {
        byte[] bytes = SHA256.HashData(Encoding.UTF8.GetBytes("ot-voter-v1:" + rawIdentity));
        return Convert.ToHexString(bytes.AsSpan(0, 8));
    }

    public static bool IsValidCategory(string? cat) =>
        !string.IsNullOrWhiteSpace(cat) && AllowedCategories.Contains(cat.Trim());

    public List<TripReportDto> GetAllForAdmin() {
        lock (_lock) {
            PruneLocked();
            return _reports
                .OrderByDescending(r => r.CreatedAtUtc)
                .Select(ToDto)
                .ToList();
        }
    }

    public int ActiveCount {
        get { lock (_lock) { PruneLocked(); return _reports.Count; } }
    }

    public bool DeleteAdmin(string id) {
        lock (_lock) {
            int removed = _reports.RemoveAll(r => r.Id.Equals(id, StringComparison.OrdinalIgnoreCase));
            if (removed > 0) SaveToDiskLocked();
            return removed > 0;
        }
    }

    public List<TripReportDto> GetForTrip(string country, int tripId, string date) {
        string cc = NormalizeCountry(country);
        string d = NormalizeDate(date);
        lock (_lock) {
            PruneLocked();
            return _reports
                .Where(r => r.Country == cc && r.TripId == tripId && r.Date == d && IsVisible(r))
                .OrderByDescending(r => r.CreatedAtUtc)
                .Select(ToDto)
                .ToList();
        }
    }

    public Dictionary<int, List<TripReportDto>> GetBatch(string country, IEnumerable<int> tripIds, string date) {
        string cc = NormalizeCountry(country);
        string d = NormalizeDate(date);
        HashSet<int> wanted = tripIds.ToHashSet();
        Dictionary<int, List<TripReportDto>> result = new();
        if (wanted.Count == 0) return result;

        lock (_lock) {
            PruneLocked();
            foreach (StoredTripReport r in _reports) {
                if (r.Country != cc || r.Date != d || !wanted.Contains(r.TripId) || !IsVisible(r)) continue;
                if (!result.TryGetValue(r.TripId, out List<TripReportDto>? list)) {
                    list = [];
                    result[r.TripId] = list;
                }
                list.Add(ToDto(r));
            }
            foreach (List<TripReportDto> list in result.Values) {
                list.Sort((a, b) => b.CreatedAtUtc.CompareTo(a.CreatedAtUtc));
            }
        }
        return result;
    }

    public (TripReportDto? Report, string? Error, int StatusCode) Create(
        TripReportCreateRequest req,
        string voterHash,
        bool verifiedOnSite
    ) {
        if (req.TripId <= 0) return (null, "Invalid tripId.", 400);
        if (!IsValidCategory(req.Category)) return (null, "Invalid category.", 400);

        string cc = NormalizeCountry(req.Country);
        string d = NormalizeDate(req.Date);
        string cat = req.Category.Trim().ToLowerInvariant();
        string? sub = SanitizeText(req.SubCategory, 48);
        string? note = SanitizeText(req.Note, 120);

        DateTime now = DateTime.UtcNow;
        int ttlMin = Math.Clamp(req.TtlMinutes ?? 150, 45, 180);

        lock (_lock) {
            PruneLocked();

            // Rate limit: max 5 reports per 15 minutes per anonymous voter hash
            if (!_rateLimits.TryGetValue(voterHash, out List<DateTime>? times)) {
                times = [];
                _rateLimits[voterHash] = times;
            }
            times.RemoveAll(t => (now - t).TotalMinutes > 15);
            if (times.Count >= 5) {
                return (null, "Too many reports in a short time. Please wait a few minutes.", 429);
            }

            // Deduplicate: if an active report with same category + subCategory exists on this trip and no custom note,
            // confirm it instead of creating duplicate clutter!
            if (string.IsNullOrEmpty(note)) {
                StoredTripReport? existing = _reports.FirstOrDefault(r =>
                    r.Country == cc && r.TripId == req.TripId && r.Date == d &&
                    r.Category == cat &&
                    string.Equals(r.SubCategory ?? "", sub ?? "", StringComparison.OrdinalIgnoreCase) &&
                    string.IsNullOrEmpty(r.Note) &&
                    IsVisible(r));
                if (existing != null) {
                    existing.Votes[voterHash] = "confirm";
                    if (verifiedOnSite) existing.OnSite = true;
                    times.Add(now);
                    SaveToDiskLocked();
                    return (ToDto(existing), null, 200);
                }
            }

            StoredTripReport item = new() {
                Id = Guid.NewGuid().ToString("N")[..12],
                Country = cc,
                TripId = req.TripId,
                Date = d,
                Category = cat,
                SubCategory = sub,
                Note = note,
                OnSite = verifiedOnSite,
                CreatedAtUtc = now,
                ExpiresAtUtc = now.AddMinutes(ttlMin),
                Votes = new Dictionary<string, string>(StringComparer.Ordinal) { [voterHash] = "confirm" }
            };
            _reports.Add(item);
            times.Add(now);
            SaveToDiskLocked();
            return (ToDto(item), null, 200);
        }
    }

    public (TripReportDto? Report, bool Hidden, string? Error, int StatusCode) Vote(
        string id,
        string action,
        string voterHash
    ) {
        string normAction = (action ?? "").Trim().ToLowerInvariant();
        if (normAction is not ("confirm" or "resolve")) {
            return (null, false, "Action must be 'confirm' or 'resolve'.", 400);
        }

        lock (_lock) {
            PruneLocked();
            StoredTripReport? r = _reports.FirstOrDefault(x => x.Id == id);
            if (r == null) return (null, true, "Report not found or expired.", 404);

            r.Votes[voterHash] = normAction;
            bool visible = IsVisible(r);
            SaveToDiskLocked();
            return (visible ? ToDto(r) : null, !visible, null, 200);
        }
    }

    public bool Delete(string id) {
        lock (_lock) {
            int removed = _reports.RemoveAll(x => x.Id == id);
            if (removed > 0) SaveToDiskLocked();
            return removed > 0;
        }
    }

    private static bool IsVisible(StoredTripReport r) {
        if (r.ExpiresAtUtc <= DateTime.UtcNow) return false;
        int confirms = r.Votes.Values.Count(v => v == "confirm");
        int resolved = r.Votes.Values.Count(v => v == "resolve");
        if (resolved - confirms >= 2) return false;
        if (resolved >= 2 && confirms <= 1) return false;
        return true;
    }

    private static TripReportDto ToDto(StoredTripReport r) => new(
        Id: r.Id,
        Country: r.Country,
        TripId: r.TripId,
        Date: r.Date,
        Category: r.Category,
        SubCategory: r.SubCategory,
        Note: r.Note,
        OnSite: r.OnSite,
        CreatedAtUtc: r.CreatedAtUtc,
        ExpiresAtUtc: r.ExpiresAtUtc,
        Confirms: Math.Max(1, r.Votes.Values.Count(v => v == "confirm")),
        Resolved: r.Votes.Values.Count(v => v == "resolve")
    );

    private void PruneLocked() {
        DateTime now = DateTime.UtcNow;
        int removed = _reports.RemoveAll(r => r.ExpiresAtUtc <= now || !IsVisible(r));
        if (removed > 0) SaveToDiskLocked();
    }

    private void LoadFromDisk() {
        try {
            if (!File.Exists(_filePath)) return;
            string json = File.ReadAllText(_filePath);
            List<StoredTripReport>? loaded = JsonSerializer.Deserialize<List<StoredTripReport>>(json, JsonOpts);
            if (loaded != null) {
                DateTime now = DateTime.UtcNow;
                _reports.AddRange(loaded.Where(r => r.ExpiresAtUtc > now && IsVisible(r)));
            }
        } catch {
            // Start empty on corrupt cache
        }
    }

    private void SaveToDiskLocked() {
        try {
            string tmp = _filePath + ".tmp";
            File.WriteAllText(tmp, JsonSerializer.Serialize(_reports, JsonOpts));
            File.Move(tmp, _filePath, overwrite: true);
        } catch {
            // Non-fatal persistence error
        }
    }

    private static string NormalizeCountry(string? cc) =>
        string.IsNullOrWhiteSpace(cc) ? "cz" : cc.Trim().ToLowerInvariant();

    private static string NormalizeDate(string? date) =>
        string.IsNullOrWhiteSpace(date) ? DateTime.Now.ToString("yyyy-MM-dd") : date.Trim();

    private static string? SanitizeText(string? raw, int maxLen) {
        if (string.IsNullOrWhiteSpace(raw)) return null;
        string clean = Regex.Replace(raw.Trim(), @"\s+", " ")
            .Replace("<", "").Replace(">", "");
        if (clean.Length > maxLen) clean = clean[..maxLen].TrimEnd();
        return string.IsNullOrEmpty(clean) ? null : clean;
    }
}

