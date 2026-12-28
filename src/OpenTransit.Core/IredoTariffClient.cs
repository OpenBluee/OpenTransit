using System.Collections.Concurrent;
using System.Globalization;
using System.Net;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace OpenTransit.Core;

public readonly record struct IredoFare(
    string  TariffName,
    string  Validity,
    decimal CashPriceCzk,
    decimal CardPriceCzk);

public sealed record IredoTariffResult(
    string                   FromZoneCode,
    string                   FromZoneName,
    string                   ToZoneCode,
    string                   ToZoneName,
    int                      TariffUnits,
    IReadOnlyList<IredoFare> Fares,
    string                   Overzones       = "",
    int?                     FromOredoZoneId = null,
    int?                     ToOredoZoneId   = null);

public readonly record struct IredoZonePoint(double Lat, double Lon);

public sealed record IredoZonePolygon(
    int                           Id,
    string                        Name,
    IReadOnlyList<IredoZonePoint> Polygon,
    bool                          Allowed    = false,
    bool                          IsEndpoint = false);

public sealed partial class IredoTariffClient(HttpClient? httpClient = null) {
    const string BaseUrl = "https://tim.oredo.cz/TarifniPocitadlo";
    static readonly TimeSpan StaleAfter = TimeSpan.FromHours(12);

    static readonly CultureInfo CzechCulture = CultureInfo.GetCultureInfo("cs-CZ");
    static readonly JsonSerializerOptions CacheJsonOpts = new() { PropertyNameCaseInsensitive = true };

    private sealed record CachedTariffEntry(IredoTariffResult Result, DateTime FetchedUtc, string ValidityId);
    private sealed class DiskCachePayload {
        public string? ValidityId { get; set; }
        public DateTime ValidityFetchedUtc { get; set; }
        public Dictionary<string, int> ZoneIds { get; set; } = new();
        public Dictionary<string, int> OverzoneIds { get; set; } = new();
        public Dictionary<string, CachedTariffEntry> Tariffs { get; set; } = new();
    }

    static readonly ConcurrentDictionary<string, int>               _zoneIdCache     = new();
    static readonly ConcurrentDictionary<string, int>               _overzoneIdCache = new();
    static readonly ConcurrentDictionary<string, CachedTariffEntry> _tariffCache     = new(StringComparer.OrdinalIgnoreCase);
    static readonly ConcurrentDictionary<string, byte>              _inflightRefresh = new(StringComparer.OrdinalIgnoreCase);
    static readonly ConcurrentDictionary<string, List<IredoZonePolygon>> _polygonCache = new();
    static readonly HttpClient _bgHttp = new() { Timeout = TimeSpan.FromSeconds(12) };
    static readonly object _saveLock = new();
    static Timer? _saveTimer;
    static string? _cacheFilePath;
    static volatile string? _cachedValidityId;
    static long _validityFetchedTicks;

    readonly HttpClient _http = httpClient ?? _bgHttp;

    /// <summary>
    /// Configures persistent disk caching for IREDO tariffs and loads existing entries immediately
    /// so cached fares are available instantaneously across server restarts.
    /// </summary>
    public static void ConfigurePersistence(string cacheDirectory) {
        try {
            Directory.CreateDirectory(cacheDirectory);
            _cacheFilePath = Path.Combine(cacheDirectory, "iredo-tariff-cache.json");
            if (!File.Exists(_cacheFilePath)) return;

            string json = File.ReadAllText(_cacheFilePath);
            DiskCachePayload? payload = JsonSerializer.Deserialize<DiskCachePayload>(json, CacheJsonOpts);
            if (payload is null) return;

            if (!string.IsNullOrWhiteSpace(payload.ValidityId)) {
                _cachedValidityId = payload.ValidityId;
                Interlocked.Exchange(ref _validityFetchedTicks, payload.ValidityFetchedUtc.Ticks);
            }
            foreach (var kv in payload.ZoneIds) _zoneIdCache[kv.Key] = kv.Value;
            foreach (var kv in payload.OverzoneIds) _overzoneIdCache[kv.Key] = kv.Value;
            foreach (var kv in payload.Tariffs) {
                if (kv.Value?.Result is not null) {
                    _tariffCache[kv.Key] = kv.Value;
                }
            }
            Console.WriteLine($"[IredoCache] Loaded {_tariffCache.Count} cached IREDO tariffs, {_zoneIdCache.Count} zone IDs from disk.");
        } catch (Exception ex) {
            Console.WriteLine($"[IredoCache] Load warning: {ex.Message}");
        }
    }

