using System.Collections.Concurrent;
using System.Globalization;
using System.Net;
using System.Text.RegularExpressions;

namespace OpenTransit.Core;

public sealed record IdolTariffResult(
    string  FromZoneCode,
    string  FromZoneName,
    string  ToZoneCode,
    string  ToZoneName,
    int     TariffUnits,
    string  TariffName,
    string  Validity,
    decimal CashPriceCzk,
    decimal CardPriceCzk);

public sealed record IdolZonePolygon(
    string                        Zone,
    IReadOnlyList<IredoZonePoint> Polygon,
    bool                          IsActive = false);

public sealed partial class IdolTariffClient {
    const string BaseUrl = "https://dopravnimapy.kraj-lbc.cz/projects/idol";

    static readonly CultureInfo CzechCulture = CultureInfo.GetCultureInfo("cs-CZ");
    static readonly ConcurrentDictionary<string, (int InternalId, string Name)> _zoneMap = new();
    static readonly ConcurrentDictionary<(string, string), IdolTariffResult?>   _tariffCache = new();
    static readonly SemaphoreSlim                                               _initLock = new(1, 1);
    static readonly object                                                      _polyLock = new();

    static IReadOnlyList<IdolZonePolygon>? _cachedPolygons;
    static volatile string?                _phpSessionCookie;

    readonly HttpClient _http;

    public IdolTariffClient(HttpClient? httpClient = null) {
        _http = httpClient ?? new HttpClient();
    }

    public static string? ExtractIdolZoneCode(StopMetadata stop) {
        if (!string.IsNullOrWhiteSpace(stop.ZoneId)) {
            foreach (string raw in stop.ZoneId.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)) {
                if (raw.StartsWith('L') &&
                    raw.Length > 1 &&
                    raw.AsSpan(1).IndexOfAnyExceptInRange('0', '9') < 0) {
                    return raw[1..];
                }
            }
        }

        if (!string.IsNullOrEmpty(stop.GtfsId)) {
            Match m = GtfsZoneRegex().Match(stop.GtfsId);
            if (m.Success) return m.Groups[1].Value;
        }

