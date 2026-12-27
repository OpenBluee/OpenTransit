using System.Collections.Concurrent;
using System.Globalization;
using System.Net;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using OpenTransit.Core;

namespace OpenTransit.Api;

public sealed record NadSection(string From, string To);

public sealed record DisruptionInfo(
    string  Id,
    string  Title,
    string  Description,
    string  Severity, // "warning" | "severe"
    string  Source,
    string? Url,
    bool    IsNad = false,
    List<NadSection>? NadSections = null
);

/// <summary>
/// Polls official Czech disruption feeds (PID GTFS-RT, ČD / SŽ rail emergencies & closures,
/// IREDO regional alerts, IDZK GTFS-RT, IDS JMK GTFS-RT) in the background and matches active
/// service disruptions to exact trips (by affected rail section) and routes/lines.
/// </summary>
public sealed class DisruptionService : BackgroundService {
    const string PidAlertsUrl    = "https://api.golemio.cz/v2/vehiclepositions/gtfsrt/alerts.pb";
    const string CdRegionUrl     = "https://www.cd.cz/jizdni-rad/omezeni-provozu/Ajax_LoadDataRegion";
    const string IredoUrl        = "https://www.iredo.info/mimoradnosti/";
    const string IdzkAlertsUrl   = "https://datahub.idzk.cz/gtfs-rt/alerts.pb";
    const string IdsJmkRtUrl     = "https://kordis-jmk.cz/gtfs/gtfsReal.dat";

    readonly HttpClient _http;
    readonly TimetableContext _ctx;
    readonly ILogger<DisruptionService> _logger;

    // Pre-built index: normalized rail station name -> set of Czech rail trip IDs serving that station
    Dictionary<string, HashSet<uint>> _railTripsByStation = new(StringComparer.Ordinal);
    bool _railIndexBuilt;

    volatile List<DisruptionEntry> _activeEntries = [ ];
    readonly ConcurrentDictionary<string, List<DisruptionInfo>> _byLine = new(StringComparer.OrdinalIgnoreCase);
    readonly ConcurrentDictionary<uint, List<DisruptionInfo>>   _byTrip = new();

    sealed record DisruptionEntry(DisruptionInfo Info, List<string> Routes);

    public int ActiveCount => _activeEntries.Count;
    public DateTime? LastPollUtc { get; private set; }

    public DisruptionService(TimetableContext ctx, ILogger<DisruptionService> logger) {
        _ctx = ctx;
        _logger = logger;
        _http = new HttpClient { Timeout = TimeSpan.FromSeconds(15) };
        _http.DefaultRequestHeaders.UserAgent.ParseAdd("OpenTransit/2.17 (+https://transit.open-blue.eu)");
    }

    protected override async Task ExecuteAsync(CancellationToken stoppingToken) {
        await Task.Delay(TimeSpan.FromSeconds(3), stoppingToken);
        BuildRailStationIndex();

        while (!stoppingToken.IsCancellationRequested) {
            try {
                await PollAllAsync(stoppingToken);
            } catch (Exception ex) when (ex is not OperationCanceledException) {
                _logger.LogDebug(ex, "Disruption poll failed");
            }
            try {
                await Task.Delay(TimeSpan.FromSeconds(90), stoppingToken);
            } catch (OperationCanceledException) {
                break;
            }
        }
    }

    void BuildRailStationIndex() {
        if (_railIndexBuilt || _ctx.Metadata is null) return;
        MetadataContext meta = _ctx.Metadata;
        ReadOnlySpan<Connection> conns = _ctx.Connections.Span;
        var map = new Dictionary<string, HashSet<uint>>(4096, StringComparer.Ordinal);

        void IndexStop(uint stopId, uint tripId) {
            if (stopId >= meta.Stops.Length) return;
            string norm = NormalizeStation(meta.GetStop(stopId).Name);
            if (string.IsNullOrEmpty(norm)) return;
            if (!map.TryGetValue(norm, out var set)) {
                set = new HashSet<uint>();
                map[norm] = set;
            }
            set.Add(tripId);
        }

        for (int i = 0; i < conns.Length; i++) {
            ref readonly Connection c = ref conns[i];
            if (c.TripId >= meta.Trips.Length) continue;
            int rt = meta.GetTrip(c.TripId).RouteType;
            if (rt != 2 && rt is not (>= 100 and <= 199)) continue;
            IndexStop(c.DepartureStopId, c.TripId);
            IndexStop(c.ArrivalStopId, c.TripId);
        }

        _railTripsByStation = map;
        _railIndexBuilt = true;
        _logger.LogInformation("Disruption rail station index built: {Stations:N0} stations", map.Count);
    }