    public static int CachedTariffCount => _tariffCache.Count;

    static void ScheduleSave() {
        if (_cacheFilePath is null) return;
        lock (_saveLock) {
            _saveTimer ??= new Timer(_ => FlushToDisk(), null, Timeout.Infinite, Timeout.Infinite);
            _saveTimer.Change(1500, Timeout.Infinite);
        }
    }

    static void FlushToDisk() {
        string? path = _cacheFilePath;
        if (path is null) return;
        try {
            DiskCachePayload payload = new() {
                ValidityId = _cachedValidityId,
                ValidityFetchedUtc = new DateTime(Interlocked.Read(ref _validityFetchedTicks), DateTimeKind.Utc),
                ZoneIds = new Dictionary<string, int>(_zoneIdCache),
                OverzoneIds = new Dictionary<string, int>(_overzoneIdCache),
                Tariffs = new Dictionary<string, CachedTariffEntry>(_tariffCache, StringComparer.OrdinalIgnoreCase)
            };
            string tmp = path + ".tmp";
            File.WriteAllText(tmp, JsonSerializer.Serialize(payload));
            File.Move(tmp, path, overwrite: true);
        } catch (Exception ex) {
            Console.WriteLine($"[IredoCache] Save warning: {ex.Message}");
        }
    }

    static string PairKey(string fromZoneCode, string toZoneCode) => $"{fromZoneCode}:{toZoneCode}";

    public static string? ExtractIredoZoneCode(StopMetadata stop) {
        if (!string.IsNullOrEmpty(stop.ZoneId)) {
            foreach (string part in stop.ZoneId.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)) {
                if (part.StartsWith('I') &&
                    part.Length > 1 &&
                    part.AsSpan(1).IndexOfAnyExceptInRange('0', '9') < 0) {
                    return part[1..];
                }
            }
        }

        if (!string.IsNullOrEmpty(stop.GtfsId)) {
            Match m = GtfsZoneRegex().Match(stop.GtfsId);
            if (m.Success) return m.Groups[1].Value;
        }