        return null;
    }

    async Task EnsureInitializedAsync(CancellationToken ct) {
        if (!_zoneMap.IsEmpty && _phpSessionCookie is not null) return;

        await _initLock.WaitAsync(ct);
        try {
            if (!_zoneMap.IsEmpty && _phpSessionCookie is not null) return;

            using HttpResponseMessage resp = await _http.GetAsync($"{BaseUrl}/pocitadlo.php", ct);
            resp.EnsureSuccessStatusCode();

            if (resp.Headers.TryGetValues("Set-Cookie", out IEnumerable<string>? cookies)) {
                foreach (string c in cookies) {
                    if (c.StartsWith("PHPSESSID=", StringComparison.OrdinalIgnoreCase)) {
                        _phpSessionCookie = c.Split(';')[0];
                        break;
                    }
                }
            }

            string html = await resp.Content.ReadAsStringAsync(ct);
            Match  sel  = ZoneSelectRegex().Match(html);
            if (sel.Success) {
                foreach (Match opt in OptionRegex().Matches(sel.Groups[1].Value)) {
                    if (!int.TryParse(opt.Groups[1].Value, out int internalId)) continue;
                    string label = WebUtility.HtmlDecode(opt.Groups[2].Value).Replace('\u00A0', ' ').Trim();
                    Match  codeM = ZoneCodeInLabelRegex().Match(label);
                    if (codeM.Success) {
                        _zoneMap[codeM.Groups[1].Value] = (internalId, label);
                    }
                }
            }
        }
        finally {
            _initLock.Release();
        }
    }

    public IdolTariffResult? TryGetCachedTariff(string fromZoneCode, string toZoneCode) =>
        _tariffCache.TryGetValue((fromZoneCode, toZoneCode), out IdolTariffResult? cached) ? cached : null;

    public async Task<IdolTariffResult?> GetTariffByZoneCodesAsync(
        string            fromZoneCode,
        string            toZoneCode,
        CancellationToken ct = default
    ) {
        var key = (fromZoneCode, toZoneCode);
        if (_tariffCache.TryGetValue(key, out IdolTariffResult? cached)) {
            return cached;
        }

        await EnsureInitializedAsync(ct);
        if (!_zoneMap.TryGetValue(fromZoneCode, out var fromInfo) ||
            !_zoneMap.TryGetValue(toZoneCode, out var toInfo)) {
            _tariffCache[key] = null;
            return null;
        }

        using HttpRequestMessage req = new(HttpMethod.Get, $"{BaseUrl}/price_table.php?n={fromInfo.InternalId}&v={toInfo.InternalId}");
        if (!string.IsNullOrEmpty(_phpSessionCookie)) {
            req.Headers.TryAddWithoutValidation("Cookie", _phpSessionCookie);
        }

        using HttpResponseMessage resp = await _http.SendAsync(req, ct);
        resp.EnsureSuccessStatusCode();

        string html = await resp.Content.ReadAsStringAsync(ct);
        IdolTariffResult? result = ParsePriceTableHtml(html, fromZoneCode, fromInfo.Name, toZoneCode, toInfo.Name);
        _tariffCache[key] = result;
        return result;
    }

    static IdolTariffResult? ParsePriceTableHtml(
        string html,
        string fromCode,
        string fromName,
        string toCode,
        string toName
    ) {
        int units = 0;
        Match um = UnitsRegex().Match(html);
        if (um.Success) int.TryParse(um.Groups[1].Value, out units);

        foreach (Match row in RowRegex().Matches(html)) {
            MatchCollection cells = CellRegex().Matches(row.Groups[1].Value);
            if (cells.Count < 6) continue;

            string cat  = Clean(cells[0].Groups[1].Value);
            string kind = Clean(cells[1].Groups[1].Value);
            if (!cat.Contains("dospěl", StringComparison.OrdinalIgnoreCase) ||
                !kind.Contains("Jednotliv", StringComparison.OrdinalIgnoreCase)) {
                continue;
            }

            string validity = Clean(cells[2].Groups[1].Value);
            if (TryParsePrice(cells[3].Groups[1].Value, out decimal cash) &&
                TryParsePrice(cells[4].Groups[1].Value, out decimal card)) {
                return new(fromCode, fromName, toCode, toName, units, "Plné (18+)", validity, cash, card);
            }
        }

        return null;
    }

    static string Clean(string raw) =>
        WebUtility.HtmlDecode(TagRegex().Replace(raw, "")).Replace('\u00A0', ' ').Trim();

    static bool TryParsePrice(string raw, out decimal price) {
        string cleaned = Clean(raw).Replace(",-", "").Replace("Kč", "", StringComparison.OrdinalIgnoreCase).Trim();
        return decimal.TryParse(cleaned, NumberStyles.Number, CzechCulture, out price);
    }

    public static IReadOnlyList<IdolZonePolygon> GetZonePolygons(
        MetadataContext       meta,
        IReadOnlySet<string>? activeZones = null
    ) {
        if (_cachedPolygons is null) {
            lock (_polyLock) {
                _cachedPolygons ??= BuildZonePolygons(meta);
            }
        }

        if (activeZones is null || activeZones.Count == 0) {
            return _cachedPolygons;
        }

        return _cachedPolygons
            .Select(z => z with { IsActive = activeZones.Contains(z.Zone) })
            .ToList();
    }

    static List<IdolZonePolygon> BuildZonePolygons(MetadataContext meta) {
        Dictionary<string, List<IredoZonePoint>> byZone = new();

        foreach (StopMetadata s in meta.Stops) {
            if (s.Latitude is < 50.45f or > 51.05f || s.Longitude is < 14.30f or > 15.75f) continue;

            string? z = ExtractIdolZoneCode(s);
            if (z is null) continue;

            if (!byZone.TryGetValue(z, out List<IredoZonePoint>? list)) {
                list = [ ];
                byZone[z] = list;
            }
            list.Add(new(s.Latitude, s.Longitude));
        }

        List<IdolZonePolygon> result = [ ];
        foreach ((string z, List<IredoZonePoint> pts) in byZone) {
            if (pts.Count < 3) continue;
            List<IredoZonePoint> hull = ComputeConvexHull(pts);
            if (hull.Count >= 3) {
                result.Add(new(z, hull));
            }
        }

        return result;
    }

    static List<IredoZonePoint> ComputeConvexHull(List<IredoZonePoint> points) {
        List<IredoZonePoint> sorted = points.Distinct().OrderBy(p => p.Lon).ThenBy(p => p.Lat).ToList();
        if (sorted.Count < 3) return sorted;

        static double Cross(IredoZonePoint o, IredoZonePoint a, IredoZonePoint b) =>
            (a.Lon - o.Lon) * (b.Lat - o.Lat) - (a.Lat - o.Lat) * (b.Lon - o.Lon);

        List<IredoZonePoint> lower = [ ];
        foreach (IredoZonePoint p in sorted) {
            while (lower.Count >= 2 && Cross(lower[^2], lower[^1], p) <= 0) lower.RemoveAt(lower.Count - 1);
            lower.Add(p);
        }

        List<IredoZonePoint> upper = [ ];
        for (int i = sorted.Count - 1; i >= 0; i--) {
            IredoZonePoint p = sorted[i];
            while (upper.Count >= 2 && Cross(upper[^2], upper[^1], p) <= 0) upper.RemoveAt(upper.Count - 1);
            upper.Add(p);
        }

        lower.RemoveAt(lower.Count - 1);
        upper.RemoveAt(upper.Count - 1);
        lower.AddRange(upper);
        return lower;
    }

    [GeneratedRegex(@"\.ZL(\d+)", RegexOptions.CultureInvariant)]
    private static partial Regex GtfsZoneRegex();

    [GeneratedRegex(@"<select[^>]*id=['""]nastupnizona['""][^>]*>(.*?)</select>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex ZoneSelectRegex();

    [GeneratedRegex(@"<option[^>]*value=['""](\d+)['""][^>]*>(.*?)</option>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex OptionRegex();

    [GeneratedRegex(@"\((\d{4})\)$")]
    private static partial Regex ZoneCodeInLabelRegex();

    [GeneratedRegex(@"Počet tarifních jednic:.*?(\d+)", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex UnitsRegex();

    [GeneratedRegex(@"<tr[^>]*>(.*?)</tr>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex RowRegex();

    [GeneratedRegex(@"<t[dh][^>]*>(.*?)</t[dh]>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex CellRegex();

    [GeneratedRegex(@"<[^>]+>")]
    private static partial Regex TagRegex();
}