    async Task PollAllAsync(CancellationToken ct) {
        List<DisruptionEntry> allEntries = [ ];
        Dictionary<string, List<DisruptionInfo>> byLine = new(StringComparer.OrdinalIgnoreCase);
        Dictionary<uint, List<DisruptionInfo>>   byTrip = new();

        void AddLine(string key, DisruptionInfo info) {
            string norm = NormalizeRouteKey(key);
            if (string.IsNullOrEmpty(norm)) return;
            if (!byLine.TryGetValue(norm, out var list)) {
                list = [ ];
                byLine[norm] = list;
            }
            if (!list.Any(x => x.Id == info.Id)) list.Add(info);
        }

        void AddTrip(uint tid, DisruptionInfo info) {
            if (!byTrip.TryGetValue(tid, out var list)) {
                list = [ ];
                byTrip[tid] = list;
            }
            if (!list.Any(x => x.Id == info.Id)) list.Add(info);
        }

        Task tPid    = PollGtfsRtAlertsAsync(PidAlertsUrl,  "PID",     allEntries, AddLine, ct);
        Task tIdzk   = PollGtfsRtAlertsAsync(IdzkAlertsUrl, "IDZK",    allEntries, AddLine, ct);
        Task tIdsJmk = PollGtfsRtAlertsAsync(IdsJmkRtUrl,   "IDS JMK", allEntries, AddLine, ct);
        Task tCd     = PollCdRailAsync(allEntries, AddTrip, ct);
        Task tIredo  = PollIredoAsync(allEntries, AddLine, ct);

        await Task.WhenAll(tPid, tIdzk, tIdsJmk, tCd, tIredo);

        _activeEntries = allEntries;
        _byLine.Clear();
        foreach ((string k, List<DisruptionInfo> v) in byLine) _byLine[k] = v;
        _byTrip.Clear();
        foreach ((uint k, List<DisruptionInfo> v) in byTrip) _byTrip[k] = v;
        LastPollUtc = DateTime.UtcNow;

        _logger.LogInformation(
            "Disruption poll complete: {Total} active alerts ({Lines} lines, {Trips} rail trips matched)",
            allEntries.Count, byLine.Count, byTrip.Count);
    }

    async Task PollGtfsRtAlertsAsync(
        string url,
        string source,
        List<DisruptionEntry> allEntries,
        Action<string, DisruptionInfo> addLine,
        CancellationToken ct
    ) {
        try {
            byte[] bytes = await _http.GetByteArrayAsync(url, ct);
            List<RtAlert> parsed = GtfsRtReader.ParseAlerts(bytes);
            long nowUnix = DateTimeOffset.UtcNow.ToUnixTimeSeconds();

            foreach (RtAlert a in parsed) {
                if (a.ActiveEnd is long end && end > 0 && end < nowUnix) continue;
                if (a.ActiveStart is long start && start > nowUnix + 86400) continue;

                string severity = a.Effect is 1 or 2 or 3 or 4 ? "severe" : "warning";
                DisruptionInfo info = new(
                    $"{source.ToLowerInvariant()}:{a.Id}",
                    string.IsNullOrWhiteSpace(a.Header) ? "Mimořádnost v provozu" : a.Header.Trim(),
                    a.Description.Trim(),
                    severity,
                    source,
                    a.Url
                );

                List<string> routes = a.RouteIds.Select(NormalizeRouteKey).Where(x => !string.IsNullOrEmpty(x)).Distinct().ToList();
                lock (allEntries) allEntries.Add(new DisruptionEntry(info, routes));
                lock (addLine) {
                    foreach (string r in routes) addLine(r, info);
                }
            }
        } catch (Exception ex) when (ex is not OperationCanceledException) {
            _logger.LogDebug(ex, "GTFS-RT alerts poll failed for {Source}", source);
        }
    }

