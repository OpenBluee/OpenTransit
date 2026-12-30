using System.Globalization;
using System.Text.Json;

namespace OpenTransit.Api;

public sealed class DailyMetricsBucket {
    public string Date { get; set; } = ""; // yyyy-MM-dd (UTC)
    public HashSet<string> DayHashes { get; set; } = new(StringComparer.Ordinal);
    public Dictionary<string, int> Versions { get; set; } = new(StringComparer.Ordinal);
    public Dictionary<string, int> Countries { get; set; } = new(StringComparer.OrdinalIgnoreCase);
    public Dictionary<string, int> Platforms { get; set; } = new(StringComparer.OrdinalIgnoreCase);
    public long TotalRequests { get; set; }
    public long Error4xx { get; set; }
    public long Error5xx { get; set; }
    public double TotalLatencyMs { get; set; }
    public Dictionary<string, long> Categories { get; set; } = new(StringComparer.Ordinal);
}

public sealed class HourlyTrafficBucket {
    public string HourKey { get; set; } = ""; // yyyy-MM-ddTHH
    public long Requests { get; set; }
    public long Errors { get; set; }
    public double TotalLatencyMs { get; set; }
}

public sealed class AdminMetricsState {
    public Dictionary<string, DailyMetricsBucket> Days { get; set; } = new(StringComparer.Ordinal);
    public Dictionary<string, HashSet<string>> Weeks { get; set; } = new(StringComparer.Ordinal);   // yyyy-Www -> weekHashes
    public Dictionary<string, HashSet<string>> Months { get; set; } = new(StringComparer.Ordinal);  // yyyy-MM -> monthHashes
    public Dictionary<string, HourlyTrafficBucket> Hours { get; set; } = new(StringComparer.Ordinal);
}

/// <summary>
/// Privacy-preserving aggregated metrics store for OpenTransit Admin.
/// Never stores IP addresses, user accounts, or persistent device IDs.
/// </summary>
public sealed class AdminMetricsStore {
    private readonly string _filePath;
    private readonly object _lock = new();
    private AdminMetricsState _state = new();
    private DateTime _lastSavedUtc = DateTime.MinValue;
    private readonly DateTime _startedAtUtc = DateTime.UtcNow;

    private static readonly JsonSerializerOptions JsonOpts = new() { WriteIndented = false };

    public DateTime StartedAtUtc => _startedAtUtc;

    public AdminMetricsStore(string cacheDir) {
        Directory.CreateDirectory(cacheDir);
        _filePath = Path.Combine(cacheDir, "admin_metrics.json");
        Load();
    }

    public void RecordRequest(string path, int statusCode, double elapsedMs) {
        if (path.StartsWith("/api/admin", StringComparison.OrdinalIgnoreCase)
            || path.StartsWith("/admin", StringComparison.OrdinalIgnoreCase)
            || path.StartsWith("/api/telemetry", StringComparison.OrdinalIgnoreCase)) {
            return;
        }
        if (!path.StartsWith("/api/", StringComparison.OrdinalIgnoreCase)) return;

        string cat = ClassifyEndpoint(path);
        DateTime now = DateTime.UtcNow;
        string dayKey = now.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        string hourKey = now.ToString("yyyy-MM-dd'T'HH", CultureInfo.InvariantCulture);

        lock (_lock) {
            if (!_state.Days.TryGetValue(dayKey, out var day)) {
                day = new DailyMetricsBucket { Date = dayKey };
                _state.Days[dayKey] = day;
            }
            day.TotalRequests++;
            day.TotalLatencyMs += elapsedMs;
            if (statusCode is >= 400 and < 500) day.Error4xx++;
            else if (statusCode >= 500) day.Error5xx++;
            day.Categories[cat] = day.Categories.GetValueOrDefault(cat) + 1;

            if (!_state.Hours.TryGetValue(hourKey, out var hour)) {
                hour = new HourlyTrafficBucket { HourKey = hourKey };
                _state.Hours[hourKey] = hour;
            }
            hour.Requests++;
            hour.TotalLatencyMs += elapsedMs;
            if (statusCode >= 400) hour.Errors++;

            MaybePruneAndSaveLocked(now);
        }
    }

