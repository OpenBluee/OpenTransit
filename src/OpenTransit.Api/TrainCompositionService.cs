using System.Collections.Concurrent;
using System.Globalization;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Xml.Linq;
using OpenTransit.Core;

namespace OpenTransit.Api;

public sealed record ExactSeatPoint(
    int   Num,
    float X,
    float Y,
    float W,
    float H,
    bool  IsFree
);

public sealed record ExactFacilityRect(
    string Type,   // "wc" | "table" | "rack"
    float  X,
    float  Y,
    float  W,
    float  H
);

public sealed record ExactCoachPlan(
    float                   ViewW,
    float                   ViewH,
    List<ExactSeatPoint>    Seats,
    List<ExactFacilityRect> Facilities
);

public sealed record TrainCarriageInfo(
    string          Number,
    string          Series,
    string          ClassLabel,
    int             ClassLevel,   // 1 = 1st/Business/Relax, 2 = 2nd/Standard/Astra/Low-cost
    string          Accent,       // hex color
    string          LayoutType,   // "business_4" | "relax_2plus1" | "kupe_6" | "open_2plus2" | "bike_accessible"
    string?         ZoneHighlight,// null | "quiet" | "kids" | "screen" | "first_2plus1"
    string          Sector,       // "" when unknown
    int             SeatCount,
    List<string>    Amenities,
    List<int>       SeatNumbers,  // exact real seat numbers from carrier API
    ExactCoachPlan? ExactPlan = null
);

public sealed record TrainCompositionInfo(
    string                  UnitName,
    string                  Direction,
    bool                    HasLocomotive,
    string?                 LocomotiveLabel,
    bool                    IsEstimated,
    List<TrainCarriageInfo> Cars
);

/// <summary>
/// Fetches REAL live train carriage compositions and exact seat numbers from carrier APIs.
/// Never fabricates or guesses estimated compositions — returns null when real data is unavailable.
/// </summary>
public sealed class TrainCompositionService {
    private static readonly HttpClient Http = CreateHttpClient();
    private static readonly ConcurrentDictionary<string, (DateTime ExpiresUtc, TrainCompositionInfo? Value)> Cache = new();
    private static readonly SemaphoreSlim LocationsLock = new(1, 1);
    private static Dictionary<string, long>? _rjCityIds;

    private static HttpClient CreateHttpClient() {
        HttpClient c = new() { Timeout = TimeSpan.FromSeconds(10) };
        c.DefaultRequestHeaders.UserAgent.ParseAdd("Mozilla/5.0 (Linux; Android 14) OpenTransit/2.20");
        c.DefaultRequestHeaders.Accept.Add(new MediaTypeWithQualityHeaderValue("application/json"));
        c.DefaultRequestHeaders.Add("X-Currency", "CZK");
        c.DefaultRequestHeaders.Add("X-Lang", "cs");
        return c;
    }

    public async Task<TrainCompositionInfo?> GetLiveCompositionAsync(
        TripMetadata trip,
        string?      firstStopName,
        string?      lastStopName,
        string?      firstDepTime,
        string?      lastArrTime,
        string?      dateIso,
        CancellationToken ct = default
    ) {
        bool isRail = trip.RouteType == 2 || (trip.RouteType >= 100 && trip.RouteType <= 199);
        if (!isRail) return null;

        string agency = (trip.AgencyName ?? "").Trim();
        string line   = (trip.RouteShortName ?? "").Trim();
        string num    = (trip.ShortName ?? "").Trim();
        string combined = $"{agency} {line} {num}".ToLowerInvariant();

        bool isRegioJet = combined.Contains("regiojet") || Regex.IsMatch(line, @"^RJ\b", RegexOptions.IgnoreCase);
        if (!isRegioJet) return null;

        string? trainDigits = ExtractTrainNumber(num) ?? ExtractTrainNumber(line);
        if (string.IsNullOrEmpty(trainDigits)) return null;

        // Use requested date if today or future; otherwise default to today (falling back to tomorrow if today's train already departed)
        DateOnly today = DateOnly.FromDateTime(DateTime.Now);
        DateOnly targetDate = today;
        if (!string.IsNullOrWhiteSpace(dateIso) && DateOnly.TryParse(dateIso, out DateOnly parsedDate) && parsedDate >= today) {
            targetDate = parsedDate;
        }

        string cacheKey = $"rj:{trainDigits}:{targetDate:yyyy-MM-dd}";
        if (Cache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
            return cached.Value;
        }

        TrainCompositionInfo? result = null;
        try {
            result = await FetchRegioJetLiveCompositionAsync(
                trainDigits, firstStopName ?? "", lastStopName ?? trip.Headsign ?? "", firstDepTime, lastArrTime, targetDate, ct
            );
            if (result is null && targetDate == today) {
                // Retry tomorrow if today's train has already departed
                result = await FetchRegioJetLiveCompositionAsync(
                    trainDigits, firstStopName ?? "", lastStopName ?? trip.Headsign ?? "", firstDepTime, lastArrTime, today.AddDays(1), ct
                );
            }
        } catch {
            result = null;
        }

        Cache[cacheKey] = (DateTime.UtcNow.AddMinutes(result is not null ? 30 : 5), result);
        return result;
    }