    async Task PollCdRailAsync(
        List<DisruptionEntry> allEntries,
        Action<uint, DisruptionInfo> addTrip,
        CancellationToken ct
    ) {
        try {
            TimeZoneInfo tz = TimeZoneInfo.TryFindSystemTimeZoneById("Europe/Prague", out var prague) ? prague : TimeZoneInfo.Utc;
            string today = TimeZoneInfo.ConvertTimeFromUtc(DateTime.UtcNow, tz).ToString("dd.MM.yyyy", CultureInfo.InvariantCulture);

            using HttpRequestMessage req = new(HttpMethod.Post, CdRegionUrl) {
                Content = new FormUrlEncodedContent(new Dictionary<string, string> {
                    ["kraj"]  = "0",
                    ["trat"]  = "",
                    ["datum"] = today,
                    ["typ"]   = "0"
                })
            };
            req.Headers.Add("X-Requested-With", "XMLHttpRequest");

            using HttpResponseMessage resp = await _http.SendAsync(req, ct);
            if (!resp.IsSuccessStatusCode) return;
            string json = await resp.Content.ReadAsStringAsync(ct);
            if (string.IsNullOrWhiteSpace(json)) return;

            using JsonDocument doc = JsonDocument.Parse(json);
            JsonElement root = doc.RootElement;

            void ProcessArray(string propName, string severity, string fallbackTitle) {
                if (!root.TryGetProperty(propName, out JsonElement arr) || arr.ValueKind != JsonValueKind.Array) return;
                foreach (JsonElement item in arr.EnumerateArray()) {
                    if (item.TryGetProperty("Active", out JsonElement actEl) && actEl.ValueKind == JsonValueKind.False) continue;

                    string id = item.TryGetProperty("Id", out JsonElement idEl) ? idEl.ToString() : Guid.NewGuid().ToString("N");
                    string pricina = item.TryGetProperty("Pricina", out JsonElement pEl) && pEl.ValueKind == JsonValueKind.String ? (pEl.GetString() ?? "").Trim() : "";
                    string od = item.TryGetProperty("Od", out JsonElement odEl) && odEl.ValueKind == JsonValueKind.String ? (odEl.GetString() ?? "").Trim() : "";
                    string doStr = item.TryGetProperty("Do", out JsonElement doEl) && doEl.ValueKind == JsonValueKind.String ? (doEl.GetString() ?? "").Trim() : "";
                    string href = item.TryGetProperty("Href", out JsonElement hEl) && hEl.ValueKind == JsonValueKind.String ? (hEl.GetString() ?? "").Trim() : "";
                    string fullUrl = href.StartsWith("http", StringComparison.OrdinalIgnoreCase) ? href
                                   : href.StartsWith('/') ? "https://www.cd.cz" + href
                                   : "https://www.cd.cz/jizdni-rad/omezeni-provozu/";

                    List<string> useky = [ ];
                    if (item.TryGetProperty("Useky", out JsonElement uEl) && uEl.ValueKind == JsonValueKind.Array) {
                        foreach (JsonElement u in uEl.EnumerateArray()) {
                            string s = (u.GetString() ?? "").Trim();
                            if (!string.IsNullOrEmpty(s)) useky.Add(s);
                        }
                    }

                    string title = useky.Count > 0 ? useky[0] : fallbackTitle;
                    if (!string.IsNullOrEmpty(pricina) && !title.Contains(pricina, StringComparison.OrdinalIgnoreCase)) {
                        title = $"{title} — {pricina}";
                    }
                    StringBuilder desc = new();
                    if (useky.Count > 1) desc.AppendLine(string.Join("; ", useky));
                    if (!string.IsNullOrEmpty(pricina)) desc.Append(pricina);
                    if (!string.IsNullOrEmpty(od) || !string.IsNullOrEmpty(doStr)) {
                        if (desc.Length > 0) desc.Append(" • ");
                        desc.Append($"{od} – {doStr}".Trim(' ', '–'));
                    }

                    bool isNad = false;
                    if (item.TryGetProperty("Icons", out JsonElement icEl) && icEl.ValueKind == JsonValueKind.Array) {
                        foreach (JsonElement ic in icEl.EnumerateArray()) {
                            string ik = ic.TryGetProperty("Ikona", out var ikp) && ikp.ValueKind == JsonValueKind.String ? (ikp.GetString() ?? "") : "";
                            string tp = ic.TryGetProperty("Type", out var tpp) && tpp.ValueKind == JsonValueKind.String ? (tpp.GetString() ?? "") : "";
                            if (ik.Contains("bus", StringComparison.OrdinalIgnoreCase) || tp.Contains("autobus", StringComparison.OrdinalIgnoreCase)) {
                                isNad = true;
                            }
                        }
                    }
                    if (!isNad && (pricina.Contains("autobus", StringComparison.OrdinalIgnoreCase) || Regex.IsMatch(pricina, @"\bNAD\b"))) {
                        isNad = true;
                    }
                    List<NadSection>? nadSections = null;
                    if (isNad && useky.Count > 0) {
                        nadSections = [ ];
                        foreach (string u in useky) {
                            var pair = ExtractSectionEndpoints(u);
                            if (pair is not null) nadSections.Add(pair);
                        }
                        if (nadSections.Count == 0) nadSections = null;
                    }

                    DisruptionInfo info = new(
                        $"cd:{id}",
                        title,
                        desc.ToString(),
                        severity,
                        "ČD / SŽ",
                        fullUrl,
                        isNad,
                        nadSections
                    );

                    lock (allEntries) allEntries.Add(new DisruptionEntry(info, useky));

                    // Match affected rail trips by endpoint stations in each "Useky" string
                    foreach (string usek in useky) {
                        HashSet<uint> affected = MatchRailTripsForSection(usek);
                        if (affected.Count == 0) continue;
                        lock (addTrip) {
                            foreach (uint tid in affected) addTrip(tid, info);
                        }
                    }
                }
            }

            ProcessArray("Mimoradnosti", "severe",  "Mimořádnost na železnici");
            ProcessArray("Vyluky",       "warning", "Výluka na železnici");
        } catch (Exception ex) when (ex is not OperationCanceledException) {
            _logger.LogDebug(ex, "ČD rail disruption poll failed");
        }
    }