    public void RecordAnonymousPing(string dayHash, string? weekHash, string? monthHash, string platform, string appVersion, string country) {
        if (string.IsNullOrWhiteSpace(dayHash) || dayHash.Length > 64) return;
        string cleanDay = dayHash.Trim();
        string cleanPlatform = string.IsNullOrWhiteSpace(platform) ? "android" : platform.Trim().ToLowerInvariant();
        if (cleanPlatform.Length > 20) cleanPlatform = cleanPlatform[..20];
        string cleanVer = string.IsNullOrWhiteSpace(appVersion) ? "unknown" : appVersion.Trim();
        if (cleanVer.Length > 24) cleanVer = cleanVer[..24];
        string cleanCountry = string.IsNullOrWhiteSpace(country) ? "cz" : country.Trim().ToLowerInvariant();
        if (cleanCountry.Length > 8) cleanCountry = cleanCountry[..8];

        DateTime now = DateTime.UtcNow;
        string dayKey = now.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        string weekKey = $"{ISOWeek.GetYear(now)}-W{ISOWeek.GetWeekOfYear(now):D2}";
        string monthKey = now.ToString("yyyy-MM", CultureInfo.InvariantCulture);

        lock (_lock) {
            if (!_state.Days.TryGetValue(dayKey, out var day)) {
                day = new DailyMetricsBucket { Date = dayKey };
                _state.Days[dayKey] = day;
            }
            if (day.DayHashes.Add(cleanDay)) {
                day.Versions[cleanVer] = day.Versions.GetValueOrDefault(cleanVer) + 1;
                day.Countries[cleanCountry] = day.Countries.GetValueOrDefault(cleanCountry) + 1;
                day.Platforms[cleanPlatform] = day.Platforms.GetValueOrDefault(cleanPlatform) + 1;
            }

            if (!string.IsNullOrWhiteSpace(weekHash) && weekHash.Length <= 64) {
                if (!_state.Weeks.TryGetValue(weekKey, out var wSet)) {
                    wSet = new HashSet<string>(StringComparer.Ordinal);
                    _state.Weeks[weekKey] = wSet;
                }
                wSet.Add(weekHash.Trim());
            }

            if (!string.IsNullOrWhiteSpace(monthHash) && monthHash.Length <= 64) {
                if (!_state.Months.TryGetValue(monthKey, out var mSet)) {
                    mSet = new HashSet<string>(StringComparer.Ordinal);
                    _state.Months[monthKey] = mSet;
                }
                mSet.Add(monthHash.Trim());
            }

            PruneLocked(now);
            SaveUnsafe();
        }
    }

    public object BuildSummary() {
        DateTime now = DateTime.UtcNow;
        string todayKey = now.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        string weekKey = $"{ISOWeek.GetYear(now)}-W{ISOWeek.GetWeekOfYear(now):D2}";
        string monthKey = now.ToString("yyyy-MM", CultureInfo.InvariantCulture);

        lock (_lock) {
            PruneLocked(now);
            _state.Days.TryGetValue(todayKey, out var today);
            int dau = today?.DayHashes.Count ?? 0;
            int wau = _state.Weeks.TryGetValue(weekKey, out var ws) ? ws.Count : dau;
            int mau = _state.Months.TryGetValue(monthKey, out var ms) ? ms.Count : wau;

            // 14-day history
            List<object> dailySeries = [];
            Dictionary<string, int> versions7d = new(StringComparer.Ordinal);
            Dictionary<string, int> countries7d = new(StringComparer.OrdinalIgnoreCase);
            Dictionary<string, long> categories24h = new(StringComparer.Ordinal);
            long req7d = 0;

            for (int d = 13; d >= 0; d--) {
                string k = now.AddDays(-d).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
                _state.Days.TryGetValue(k, out var b);
                dailySeries.Add(new {
                    date = k,
                    dau = b?.DayHashes.Count ?? 0,
                    requests = b?.TotalRequests ?? 0,
                    errors = (b?.Error4xx ?? 0) + (b?.Error5xx ?? 0)
                });
                if (b is not null && d < 7) {
                    req7d += b.TotalRequests;
                    foreach (var kv in b.Versions) versions7d[kv.Key] = versions7d.GetValueOrDefault(kv.Key) + kv.Value;
                    foreach (var kv in b.Countries) countries7d[kv.Key] = countries7d.GetValueOrDefault(kv.Key) + kv.Value;
                }
            }

            if (today is not null) {
                foreach (var kv in today.Categories) categories24h[kv.Key] = kv.Value;
            }

            // 24-hour hourly series
            List<object> hourlySeries = [];
            long req24h = 0, err24h = 0, req1h = 0;
            double latSum24h = 0;
            for (int h = 23; h >= 0; h--) {
                DateTime ht = now.AddHours(-h);
                string hk = ht.ToString("yyyy-MM-dd'T'HH", CultureInfo.InvariantCulture);
                _state.Hours.TryGetValue(hk, out var hb);
                long r = hb?.Requests ?? 0;
                long e = hb?.Errors ?? 0;
                double l = hb?.TotalLatencyMs ?? 0;
                req24h += r;
                err24h += e;
                latSum24h += l;
                if (h == 0) req1h = r;
                hourlySeries.Add(new {
                    hour = ht.ToString("HH:00", CultureInfo.InvariantCulture),
                    requests = r,
                    errors = e,
                    avgMs = r > 0 ? Math.Round(l / r, 1) : 0.0
                });
            }

            return new {
                users = new {
                    dau,
                    wau,
                    mau,
                    versions = versions7d.OrderByDescending(x => x.Value).Select(x => new { version = x.Key, count = x.Value }).ToList(),
                    countries = countries7d.OrderByDescending(x => x.Value).Select(x => new { country = x.Key, count = x.Value }).ToList(),
                    dailySeries
                },
                traffic = new {
                    requests1h = req1h,
                    requests24h = req24h,
                    requests7d = req7d,
                    errors24h = err24h,
                    errorRatePct = req24h > 0 ? Math.Round(err24h * 100.0 / req24h, 2) : 0.0,
                    avgLatencyMs = req24h > 0 ? Math.Round(latSum24h / req24h, 1) : 0.0,
                    categoriesToday = categories24h.OrderByDescending(x => x.Value).Select(x => new { category = x.Key, count = x.Value }).ToList(),
                    hourlySeries
                }
            };
        }
    }