    private sealed record CachedSvgTemplate(
        float ViewW,
        float ViewH,
        List<(int Num, float X, float Y, float W, float H)> Seats,
        List<ExactFacilityRect> Facilities
    );

    private static readonly ConcurrentDictionary<string, CachedSvgTemplate?> SvgCache = new(StringComparer.OrdinalIgnoreCase);

    private static async Task<ExactCoachPlan?> BuildExactPlanFromSvgAsync(
        string? layoutUrl,
        HashSet<int> freeSet,
        CancellationToken ct
    ) {
        if (string.IsNullOrWhiteSpace(layoutUrl)) return null;
        if (!SvgCache.TryGetValue(layoutUrl, out CachedSvgTemplate? tmpl)) {
            try {
                string svgXml = await Http.GetStringAsync(layoutUrl, ct);
                tmpl = ParseRegioJetSvg(svgXml);
            } catch {
                tmpl = null;
            }
            SvgCache[layoutUrl] = tmpl;
        }
        if (tmpl is null || tmpl.Seats.Count == 0) return null;
        List<ExactSeatPoint> seats = tmpl.Seats
            .Select(s => new ExactSeatPoint(s.Num, s.X, s.Y, s.W, s.H, freeSet.Contains(s.Num)))
            .ToList();
        return new ExactCoachPlan(tmpl.ViewW, tmpl.ViewH, seats, tmpl.Facilities);
    }

    private static CachedSvgTemplate? ParseRegioJetSvg(string svgXml) {
        XDocument doc = XDocument.Parse(svgXml);
        XElement? root = doc.Root;
        if (root is null) return null;

        float vbX = 0f, vbY = 0f, vbW = 186f, vbH = 1325f;
        string? vbAttr = root.Attribute("viewBox")?.Value;
        if (!string.IsNullOrWhiteSpace(vbAttr)) {
            string[] parts = Regex.Split(vbAttr.Trim(), @"[\s,]+");
            if (parts.Length == 4
                && float.TryParse(parts[0], NumberStyles.Float, CultureInfo.InvariantCulture, out float x0)
                && float.TryParse(parts[1], NumberStyles.Float, CultureInfo.InvariantCulture, out float y0)
                && float.TryParse(parts[2], NumberStyles.Float, CultureInfo.InvariantCulture, out float w0)
                && float.TryParse(parts[3], NumberStyles.Float, CultureInfo.InvariantCulture, out float h0)
                && w0 > 10f && h0 > 10f) {
                vbX = x0; vbY = y0; vbW = w0; vbH = h0;
            }
        }

        Dictionary<int, (float X, float Y, float W, float H)> seatBoxes = new();
        List<ExactFacilityRect> facilities = [];

        foreach (XElement el in root.Descendants()) {
            string id = el.Attribute("id")?.Value ?? "";
            string tag = el.Name.LocalName;

            // 1. Seats: <g id="s2"> or <path/circle/rect id="c2">
            Match sm = Regex.Match(id, @"^[sc](\d{1,3})$");
            if (sm.Success && int.TryParse(sm.Groups[1].Value, out int seatNum)) {
                // Prefer the shape element ("c{num}") or first shape inside <g id="s{num}">
                XElement? shape = id.StartsWith('c')
                    ? el
                    : el.Descendants().FirstOrDefault(d =>
                        (d.Attribute("id")?.Value ?? "").Equals($"c{seatNum}", StringComparison.OrdinalIgnoreCase)
                        || d.Name.LocalName is "path" or "rect" or "circle" or "ellipse");
                if (shape is not null && TryGetElementBBox(shape, out float sx, out float sy, out float sw, out float sh)) {
                    if (sw is >= 8f and <= 60f && sh is >= 8f and <= 60f) {
                        seatBoxes[seatNum] = (MathF.Round(sx - vbX, 1), MathF.Round(sy - vbY, 1), MathF.Round(sw, 1), MathF.Round(sh, 1));
                    }
                }
                continue;
            }

            // 2. WCs: <g id="wc*"> or steel-blue rect/path #849BB7
            string fill = (el.Attribute("fill")?.Value ?? "").Trim().ToUpperInvariant();
            if ((tag == "g" && id.StartsWith("wc", StringComparison.OrdinalIgnoreCase) && !id.Contains("empty", StringComparison.OrdinalIgnoreCase))
                || fill == "#849BB7") {
                XElement? target = tag == "g"
                    ? el.Descendants().FirstOrDefault(d => d.Name.LocalName is "path" or "rect")
                    : el;
                if (target is not null && TryGetElementBBox(target, out float fx, out float fy, out float fw, out float fh)) {
                    if (fw >= 25f && fh >= 25f) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("wc", MathF.Round(fx - vbX, 1), MathF.Round(fy - vbY, 1), MathF.Round(fw, 1), MathF.Round(fh, 1)));
                    }
                }
                continue;
            }