    HashSet<uint> MatchRailTripsForSection(string usek) {
        HashSet<uint> result = new();
        if (_railTripsByStation.Count == 0 || string.IsNullOrWhiteSpace(usek)) return result;

        // Example: "Trať 021: úsek Hradec Králové hl.n. – Hradec Králové-Slezské předměstí"
        string clean = usek;
        int colon = clean.IndexOf(':');
        if (colon >= 0) clean = clean[(colon + 1)..].Trim();
        clean = Regex.Replace(clean, @"^úsek\s+", "", RegexOptions.IgnoreCase).Trim();

        // Split on en-dash or spaced hyphen
        string[] parts = Regex.Split(clean, @"\s+[–—-]\s+");
        if (parts.Length >= 2) {
            HashSet<uint>? setA = FindRailTripsByStationQuery(parts[0]);
            HashSet<uint>? setB = FindRailTripsByStationQuery(parts[1]);
            if (setA is not null && setB is not null) {
                foreach (uint tid in setA) {
                    if (setB.Contains(tid)) result.Add(tid);
                }
            } else if (setA is not null) {
                foreach (uint tid in setA) result.Add(tid);
            } else if (setB is not null) {
                foreach (uint tid in setB) result.Add(tid);
            }
        } else if (parts.Length == 1) {
            HashSet<uint>? setA = FindRailTripsByStationQuery(parts[0]);
            if (setA is not null) {
                foreach (uint tid in setA) result.Add(tid);
            }
        }
        return result;
    }

    HashSet<uint>? FindRailTripsByStationQuery(string rawName) {
        string norm = NormalizeStation(rawName);
        if (string.IsNullOrEmpty(norm)) return null;
        if (_railTripsByStation.TryGetValue(norm, out var exact)) return exact;

        // Fallback: prefix/contains match for slight naming variations (e.g. "hradec kralove hl n" vs "hradec kralove hlavni nadrazi")
        HashSet<uint>? merged = null;
        foreach (var (k, v) in _railTripsByStation) {
            if (k.StartsWith(norm, StringComparison.Ordinal) || norm.StartsWith(k, StringComparison.Ordinal)) {
                merged ??= new HashSet<uint>();
                merged.UnionWith(v);
            }
        }
        return merged;
    }