    private static string ClassifyEndpoint(string path) {
        if (path.StartsWith("/api/connections", StringComparison.OrdinalIgnoreCase)) return "connections";
        if (path.StartsWith("/api/departures", StringComparison.OrdinalIgnoreCase)) return "departures";
        if (path.StartsWith("/api/trips", StringComparison.OrdinalIgnoreCase)) return "trips";
        if (path.StartsWith("/api/train-composition", StringComparison.OrdinalIgnoreCase)
            || path.StartsWith("/api/composition", StringComparison.OrdinalIgnoreCase)) return "composition";
        if (path.StartsWith("/api/nav", StringComparison.OrdinalIgnoreCase)
            || path.StartsWith("/api/walk-route", StringComparison.OrdinalIgnoreCase)) return "navigation";
        if (path.StartsWith("/api/public-toilets", StringComparison.OrdinalIgnoreCase)) return "toilets";
        if (path.StartsWith("/api/stops", StringComparison.OrdinalIgnoreCase)) return "stops";
        if (path.StartsWith("/api/live", StringComparison.OrdinalIgnoreCase)) return "live";
        return "other";
    }

    private void MaybePruneAndSaveLocked(DateTime now) {
        if ((now - _lastSavedUtc).TotalSeconds < 60) return;
        PruneLocked(now);
        SaveUnsafe();
        _lastSavedUtc = now;
    }

    private void PruneLocked(DateTime now) {
        string minDay = now.AddDays(-35).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        foreach (var k in _state.Days.Keys.Where(k => string.CompareOrdinal(k, minDay) < 0).ToList()) {
            _state.Days.Remove(k);
        }
        string minHour = now.AddHours(-48).ToString("yyyy-MM-dd'T'HH", CultureInfo.InvariantCulture);
        foreach (var k in _state.Hours.Keys.Where(k => string.CompareOrdinal(k, minHour) < 0).ToList()) {
            _state.Hours.Remove(k);
        }
        string curMonth = now.ToString("yyyy-MM", CultureInfo.InvariantCulture);
        string prevMonth = now.AddMonths(-1).ToString("yyyy-MM", CultureInfo.InvariantCulture);
        foreach (var k in _state.Months.Keys.Where(k => k != curMonth && k != prevMonth).ToList()) {
            _state.Months.Remove(k);
        }
        if (_state.Weeks.Count > 6) {
            foreach (var k in _state.Weeks.Keys.OrderBy(x => x).Take(_state.Weeks.Count - 6).ToList()) {
                _state.Weeks.Remove(k);
            }
        }
    }

    private void Load() {
        try {
            if (!File.Exists(_filePath)) return;
            var loaded = JsonSerializer.Deserialize<AdminMetricsState>(File.ReadAllText(_filePath));
            if (loaded is not null) _state = loaded;
        } catch { /* ignore */ }
    }

    private void SaveUnsafe() {
        try {
            string tmp = _filePath + ".tmp";
            File.WriteAllText(tmp, JsonSerializer.Serialize(_state, JsonOpts));
            File.Move(tmp, _filePath, overwrite: true);
        } catch { /* non-fatal */ }
    }
}