        return null;
    }

    public async Task<string> GetCurrentValidityIdAsync(CancellationToken ct = default, bool forceRefresh = false) {
        string? existing = _cachedValidityId;
        long fetchedTicks = Interlocked.Read(ref _validityFetchedTicks);
        bool isFresh = existing is not null && (DateTime.UtcNow.Ticks - fetchedTicks) < StaleAfter.Ticks;
        if (existing is not null && !forceRefresh && isFresh) return existing;

        try {
            string html   = await _http.GetStringAsync(BaseUrl, ct);
            Match  select = ValiditySelectRegex().Match(html);
            if (!select.Success) {
                if (existing is not null) return existing;
                throw new InvalidOperationException("Could not find tarifValidity select in OREDO response.");
            }

            string? fallback = null;
            string? resolved = null;
            foreach (Match opt in OptionRegex().Matches(select.Groups[1].Value)) {
                string val   = opt.Groups[1].Value;
                string label = WebUtility.HtmlDecode(opt.Groups[2].Value);
                fallback ??= val;

                if (label.Contains("AKTU", StringComparison.OrdinalIgnoreCase)) {
                    resolved = val;
                    break;
                }
            }

            resolved ??= fallback;
            if (resolved is not null) {
                _cachedValidityId = resolved;
                Interlocked.Exchange(ref _validityFetchedTicks, DateTime.UtcNow.Ticks);
                ScheduleSave();
                return resolved;
            }
        } catch when (existing is not null) {
            return existing;
        }

        return existing ?? throw new InvalidOperationException("No tariff validity options found.");
    }

    public async Task<int?> ResolveZoneIdAsync(
        string            zoneCode,
        string?           validityId = null,
        CancellationToken ct         = default
    ) {
        validityId ??= await GetCurrentValidityIdAsync(ct);
        string cacheKey = $"{validityId}:{zoneCode}";
        if (_zoneIdCache.TryGetValue(cacheKey, out int cachedId)) {
            return cachedId;
        }

        using FormUrlEncodedContent form = new([
            new("text", zoneCode),
            new("typHledani", "Zony"),
            new("idPlatnostiTarifu", validityId)
        ]);

        using HttpResponseMessage resp = await _http.PostAsync($"{BaseUrl}/Home/ZonyZastavkyProSelect", form, ct);
        resp.EnsureSuccessStatusCode();

        await using Stream stream = await resp.Content.ReadAsStreamAsync(ct);
        using JsonDocument doc    = await JsonDocument.ParseAsync(stream, cancellationToken: ct);

        int? matchedId = null;
        foreach (JsonElement item in doc.RootElement.EnumerateArray()) {
            if (!item.TryGetProperty("Id", out JsonElement idEl)) continue;
            int id = idEl.GetInt32();

            string? zkratka = item.TryGetProperty("Zkratka", out JsonElement zEl) ? zEl.GetString() : null;
            if (string.Equals(zkratka, zoneCode, StringComparison.OrdinalIgnoreCase)) {
                matchedId = id;
                break;
            }

            matchedId ??= id;
        }

        if (matchedId.HasValue) {
            _zoneIdCache[cacheKey] = matchedId.Value;
            ScheduleSave();
        }

        return matchedId;
    }

    /// <summary>
    /// Instantly returns a cached IREDO tariff if available on disk/memory.
    /// If the cached entry is older than 12 hours, triggers a deduplicated background refresh
    /// (stale-while-revalidate) so the caller never waits.
    /// </summary>
    public IredoTariffResult? TryGetCachedTariff(string fromZoneCode, string toZoneCode) {
        string key = PairKey(fromZoneCode, toZoneCode);
        if (!_tariffCache.TryGetValue(key, out CachedTariffEntry? entry)) return null;

        if (DateTime.UtcNow - entry.FetchedUtc > StaleAfter) {
            TriggerBackgroundRefresh(fromZoneCode, toZoneCode);
        }
        return entry.Result;
    }

    void TriggerBackgroundRefresh(string fromZoneCode, string toZoneCode) {
        string key = PairKey(fromZoneCode, toZoneCode);
        if (!_inflightRefresh.TryAdd(key, 1)) return;

        _ = Task.Run(async () => {
            try {
                IredoTariffClient bgClient = new(_bgHttp);
                await bgClient.FetchAndStoreTariffAsync(fromZoneCode, toZoneCode, CancellationToken.None);
            } catch {
                // Keep serving the last known good cached tariff if OREDO is temporarily unreachable.
            } finally {
                _inflightRefresh.TryRemove(key, out _);
            }
        });
    }

    public async Task<IredoTariffResult?> GetTariffByZoneCodesAsync(
        string            fromZoneCode,
        string            toZoneCode,
        CancellationToken ct           = default,
        bool              forceRefresh = false
    ) {
        string key = PairKey(fromZoneCode, toZoneCode);
        if (!forceRefresh && _tariffCache.TryGetValue(key, out CachedTariffEntry? cached)) {
            if (DateTime.UtcNow - cached.FetchedUtc > StaleAfter) {
                TriggerBackgroundRefresh(fromZoneCode, toZoneCode);
            }
            return cached.Result;
        }

        return await FetchAndStoreTariffAsync(fromZoneCode, toZoneCode, ct);
    }

    async Task<IredoTariffResult?> FetchAndStoreTariffAsync(
        string            fromZoneCode,
        string            toZoneCode,
        CancellationToken ct
    ) {
        string validityId = await GetCurrentValidityIdAsync(ct);

        Task<int?> fromTask = ResolveZoneIdAsync(fromZoneCode, validityId, ct);
        Task<int?> toTask   = ResolveZoneIdAsync(toZoneCode, validityId, ct);
        await Task.WhenAll(fromTask, toTask);

        int? fromId = await fromTask;
        int? toId   = await toTask;
        if (fromId is null || toId is null) return null;

        IredoTariffResult? result = await GetTariffByOredoIdsAsync(
            fromId.Value, toId.Value, fromZoneCode, toZoneCode, validityId, ct);

        if (result is not null) {
            if (result.FromOredoZoneId.HasValue) _overzoneIdCache[$"{validityId}:{fromZoneCode}"] = result.FromOredoZoneId.Value;
            if (result.ToOredoZoneId.HasValue)   _overzoneIdCache[$"{validityId}:{toZoneCode}"]   = result.ToOredoZoneId.Value;
            _tariffCache[PairKey(fromZoneCode, toZoneCode)] = new CachedTariffEntry(result, DateTime.UtcNow, validityId);
            ScheduleSave();
        }
        return result;
    }

    public async Task EnsureAllOverzoneIdsLoadedAsync(CancellationToken ct = default) {
        string validityId = await GetCurrentValidityIdAsync(ct);
        string prefix = $"{validityId}:";
        int count = 0;
        foreach (string k in _overzoneIdCache.Keys) {
            if (k.StartsWith(prefix, StringComparison.Ordinal)) {
                count++;
                if (count >= 100) return;
            }
        }
        try {
            await GetZonePolygonsAsync(ct: ct);
        } catch {
            // Fallback to individual lookups if map endpoint is temporarily unavailable
        }
    }

    public async Task<int?> GetOverzoneIdAsync(string zoneCode, CancellationToken ct = default) {
        string validityId = await GetCurrentValidityIdAsync(ct);
        string key = $"{validityId}:{zoneCode}";
        if (_overzoneIdCache.TryGetValue(key, out int cached)) return cached;

        await EnsureAllOverzoneIdsLoadedAsync(ct);
        if (_overzoneIdCache.TryGetValue(key, out cached)) return cached;

        IredoTariffResult? selfTariff = await GetTariffByZoneCodesAsync(zoneCode, zoneCode, ct);
        return selfTariff?.FromOredoZoneId;
    }

    public async Task<IredoTariffResult?> GetTariffByOredoIdsAsync(
        int               fromOredoId,
        int               toOredoId,
        string            fromZoneCode = "",
        string            toZoneCode   = "",
        string?           validityId   = null,
        CancellationToken ct           = default
    ) {
        validityId ??= await GetCurrentValidityIdAsync(ct);

        using FormUrlEncodedContent form = new([
            new("idZonyNeboZastavkyOdkud", fromOredoId.ToString(CultureInfo.InvariantCulture)),
            new("idZonyNeboZastavkyKam", toOredoId.ToString(CultureInfo.InvariantCulture)),
            new("idPlatnostiTarifu", validityId)
        ]);

        using HttpResponseMessage resp = await _http.PostAsync($"{BaseUrl}/Home/Tarify", form, ct);
        resp.EnsureSuccessStatusCode();

        string html = await resp.Content.ReadAsStringAsync(ct);
        return ParseTariffHtml(html, fromZoneCode, toZoneCode);
    }

    public Task<IredoTariffResult?> GetTariffForStopsAsync(
        StopMetadata      fromStop,
        StopMetadata      toStop,
        CancellationToken ct = default
    ) {
        string? fromZone = ExtractIredoZoneCode(fromStop);
        string? toZone   = ExtractIredoZoneCode(toStop);
        if (fromZone is null || toZone is null) {
            return Task.FromResult<IredoTariffResult?>(null);
        }

        return GetTariffByZoneCodesAsync(fromZone, toZone, ct);
    }

    public async Task<IReadOnlyList<IredoZonePolygon>> GetZonePolygonsAsync(
        string?           overzones   = null,
        int?              fromZoneId  = null,
        int?              toZoneId    = null,
        string?           endpointIds = null,
        CancellationToken ct          = default
    ) {
        string validityId = await GetCurrentValidityIdAsync(ct);

        if (!_polygonCache.TryGetValue(validityId, out List<IredoZonePolygon>? baseZones)) {
            string seedOverzones = string.IsNullOrWhiteSpace(overzones) ? "36123" : overzones;
            using FormUrlEncodedContent form = new([
                new("platnostTarifuId", validityId),
                new("nadzonyId", seedOverzones)
            ]);

            using HttpResponseMessage resp = await _http.PostAsync($"{BaseUrl}/Mapa/ZakladniDataMapy", form, ct);
            resp.EnsureSuccessStatusCode();

            await using Stream stream = await resp.Content.ReadAsStreamAsync(ct);
            using JsonDocument doc    = await JsonDocument.ParseAsync(stream, cancellationToken: ct);

            List<IredoZonePolygon> parsed = [ ];
            if (doc.RootElement.TryGetProperty("zones", out JsonElement zonesEl)) {
                foreach (JsonElement z in zonesEl.EnumerateArray()) {
                    if (!z.TryGetProperty("id", out JsonElement idEl) ||
                        !z.TryGetProperty("polygon", out JsonElement polyEl) ||
                        polyEl.ValueKind != JsonValueKind.Array) {
                        continue;
                    }

                    string text = z.TryGetProperty("text", out JsonElement textEl) ? (textEl.GetString() ?? "") : "";
                    List<IredoZonePoint> pts = new(polyEl.GetArrayLength());
                    foreach (JsonElement pt in polyEl.EnumerateArray()) {
                        if (pt.TryGetProperty("lat", out JsonElement latEl) &&
                            pt.TryGetProperty("lon", out JsonElement lonEl)) {
                            pts.Add(new(latEl.GetDouble(), lonEl.GetDouble()));
                        }
                    }

                    if (pts.Count >= 3) {
                        int zid = idEl.GetInt32();
                        parsed.Add(new(zid, text, pts));
                        Match zm = ZoneCodeInParensRegex().Match(text);
                        if (zm.Success) {
                            _overzoneIdCache[$"{validityId}:{zm.Groups[1].Value}"] = zid;
                        }
                    }
                }
            }

            if (parsed.Count > 0) {
                _polygonCache[validityId] = parsed;
                ScheduleSave();
            }
            baseZones = parsed;
        }

        HashSet<int> allowedIds = [ ];
        if (!string.IsNullOrWhiteSpace(overzones)) {
            foreach (string part in overzones.Split('|', StringSplitOptions.RemoveEmptyEntries)) {
                if (int.TryParse(part, out int id)) allowedIds.Add(id);
            }
        }

        HashSet<int> extraEndpoints = [ ];
        if (!string.IsNullOrWhiteSpace(endpointIds)) {
            foreach (string part in endpointIds.Split(['|', ','], StringSplitOptions.RemoveEmptyEntries)) {
                if (int.TryParse(part.Trim(), out int id)) extraEndpoints.Add(id);
            }
        }

        List<IredoZonePolygon> result = new(baseZones.Count);
        foreach (IredoZonePolygon z in baseZones) {
            bool isEndpoint = (fromZoneId.HasValue && z.Id == fromZoneId.Value) ||
                              (toZoneId.HasValue   && z.Id == toZoneId.Value) ||
                              extraEndpoints.Contains(z.Id);
            bool allowed    = isEndpoint || allowedIds.Contains(z.Id);
            result.Add(z with { Allowed = allowed, IsEndpoint = isEndpoint });
        }

        return result;
    }

    public static HashSet<int> GetAllowedOredoZoneIds(IredoTariffResult tariff) {
        HashSet<int> ids = [ ];
        if (!string.IsNullOrWhiteSpace(tariff.Overzones)) {
            foreach (string part in tariff.Overzones.Split('|', StringSplitOptions.RemoveEmptyEntries)) {
                if (int.TryParse(part, out int id)) ids.Add(id);
            }
        }
        if (tariff.FromOredoZoneId.HasValue) ids.Add(tariff.FromOredoZoneId.Value);
        if (tariff.ToOredoZoneId.HasValue) ids.Add(tariff.ToOredoZoneId.Value);
        return ids;
    }

    public static int ParseValidityMinutes(string? validity) {
        if (string.IsNullOrWhiteSpace(validity)) return 0;
        Match minMatch = Regex.Match(validity, @"(\d+)\s*min", RegexOptions.IgnoreCase);
        if (minMatch.Success && int.TryParse(minMatch.Groups[1].Value, out int mins)) return mins;
        Match hrMatch = Regex.Match(validity, @"(\d+)\s*hod", RegexOptions.IgnoreCase);
        if (hrMatch.Success && int.TryParse(hrMatch.Groups[1].Value, out int hrs)) return hrs * 60;
        return 0;
    }

    static IredoTariffResult? ParseTariffHtml(string html, string fromZoneCode, string toZoneCode) {
        Match unitsMatch = TariffUnitsRegex().Match(html);
        if (!unitsMatch.Success || !int.TryParse(unitsMatch.Groups[1].Value, out int tariffUnits)) {
            return null;
        }

        string fromName = fromZoneCode;
        string toName   = toZoneCode;
        MatchCollection zoneMatches = ZoneNameRegex().Matches(html);
        if (zoneMatches.Count >= 2) {
            fromName = WebUtility.HtmlDecode(zoneMatches[0].Groups[1].Value.Trim());
            toName   = WebUtility.HtmlDecode(zoneMatches[1].Groups[1].Value.Trim());
        }

        Match tbodyMatch = FirstTbodyRegex().Match(html);
        if (!tbodyMatch.Success) return null;

        List<IredoFare> fares = [ ];
        foreach (Match row in TableRowRegex().Matches(tbodyMatch.Groups[1].Value)) {
            MatchCollection cells = TableCellRegex().Matches(row.Groups[1].Value);
            if (cells.Count < 4) continue;

            string name     = CleanText(cells[0].Groups[1].Value);
            string validity = CleanText(cells[1].Groups[1].Value);
            if (TryParsePrice(cells[2].Groups[1].Value, out decimal cash) &&
                TryParsePrice(cells[3].Groups[1].Value, out decimal card)) {
                fares.Add(new(name, validity, cash, card));
            }
        }

        string overzones = "";
        int?   fromOredo = null;
        int?   toOredo   = null;
        Match  overMatch = OverzonesRegex().Match(html);
        if (overMatch.Success) {
            overzones = overMatch.Groups[1].Value;
            if (int.TryParse(overMatch.Groups[2].Value, out int fId)) fromOredo = fId;
            if (int.TryParse(overMatch.Groups[3].Value, out int tId)) toOredo   = tId;
        }

        return new(fromZoneCode, fromName, toZoneCode, toName, tariffUnits, fares, overzones, fromOredo, toOredo);
    }

    static string CleanText(string raw) =>
        WebUtility.HtmlDecode(HtmlTagRegex().Replace(raw, "")).Replace('\u00A0', ' ').Trim();

    static bool TryParsePrice(string raw, out decimal price) {
        string cleaned = CleanText(raw)
            .Replace("Kč", "", StringComparison.OrdinalIgnoreCase)
            .Trim();
        return decimal.TryParse(cleaned, NumberStyles.Number, CzechCulture, out price);
    }

    [GeneratedRegex(@"\.ZI(\d+)", RegexOptions.CultureInvariant)]
    private static partial Regex GtfsZoneRegex();

    [GeneratedRegex(@"<select[^>]*id=""tarifValidity""[^>]*>(.*?)</select>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex ValiditySelectRegex();

    [GeneratedRegex(@"<option[^>]*value=""([^""]+)""[^>]*>(.*?)</option>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex OptionRegex();

    [GeneratedRegex(@"tarifn(?:í|&#237;)ch jednic:\s*(\d+)", RegexOptions.IgnoreCase)]
    private static partial Regex TariffUnitsRegex();

    [GeneratedRegex(@"<span[^>]*vdvLargeBadge[^>]*>[^<]*</span>\s*<strong>(.*?)</strong>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex ZoneNameRegex();

    [GeneratedRegex(@"<tbody>(.*?)</tbody>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex FirstTbodyRegex();

    [GeneratedRegex(@"<tr[^>]*>(.*?)</tr>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex TableRowRegex();

    [GeneratedRegex(@"<td[^>]*>(.*?)</td>", RegexOptions.Singleline | RegexOptions.IgnoreCase)]
    private static partial Regex TableCellRegex();

    [GeneratedRegex(@"<[^>]+>")]
    private static partial Regex HtmlTagRegex();

    [GeneratedRegex(@"\((\d+)\)\s*$")]
    private static partial Regex ZoneCodeInParensRegex();

    [GeneratedRegex(@"id=""overzones""[^>]*value=""([^""]*)""[^>]*data-zone-from-id=""(\d+)""[^>]*data-zone-to-id=""(\d+)""", RegexOptions.IgnoreCase)]
    private static partial Regex OverzonesRegex();
}