    async Task PollIredoAsync(
        List<DisruptionEntry> allEntries,
        Action<string, DisruptionInfo> addLine,
        CancellationToken ct
    ) {
        try {
            string html = await _http.GetStringAsync(IredoUrl, ct);
            Match tableMatch = Regex.Match(html, @"<table[^>]*class=['""]tabulkamimo['""][^>]*>(.*?)</table>", RegexOptions.Singleline | RegexOptions.IgnoreCase);
            if (!tableMatch.Success) return;

            MatchCollection cells = Regex.Matches(tableMatch.Groups[1].Value, @"<td[^>]*>(.*?)</td>", RegexOptions.Singleline | RegexOptions.IgnoreCase);
            int idx = 0;
            foreach (Match cell in cells) {
                idx++;
                string cellHtml = cell.Groups[1].Value;
                string? href = null;
                Match linkM = Regex.Match(cellHtml, @"href=['""]([^'""]+)['""]", RegexOptions.IgnoreCase);
                if (linkM.Success) href = WebUtility.HtmlDecode(linkM.Groups[1].Value);

                string title = "Mimořádnost IREDO";
                Match strongM = Regex.Match(cellHtml, @"<strong[^>]*>(.*?)</strong>", RegexOptions.Singleline | RegexOptions.IgnoreCase);
                if (strongM.Success) {
                    title = StripHtml(strongM.Groups[1].Value).Trim();
                }
                string fullText = StripHtml(Regex.Replace(cellHtml, @"<br\s*/?>", "\n", RegexOptions.IgnoreCase)).Trim();
                string desc = fullText.StartsWith(title, StringComparison.OrdinalIgnoreCase)
                    ? fullText[title.Length..].Trim()
                    : fullText;
                if (string.IsNullOrWhiteSpace(title) && string.IsNullOrWhiteSpace(desc)) continue;

                bool isSevere = title.Contains("zastaven", StringComparison.OrdinalIgnoreCase)
                             || desc.Contains("srážk", StringComparison.OrdinalIgnoreCase)
                             || desc.Contains("zastaven", StringComparison.OrdinalIgnoreCase);

                bool isNad = fullText.Contains("náhradní autobus", StringComparison.OrdinalIgnoreCase)
                          || fullText.Contains("nahrazeny autobus", StringComparison.OrdinalIgnoreCase)
                          || Regex.IsMatch(fullText, @"\bNAD\b");
                List<NadSection>? nadSections = null;
                if (isNad) {
                    Match secM = Regex.Match(fullText, @"v\s+úseku\s+([^\.\n]+?)(?:\s+je\b|\s+jsou\b|\s+budou\b|\s+dojde\b|\.|,|$)", RegexOptions.IgnoreCase);
                    if (secM.Success) {
                        NadSection? pair = ExtractSectionEndpoints(secM.Groups[1].Value);
                        if (pair is not null) nadSections = [ pair ];
                    }
                }

                DisruptionInfo info = new(
                    $"iredo:{idx}:{title.GetHashCode():X}",
                    title,
                    desc,
                    isSevere ? "severe" : "warning",
                    "IREDO",
                    href ?? IredoUrl,
                    isNad,
                    nadSections
                );

                // Extract mentioned line numbers (e.g. "linky V2", "linka 401", "V21", "R14")
                List<string> lines = [ ];
                foreach (Match lm in Regex.Matches(fullText, @"(?:link[yaouě]|spoj[eů]?)\s+([A-Z]?\d{1,3}[A-Z]?)\b", RegexOptions.IgnoreCase)) {
                    string l = lm.Groups[1].Value.Trim().ToUpperInvariant();
                    if (!lines.Contains(l)) lines.Add(l);
                }

                lock (allEntries) allEntries.Add(new DisruptionEntry(info, lines));
                lock (addLine) {
                    foreach (string l in lines) addLine(l, info);
                }
            }
        } catch (Exception ex) when (ex is not OperationCanceledException) {
            _logger.LogDebug(ex, "IREDO disruption poll failed");
        }
    }