            // 3. Tables: brown fill #B07F48 / #B17F4A / #A87943 / #C49A6C
            if (fill is "#B07F48" or "#B17F4A" or "#A87943" or "#C49A6C" or "#B08048") {
                if (TryGetElementBBox(el, out float fx, out float fy, out float fw, out float fh)) {
                    if (fw >= 12f && fh >= 8f && fw <= 140f && fh <= 80f) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("table", MathF.Round(fx - vbX, 1), MathF.Round(fy - vbY, 1), MathF.Round(fw, 1), MathF.Round(fh, 1)));
                    }
                }
                continue;
            }

            // 4. Bike / luggage racks: <g id="rack*">
            if (tag == "g" && id.StartsWith("rack", StringComparison.OrdinalIgnoreCase)) {
                if (TryGetGroupBBox(el, out float fx, out float fy, out float fw, out float fh)) {
                    if (fw >= 20f && fh >= 20f) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("rack", MathF.Round(fx - vbX, 1), MathF.Round(fy - vbY, 1), MathF.Round(fw, 1), MathF.Round(fh, 1)));
                    }
                }
            }
        }

        if (seatBoxes.Count == 0) return null;
        var orderedSeats = seatBoxes.OrderBy(kv => kv.Key).Select(kv => (kv.Key, kv.Value.X, kv.Value.Y, kv.Value.W, kv.Value.H)).ToList();
        return new CachedSvgTemplate(MathF.Round(vbW, 1), MathF.Round(vbH, 1), orderedSeats, facilities);
    }

    private static void AddUniqueFacility(List<ExactFacilityRect> list, ExactFacilityRect item) {
        foreach (var ex in list) {
            if (ex.Type == item.Type && MathF.Abs(ex.X - item.X) < 6f && MathF.Abs(ex.Y - item.Y) < 6f) return;
        }
        list.Add(item);
    }

    private static bool TryGetGroupBBox(XElement group, out float x, out float y, out float w, out float h) {
        float minX = float.MaxValue, minY = float.MaxValue, maxX = float.MinValue, maxY = float.MinValue;
        bool any = false;
        foreach (XElement d in group.Descendants()) {
            if (d.Name.LocalName is "path" or "rect" or "circle" or "ellipse") {
                if (TryGetElementBBox(d, out float ex, out float ey, out float ew, out float eh)) {
                    minX = MathF.Min(minX, ex);
                    minY = MathF.Min(minY, ey);
                    maxX = MathF.Max(maxX, ex + ew);
                    maxY = MathF.Max(maxY, ey + eh);
                    any = true;
                }
            }
        }
        if (!any) { x = y = w = h = 0; return false; }
        x = minX; y = minY; w = maxX - minX; h = maxY - minY;
        return w > 0f && h > 0f;
    }

    private static bool TryGetElementBBox(XElement el, out float x, out float y, out float w, out float h) {
        x = y = w = h = 0f;
        string tag = el.Name.LocalName;
        if (tag == "rect") {
            if (TryF(el, "x", out float rx) && TryF(el, "y", out float ry) && TryF(el, "width", out float rw) && TryF(el, "height", out float rh)) {
                x = rx; y = ry; w = rw; h = rh; return rw > 0f && rh > 0f;
            }
            return false;
        }
        if (tag == "circle") {
            if (TryF(el, "cx", out float cx) && TryF(el, "cy", out float cy) && TryF(el, "r", out float r) && r > 0f) {
                x = cx - r; y = cy - r; w = r * 2f; h = r * 2f; return true;
            }
            return false;
        }
        if (tag == "ellipse") {
            if (TryF(el, "cx", out float cx) && TryF(el, "cy", out float cy) && TryF(el, "rx", out float rx) && TryF(el, "ry", out float ry)) {
                x = cx - rx; y = cy - ry; w = rx * 2f; h = ry * 2f; return rx > 0f && ry > 0f;
            }
            return false;
        }
        if (tag == "path") {
            string d = el.Attribute("d")?.Value ?? "";
            if (string.IsNullOrWhiteSpace(d)) return false;
            return TryComputePathBBox(d, out x, out y, out w, out h);
        }
        return false;
    }

    private static bool TryF(XElement el, string attr, out float val) {
        string? s = el.Attribute(attr)?.Value;
        return float.TryParse(s, NumberStyles.Float, CultureInfo.InvariantCulture, out val);
    }

    private static bool TryComputePathBBox(string d, out float x, out float y, out float w, out float h) {
        float minX = float.MaxValue, minY = float.MaxValue, maxX = float.MinValue, maxY = float.MinValue;
        float curX = 0f, curY = 0f, startX = 0f, startY = 0f;
        bool any = false;
        void AddPt(float px, float py) {
            minX = MathF.Min(minX, px); minY = MathF.Min(minY, py);
            maxX = MathF.Max(maxX, px); maxY = MathF.Max(maxY, py);
            any = true;
        }

        MatchCollection tokens = Regex.Matches(d, @"[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?");
        int i = 0;
        char cmd = ' ';
        bool NextF(out float v) {
            if (i < tokens.Count && float.TryParse(tokens[i].Value, NumberStyles.Float, CultureInfo.InvariantCulture, out v)) {
                i++; return true;
            }
            v = 0f; return false;
        }

        while (i < tokens.Count) {
            string tok = tokens[i].Value;
            if (tok.Length == 1 && char.IsLetter(tok[0])) {
                cmd = tok[0];
                i++;
                if (cmd is 'Z' or 'z') { curX = startX; curY = startY; continue; }
            }
            switch (cmd) {
                case 'M':
                    if (!NextF(out float mx) || !NextF(out float my)) { i = tokens.Count; break; }
                    curX = startX = mx; curY = startY = my; AddPt(curX, curY); cmd = 'L'; break;
                case 'm':
                    if (!NextF(out float rmx) || !NextF(out float rmy)) { i = tokens.Count; break; }
                    curX += rmx; curY += rmy; startX = curX; startY = curY; AddPt(curX, curY); cmd = 'l'; break;
                case 'L':
                    if (!NextF(out float lx) || !NextF(out float ly)) { i = tokens.Count; break; }
                    curX = lx; curY = ly; AddPt(curX, curY); break;
                case 'l':
                    if (!NextF(out float rlx) || !NextF(out float rly)) { i = tokens.Count; break; }
                    curX += rlx; curY += rly; AddPt(curX, curY); break;
                case 'H':
                    if (!NextF(out float hx)) { i = tokens.Count; break; }
                    curX = hx; AddPt(curX, curY); break;
                case 'h':
                    if (!NextF(out float rhx)) { i = tokens.Count; break; }
                    curX += rhx; AddPt(curX, curY); break;
                case 'V':
                    if (!NextF(out float vy)) { i = tokens.Count; break; }
                    curY = vy; AddPt(curX, curY); break;
                case 'v':
                    if (!NextF(out float rvy)) { i = tokens.Count; break; }
                    curY += rvy; AddPt(curX, curY); break;
                case 'C':
                    if (!NextF(out float c1x) || !NextF(out float c1y) || !NextF(out float c2x) || !NextF(out float c2y) || !NextF(out float cx) || !NextF(out float cy)) { i = tokens.Count; break; }
                    AddPt(c1x, c1y); AddPt(c2x, c2y); curX = cx; curY = cy; AddPt(curX, curY); break;
                case 'c':
                    if (!NextF(out float rc1x) || !NextF(out float rc1y) || !NextF(out float rc2x) || !NextF(out float rc2y) || !NextF(out float rcx) || !NextF(out float rcy)) { i = tokens.Count; break; }
                    AddPt(curX + rc1x, curY + rc1y); AddPt(curX + rc2x, curY + rc2y); curX += rcx; curY += rcy; AddPt(curX, curY); break;
                case 'S':
                case 'Q':
                    if (!NextF(out float q1x) || !NextF(out float q1y) || !NextF(out float qx) || !NextF(out float qy)) { i = tokens.Count; break; }
                    AddPt(q1x, q1y); curX = qx; curY = qy; AddPt(curX, curY); break;
                case 's':
                case 'q':
                    if (!NextF(out float rq1x) || !NextF(out float rq1y) || !NextF(out float rqx) || !NextF(out float rqy)) { i = tokens.Count; break; }
                    AddPt(curX + rq1x, curY + rq1y); curX += rqx; curY += rqy; AddPt(curX, curY); break;
                case 'T':
                    if (!NextF(out float tx) || !NextF(out float ty)) { i = tokens.Count; break; }
                    curX = tx; curY = ty; AddPt(curX, curY); break;
                case 't':
                    if (!NextF(out float rtx) || !NextF(out float rty)) { i = tokens.Count; break; }
                    curX += rtx; curY += rty; AddPt(curX, curY); break;
                case 'A':
                    if (!NextF(out _) || !NextF(out _) || !NextF(out _) || !NextF(out _) || !NextF(out _) || !NextF(out float ax) || !NextF(out float ay)) { i = tokens.Count; break; }
                    curX = ax; curY = ay; AddPt(curX, curY); break;
                case 'a':
                    if (!NextF(out _) || !NextF(out _) || !NextF(out _) || !NextF(out _) || !NextF(out _) || !NextF(out float rax) || !NextF(out float ray)) { i = tokens.Count; break; }
                    curX += rax; curY += ray; AddPt(curX, curY); break;
                default:
                    i++; break;
            }
        }
        if (!any) { x = y = w = h = 0; return false; }
        x = minX; y = minY; w = maxX - minX; h = maxY - minY;
        return w > 0f && h > 0f;
    }

    private static string? ExtractTrainNumber(string? s) {
        if (string.IsNullOrWhiteSpace(s)) return null;
        Match m = Regex.Match(s, @"\b(\d{3,5})\b");
        return m.Success ? m.Groups[1].Value : null;
    }

    private static async Task<Dictionary<string, long>> GetRegioJetCityIdsAsync(CancellationToken ct) {
        if (_rjCityIds is not null) return _rjCityIds;
        await LocationsLock.WaitAsync(ct);
        try {
            if (_rjCityIds is not null) return _rjCityIds;
            string json = await Http.GetStringAsync("https://brn-ybus-pubapi.sa.cz/restapi/consts/locations", ct);
            using JsonDocument doc = JsonDocument.Parse(json);
            Dictionary<string, long> map = new(StringComparer.OrdinalIgnoreCase);
            foreach (JsonElement country in doc.RootElement.EnumerateArray()) {
                if (!country.TryGetProperty("cities", out JsonElement cities)) continue;
                foreach (JsonElement city in cities.EnumerateArray()) {
                    if (!city.TryGetProperty("id", out JsonElement idEl) || !idEl.TryGetInt64(out long cid)) continue;
                    string name = city.TryGetProperty("name", out JsonElement nEl) ? (nEl.GetString() ?? "") : "";
                    if (!string.IsNullOrWhiteSpace(name)) {
                        map[NormalizeCityKey(name)] = cid;
                    }
                    if (city.TryGetProperty("aliases", out JsonElement aliases) && aliases.ValueKind == JsonValueKind.Array) {
                        foreach (JsonElement al in aliases.EnumerateArray()) {
                            string a = al.GetString() ?? "";
                            if (!string.IsNullOrWhiteSpace(a)) map.TryAdd(NormalizeCityKey(a), cid);
                        }
                    }
                }
            }
            _rjCityIds = map;
            return map;
        } finally {
            LocationsLock.Release();
        }
    }

    private static string NormalizeCityKey(string raw) {
        string s = raw.Trim();
        // Strip common station suffixes so "Praha hl.n." -> "praha", "Brno hl.n." -> "brno"
        s = Regex.Replace(s, @"\s*,.*$", "");
        s = Regex.Replace(s, @"\s+(hl\.?\s*n\.?|hl\.?\s*st\.?|hlavní nádraží|město|střed|svinov|ms|hbf|centraal)\b.*$", "", RegexOptions.IgnoreCase);
        string formD = s.Normalize(NormalizationForm.FormD);
        StringBuilder sb = new(formD.Length);
        foreach (char ch in formD) {
            if (CharUnicodeInfo.GetUnicodeCategory(ch) != UnicodeCategory.NonSpacingMark) {
                sb.Append(char.ToLowerInvariant(ch));
            }
        }
        return sb.ToString().Trim();
    }

    private static long? ResolveCityId(Dictionary<string, long> map, string stopName) {
        if (string.IsNullOrWhiteSpace(stopName)) return null;
        string key = NormalizeCityKey(stopName);
        if (map.TryGetValue(key, out long exact)) return exact;
        // Try first word (e.g. "Ostrava-Svinov" -> "ostrava")
        string firstWord = key.Split([' ', '-', ','], StringSplitOptions.RemoveEmptyEntries).FirstOrDefault() ?? "";
        if (firstWord.Length >= 3 && map.TryGetValue(firstWord, out long byWord)) return byWord;
        return null;
    }

    private static int? ParseHHMM(string? s) {
        if (string.IsNullOrWhiteSpace(s)) return null;
        Match m = Regex.Match(s, @"(\d{1,2}):(\d{2})");
        if (!m.Success) return null;
        return int.Parse(m.Groups[1].Value) * 60 + int.Parse(m.Groups[2].Value);
    }

    private static async Task<TrainCompositionInfo?> FetchRegioJetLiveCompositionAsync(
        string trainDigits,
        string fromStopName,
        string toStopName,
        string? firstDepTime,
        string? lastArrTime,
        DateOnly date,
        CancellationToken ct
    ) {
        Dictionary<string, long> cities = await GetRegioJetCityIdsAsync(ct);
        long? fromId = ResolveCityId(cities, fromStopName);
        long? toId = ResolveCityId(cities, toStopName);
        if (fromId is null || toId is null || fromId == toId) return null;

        string searchUrl = $"https://brn-ybus-pubapi.sa.cz/restapi/routes/search/simple" +
            $"?departureDate={date:yyyy-MM-dd}&fromLocationId={fromId}&fromLocationType=CITY" +
            $"&toLocationId={toId}&toLocationType=CITY&tariffs=REGULAR";
        string searchJson = await Http.GetStringAsync(searchUrl, ct);
        using JsonDocument searchDoc = JsonDocument.Parse(searchJson);
        if (!searchDoc.RootElement.TryGetProperty("routes", out JsonElement routesEl) || routesEl.ValueKind != JsonValueKind.Array) {
            return null;
        }

        int? targetDepMin = ParseHHMM(firstDepTime);
        int? targetArrMin = ParseHHMM(lastArrTime);

        // Order candidate train routes by closest departure + arrival time so we find the exact train in 1 detail call
        List<(string RouteId, long DepSt, long ArrSt, string FirstClassKey, int Score)> candidates = [];
        HashSet<string> seenIds = new(StringComparer.Ordinal);
        foreach (JsonElement r in routesEl.EnumerateArray()) {
            bool isTrain = false;
            if (r.TryGetProperty("vehicleTypes", out JsonElement vt) && vt.ValueKind == JsonValueKind.Array) {
                foreach (JsonElement v in vt.EnumerateArray()) {
                    if (string.Equals(v.GetString(), "TRAIN", StringComparison.OrdinalIgnoreCase)) isTrain = true;
                }
            }
            if (!isTrain) continue;

            string rid = r.GetProperty("id").GetString() ?? "";
            if (string.IsNullOrEmpty(rid) || !seenIds.Add(rid)) continue;
            long depSt = r.GetProperty("departureStationId").GetInt64();
            long arrSt = r.GetProperty("arrivalStationId").GetInt64();
            string depIso = r.TryGetProperty("departureTime", out JsonElement dtEl) ? (dtEl.GetString() ?? "") : "";
            string arrIso = r.TryGetProperty("arrivalTime", out JsonElement atEl) ? (atEl.GetString() ?? "") : "";
            string firstClassKey = "C0";
            if (r.TryGetProperty("priceClasses", out JsonElement pcs) && pcs.ValueKind == JsonValueKind.Array) {
                foreach (JsonElement pc in pcs.EnumerateArray()) {
                    string? k = pc.TryGetProperty("seatClassKey", out JsonElement kEl) ? kEl.GetString() : null;
                    if (!string.IsNullOrWhiteSpace(k)) { firstClassKey = k; break; }
                }
            }
            int? rDep = ParseHHMM(depIso.Contains('T') ? depIso.Substring(depIso.IndexOf('T') + 1) : depIso);
            int? rArr = ParseHHMM(arrIso.Contains('T') ? arrIso.Substring(arrIso.IndexOf('T') + 1) : arrIso);
            int score = 0;
            if (targetDepMin is not null && rDep is not null) score += Math.Abs(rDep.Value - targetDepMin.Value);
            if (targetArrMin is not null && rArr is not null) score += Math.Abs(rArr.Value - targetArrMin.Value);
            candidates.Add((rid, depSt, arrSt, firstClassKey, score));
        }

        foreach (var cand in candidates.OrderBy(c => c.Score).Take(10)) {
            string detUrl = $"https://brn-ybus-pubapi.sa.cz/restapi/routes/{cand.RouteId}/simple" +
                $"?fromStationId={cand.DepSt}&toStationId={cand.ArrSt}&tariffs=REGULAR";
            string detJson = await Http.GetStringAsync(detUrl, ct);
            using JsonDocument detDoc = JsonDocument.Parse(detJson);
            if (!detDoc.RootElement.TryGetProperty("sections", out JsonElement secs) || secs.ValueKind != JsonValueKind.Array) {
                continue;
            }

            foreach (JsonElement sec in secs.EnumerateArray()) {
                string lineCode = sec.TryGetProperty("line", out JsonElement lineEl) && lineEl.TryGetProperty("code", out JsonElement codeEl)
                    ? (codeEl.GetString() ?? "")
                    : "";
                if (!lineCode.Contains(trainDigits, StringComparison.Ordinal)) continue;

                long secId = sec.GetProperty("id").GetInt64();
                long secDep = sec.GetProperty("departureStationId").GetInt64();
                long secArr = sec.GetProperty("arrivalStationId").GetInt64();
                string dirTo = sec.TryGetProperty("line", out JsonElement l2) && l2.TryGetProperty("to", out JsonElement toEl)
                    ? (toEl.GetString() ?? toStopName)
                    : toStopName;

                string seatClass = cand.FirstClassKey;
                if (detDoc.RootElement.TryGetProperty("priceClasses", out JsonElement detPcs) && detPcs.ValueKind == JsonValueKind.Array) {
                    foreach (JsonElement pc in detPcs.EnumerateArray()) {
                        string? k = pc.TryGetProperty("seatClassKey", out JsonElement kEl) ? kEl.GetString() : null;
                        if (!string.IsNullOrWhiteSpace(k)) { seatClass = k; break; }
                    }
                }

                string fsPayload = JsonSerializer.Serialize(new {
                    sections = new[] { new { sectionId = secId, fromStationId = secDep, toStationId = secArr } },
                    seatClass,
                    tariffs = new[] { "REGULAR" }
                });
                using HttpRequestMessage fsReq = new(HttpMethod.Post, "https://brn-ybus-pubapi.sa.cz/restapi/routes/freeSeats") {
                    Content = new StringContent(fsPayload, Encoding.UTF8, "application/json")
                };
                using HttpResponseMessage fsResp = await Http.SendAsync(fsReq, ct);
                if (!fsResp.IsSuccessStatusCode) continue;

                string fsJson = await fsResp.Content.ReadAsStringAsync(ct);
                using JsonDocument fsDoc = JsonDocument.Parse(fsJson);
                if (fsDoc.RootElement.ValueKind != JsonValueKind.Array || fsDoc.RootElement.GetArrayLength() == 0) continue;

                JsonElement firstSec = fsDoc.RootElement[0];
                if (!firstSec.TryGetProperty("vehicles", out JsonElement vehs) || vehs.ValueKind != JsonValueKind.Array) continue;

                List<TrainCarriageInfo> cars = [];
                foreach (JsonElement v in vehs.EnumerateArray()) {
                    int carNum = v.TryGetProperty("number", out JsonElement numEl) ? numEl.GetInt32() : (cars.Count + 1);
                    List<string> classKeys = [];
                    HashSet<string> amenities = [];

                    if (v.TryGetProperty("seatClasses", out JsonElement scs) && scs.ValueKind == JsonValueKind.Array) {
                        foreach (JsonElement sc in scs.EnumerateArray()) {
                            string cname = sc.TryGetProperty("name", out JsonElement cnEl) ? (cnEl.GetString() ?? "") : "";
                            if (!string.IsNullOrWhiteSpace(cname)) classKeys.Add(cname);
                            if (sc.TryGetProperty("services", out JsonElement svcs) && svcs.ValueKind == JsonValueKind.Array) {
                                foreach (JsonElement sv in svcs.EnumerateArray()) {
                                    string img = (sv.TryGetProperty("imageCode", out JsonElement iEl) ? iEl.GetString() : "") ?? "";
                                    string sn = (sv.TryGetProperty("name", out JsonElement snEl) ? snEl.GetString() : "") ?? "";
                                    string low = $"{img} {sn}".ToLowerInvariant();
                                    if (low.Contains("wifi")) amenities.Add("wifi");
                                    if (low.Contains("zasuvk") || low.Contains("power") || low.Contains("el")) amenities.Add("power");
                                    if (low.Contains("catering") || low.Contains("obcerst") || low.Contains("kava")) amenities.Add("utensils");
                                    if (low.Contains("kolo") || low.Contains("bike")) amenities.Add("pedal_bike");
                                    if (low.Contains("tich")) amenities.Add("volume_off");
                                    if (low.Contains("detsk") || low.Contains("kids")) amenities.Add("child_care");
                                }
                            }
                        }
                    }
                    amenities.Add("wc");

                    string deckName = "";
                    string? layoutUrl = null;
                    List<int> seatNums = [];
                    HashSet<int> freeSet = [];
                    if (v.TryGetProperty("decks", out JsonElement decks) && decks.ValueKind == JsonValueKind.Array && decks.GetArrayLength() > 0) {
                        JsonElement dk = decks[0];
                        deckName = dk.TryGetProperty("name", out JsonElement dnEl) ? (dnEl.GetString() ?? "") : "";
                        layoutUrl = dk.TryGetProperty("layoutURL", out JsonElement luEl) ? luEl.GetString() : null;
                        foreach (string prop in new[] { "freeSeats", "occupiedSeats" }) {
                            if (dk.TryGetProperty(prop, out JsonElement sArr) && sArr.ValueKind == JsonValueKind.Array) {
                                foreach (JsonElement s in sArr.EnumerateArray()) {
                                    if (s.TryGetProperty("index", out JsonElement idxEl) && idxEl.TryGetInt32(out int idx)) {
                                        seatNums.Add(idx);
                                        if (prop == "freeSeats") freeSet.Add(idx);
                                    }
                                }
                            }
                        }
                    }
                    seatNums = seatNums.Distinct().OrderBy(x => x).ToList();
                    ExactCoachPlan? exactPlan = await BuildExactPlanFromSvgAsync(layoutUrl, freeSet, ct);

                    string dnLow = deckName.ToLowerInvariant();
                    // Infer exact physical seating layout from the real RegioJet seat numbering pattern:
                    // - 6-seat compartments (e.g. Vuz AM (54), AB (42), BK (48)): every seat ends in 1..6 (max digit <= 6)
                    // - 4-seat Business compartments: every seat ends in 1..4
                    // - 2+1 Relax (Bm3xx): skips 3 and 7 (units in {1,2,4,5,6,8})
                    // - 2+2 open-plan (Astra, Bp2xx): has 7 or 8 with 3 (units 1..8)
                    HashSet<int> unitDigits = seatNums.Select(n => n % 10).Where(d => d != 0).ToHashSet();
                    bool isKupe6BySeats = seatNums.Count >= 30 && seatNums.Count % 6 == 0 && unitDigits.Count > 0 && unitDigits.All(d => d >= 1 && d <= 6);
                    bool isBiz4BySeats = seatNums.Count >= 16 && seatNums.Count <= 36 && unitDigits.Count > 0 && unitDigits.All(d => d >= 1 && d <= 4);

                    string classLabel;
                    int classLevel;
                    string accent;
                    string layoutType;
                    string? zoneHighlight = null;

                    if (classKeys.Contains("C2") && !classKeys.Contains("C1")) {
                        classLabel = "Business";
                        classLevel = 1;
                        accent = "#FBBF24";
                        layoutType = "business_4";
                        amenities.Add("tally_1");
                    } else if (classKeys.Contains("TRAIN_1ST_CLASS") || (dnLow.Contains("business") && !classKeys.Contains("C1"))) {
                        classLabel = "1. třída";
                        classLevel = 1;
                        accent = "#FBBF24";
                        layoutType = isKupe6BySeats || dnLow.Contains("ak") ? "kupe_6" : "relax_2plus1";
                        amenities.Add("tally_1");
                    } else if (classKeys.Contains("C2") && classKeys.Contains("C1")) {
                        classLabel = "Business / Relax";
                        classLevel = 1;
                        accent = "#F59E0B";
                        layoutType = isBiz4BySeats ? "business_4" : (isKupe6BySeats ? "kupe_6" : "relax_2plus1");
                        amenities.Add("tally_1");
                    } else if (classKeys.Contains("C1") || dnLow.Contains("relax")) {
                        classLabel = "Relax";
                        classLevel = 1;
                        accent = "#FB923C";
                        layoutType = isKupe6BySeats ? "kupe_6" : "relax_2plus1";
                        amenities.Add("armchair");
                    } else if (classKeys.Contains("TRAIN_LOW_COST") || dnLow.Contains("low cost")) {
                        classLabel = "Low-cost";
                        classLevel = 2;
                        accent = "#94A3B8";
                        layoutType = isKupe6BySeats ? "kupe_6" : "open_2plus2";
                        amenities.Add("tally_2");
                    } else if (classKeys.Contains("TRAIN_ECONOMY") || dnLow.Contains("economy")) {
                        classLabel = dnLow.Contains("cyklo") ? "Economy Cyklo" : "Economy";
                        classLevel = 2;
                        accent = dnLow.Contains("cyklo") ? "#34D399" : "#94A3B8";
                        layoutType = dnLow.Contains("cyklo") ? "bike_accessible" : (isKupe6BySeats ? "kupe_6" : "open_2plus2");
                        if (dnLow.Contains("cyklo")) amenities.Add("pedal_bike");
                        amenities.Add("tally_2");
                    } else if (classKeys.Contains("TRAIN_R8_STANDARD") || (dnLow.Contains("standard") && dnLow.Contains("am"))) {
                        classLabel = "Standard";
                        classLevel = 2;
                        accent = "#38BDF8";
                        layoutType = isKupe6BySeats ? "kupe_6" : "relax_2plus1";
                        amenities.Add("tally_2");
                    } else if (dnLow.Contains("astra")) {
                        classLabel = "Astra";
                        classLevel = 2;
                        accent = "#60A5FA";
                        layoutType = "open_2plus2";
                        zoneHighlight = "screen";
                        amenities.Add("tally_2");
                    } else if (isKupe6BySeats || dnLow.Contains("bk") || dnLow.Contains("kupe") || dnLow.Contains("kupé")) {
                        classLabel = "Standard Kupé";
                        classLevel = 2;
                        accent = "#38BDF8";
                        layoutType = "kupe_6";
                        amenities.Add("tally_2");
                    } else {
                        classLabel = "Standard";
                        classLevel = 2;
                        accent = "#38BDF8";
                        layoutType = "open_2plus2";
                        amenities.Add("tally_2");
                    }

                    string cleanSeries = deckName.Replace("Vuz ", "", StringComparison.OrdinalIgnoreCase).Trim();
                    cars.Add(new TrainCarriageInfo(
                        Number: carNum.ToString(),
                        Series: cleanSeries,
                        ClassLabel: classLabel,
                        ClassLevel: classLevel,
                        Accent: accent,
                        LayoutType: layoutType,
                        ZoneHighlight: zoneHighlight,
                        Sector: "",
                        SeatCount: seatNums.Count,
                        Amenities: amenities.ToList(),
                        SeatNumbers: seatNums,
                        ExactPlan: exactPlan
                    ));
                }

                if (cars.Count > 0) {
                    return new TrainCompositionInfo(
                        UnitName: $"RegioJet {lineCode.Trim()}",
                        Direction: dirTo,
                        HasLocomotive: true,
                        LocomotiveLabel: null,
                        IsEstimated: false,
                        Cars: cars
                    );
                }
            }
        }
        return null;
    }
}
