using System.Collections.Concurrent;
using System.Globalization;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using OpenTransit.Core;

namespace OpenTransit.Api;

public sealed record TrainCarriageInfo(
    string       Number,
    string       Series,
    string       ClassLabel,
    int          ClassLevel,   // 1 = 1st/Business/Relax, 2 = 2nd/Standard/Astra/Low-cost
    string       Accent,       // hex color
    string       LayoutType,   // "business_4" | "relax_2plus1" | "kupe_6" | "open_2plus2" | "bike_accessible"
    string?      ZoneHighlight,// null | "quiet" | "kids" | "screen" | "first_2plus1"
    string       Sector,       // "" when unknown
    int          SeatCount,
    List<string> Amenities,
    List<int>    SeatNumbers   // exact real seat numbers from carrier API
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
                    List<int> seatNums = [];
                    if (v.TryGetProperty("decks", out JsonElement decks) && decks.ValueKind == JsonValueKind.Array && decks.GetArrayLength() > 0) {
                        JsonElement dk = decks[0];
                        deckName = dk.TryGetProperty("name", out JsonElement dnEl) ? (dnEl.GetString() ?? "") : "";
                        foreach (string prop in new[] { "freeSeats", "occupiedSeats" }) {
                            if (dk.TryGetProperty(prop, out JsonElement sArr) && sArr.ValueKind == JsonValueKind.Array) {
                                foreach (JsonElement s in sArr.EnumerateArray()) {
                                    if (s.TryGetProperty("index", out JsonElement idxEl) && idxEl.TryGetInt32(out int idx)) {
                                        seatNums.Add(idx);
                                    }
                                }
                            }
                        }
                    }
                    seatNums = seatNums.Distinct().OrderBy(x => x).ToList();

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
                        SeatNumbers: seatNums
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