    public List<DisruptionInfo> GetForTrip(string? routeShortName, string? shortName, string? agencyName, uint? tripId = null) {
        if (_byLine.IsEmpty && _byTrip.IsEmpty) return [ ];
        List<DisruptionInfo> res = [ ];
        HashSet<string> seen = new();

        if (tripId.HasValue && _byTrip.TryGetValue(tripId.Value, out List<DisruptionInfo>? tripList)) {
            foreach (DisruptionInfo d in tripList) {
                if (seen.Add(d.Id)) res.Add(d);
            }
        }

        void TryKey(string? raw) {
            string key = NormalizeRouteKey(raw);
            if (string.IsNullOrEmpty(key)) return;
            if (_byLine.TryGetValue(key, out List<DisruptionInfo>? list)) {
                foreach (DisruptionInfo d in list) {
                    if (seen.Add(d.Id)) res.Add(d);
                }
            }
        }

        TryKey(routeShortName);
        if (!string.Equals(shortName, routeShortName, StringComparison.OrdinalIgnoreCase)) {
            TryKey(shortName);
        }
        return res;
    }

    public List<object> GetAllActive() => _activeEntries.Select(e => (object)new {
        id = e.Info.Id,
        title = e.Info.Title,
        description = e.Info.Description,
        severity = e.Info.Severity,
        routes = e.Routes,
        url = e.Info.Url,
        source = e.Info.Source
    }).ToList();

    static NadSection? ExtractSectionEndpoints(string usek) {
        if (string.IsNullOrWhiteSpace(usek)) return null;
        string clean = usek;
        int colon = clean.IndexOf(':');
        if (colon >= 0) clean = clean[(colon + 1)..].Trim();
        clean = Regex.Replace(clean, @"^úsek\s+", "", RegexOptions.IgnoreCase).Trim();
        // Split on en-dash/em-dash first; if none, split on first " - " (preserving e.g. "Hradec Králové - Slezské předměstí")
        string[] parts = Regex.Split(clean, @"\s+[–—]\s+");
        if (parts.Length < 2) {
            int dashIdx = clean.IndexOf(" - ", StringComparison.Ordinal);
            if (dashIdx > 0) {
                parts = [ clean[..dashIdx].Trim(), clean[(dashIdx + 3)..].Trim() ];
            }
        }
        if (parts.Length >= 2 && !string.IsNullOrWhiteSpace(parts[0]) && !string.IsNullOrWhiteSpace(parts[1])) {
            return new NadSection(parts[0].Trim(), parts[1].Trim());
        }
        return null;
    }

    static string StripHtml(string s) {
        string noTags = Regex.Replace(s, "<[^>]+>", " ");
        string decoded = WebUtility.HtmlDecode(noTags);
        return Regex.Replace(decoded, @"[ \t]+", " ").Replace(" \n", "\n").Replace("\n ", "\n").Trim();
    }

    static string NormalizeStation(string? raw) {
        if (string.IsNullOrWhiteSpace(raw)) return "";
        string s = raw.Trim().ToLowerInvariant()
            .Replace("hlavní nádraží", "hl.n.")
            .Replace("hlavni nadrazi", "hl.n.")
            .Replace("hl. n.", "hl.n.")
            .Replace("nádraží", "")
            .Replace("nadrazi", "");
        // Strip diacritics
        string formD = s.Normalize(NormalizationForm.FormD);
        StringBuilder sb = new(formD.Length);
        foreach (char c in formD) {
            if (CharUnicodeInfo.GetUnicodeCategory(c) != UnicodeCategory.NonSpacingMark) {
                sb.Append(char.IsLetterOrDigit(c) ? c : ' ');
            }
        }
        return Regex.Replace(sb.ToString(), @"\s+", " ").Trim();
    }

    static string NormalizeRouteKey(string? raw) {
        if (string.IsNullOrWhiteSpace(raw)) return "";
        string s = raw.Trim();
        // PID GTFS-RT route_ids look like "L429", "L991" (Metro A=L991, B=L992, C=L993), "L22", "S9"
        if (s.Equals("L991", StringComparison.OrdinalIgnoreCase)) return "A";
        if (s.Equals("L992", StringComparison.OrdinalIgnoreCase)) return "B";
        if (s.Equals("L993", StringComparison.OrdinalIgnoreCase)) return "C";
        if (s.Length >= 2 && (s[0] == 'L' || s[0] == 'l') && char.IsDigit(s[1])) {
            return s[1..];
        }
        return s;
    }
}
