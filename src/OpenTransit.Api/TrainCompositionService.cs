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
    int     Num,
    float   X,
    float   Y,
    float   W,
    float   H,
    bool    IsFree,
    string  Facing = "up", // "up" (facing front/top y=0) | "down" (facing rear/bottom y=vh)
    string? Label = null   // alphanumeric label e.g. "22A" for FlixBus; null falls back to Num
);

public sealed record ExactFacilityRect(
    string  Type,   // "wc" | "service" | "table" | "rack" | "quiet" | "kids" | "wheelchair" | "luggage_zone" | "door_step" | "class_business" | "class_relax"
    float   X,
    float   Y,
    float   W,
    float   H,
    string? Label = null
);

public sealed record ExactDividerLine(
    float X1,
    float Y1,
    float X2,
    float Y2,
    bool  Dashed
);

public sealed record ExactCoachPlan(
    float                    ViewW,
    float                    ViewH,
    List<ExactSeatPoint>     Seats,
    List<ExactFacilityRect>  Facilities,
    List<ExactDividerLine>   Dividers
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
    private static Dictionary<string, int>? _sr70ByStation;

    private static Dictionary<string, int> GetSr70Map() {
        if (_sr70ByStation is not null) return _sr70ByStation;
        var map = new Dictionary<string, int>(StringComparer.OrdinalIgnoreCase);
        try {
            string path = Path.Combine(AppContext.BaseDirectory, "cz_uic_stations.tsv");
            if (File.Exists(path)) {
                foreach (string line in File.ReadLines(path)) {
                    int tab = line.IndexOf('\t');
                    if (tab <= 0) continue;
                    if (!int.TryParse(line.AsSpan(0, tab), out int sr70)) continue;
                    string name = line[(tab + 1)..].Trim();
                    if (name.Length > 0) {
                        map.TryAdd(NormalizeCityKey(name), sr70);
                        string clean = NormalizeCityKey(Regex.Replace(name, @"\b(hl\.n\.|hlavní nádraží|nádr\.|nádraží|město|střed)\b", "", RegexOptions.IgnoreCase));
                        if (clean.Length >= 3) map.TryAdd(clean, sr70);
                    }
                }
            }
        } catch { /* non-fatal */ }
        _sr70ByStation = map;
        return map;
    }

    private static int? ResolveSr70(string? stopName) {
        if (string.IsNullOrWhiteSpace(stopName)) return null;
        var map = GetSr70Map();
        if (map.Count == 0) return null;
        string k1 = NormalizeCityKey(stopName);
        if (map.TryGetValue(k1, out int id)) return id;
        string noComma = NormalizeCityKey(stopName.Replace(",", " "));
        if (map.TryGetValue(noComma, out int id2)) return id2;
        string stripped = NormalizeCityKey(Regex.Replace(stopName, @"\b(hl\.n\.|hlavní nádraží|nádr\.|nádraží|město|střed)\b", "", RegexOptions.IgnoreCase));
        if (stripped.Length >= 3 && map.TryGetValue(stripped, out int id3)) return id3;
        return null;
    }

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
        bool isBus  = trip.RouteType == 3 || (trip.RouteType >= 700 && trip.RouteType <= 704);
        if (!isRail && !isBus) return null;

        string agency = (trip.AgencyName ?? "").Trim();
        string line   = (trip.RouteShortName ?? "").Trim();
        string num    = (trip.ShortName ?? "").Trim();
        string combined = $"{agency} {line} {num}".ToLowerInvariant();

        bool isRegioJet = combined.Contains("regiojet") || Regex.IsMatch(line, @"^RJ\b", RegexOptions.IgnoreCase);
        bool isFlixBus  = combined.Contains("flixbus") || combined.Contains("flixtrain") || agency.Contains("flix", StringComparison.OrdinalIgnoreCase);
        bool isCd = isRail && (combined.Contains("české dráhy") || combined.Contains("ceske drahy") || agency.Equals("ČD", StringComparison.OrdinalIgnoreCase) || combined.Contains("cd, a.s"));

        DateOnly today = DateOnly.FromDateTime(DateTime.Now);
        DateOnly targetDate = today;
        if (!string.IsNullOrWhiteSpace(dateIso) && DateOnly.TryParse(dateIso, out DateOnly parsedDate) && parsedDate >= today) {
            targetDate = parsedDate;
        }

        if (isRegioJet) {
            string? trainDigits = ExtractTrainNumber(num) ?? ExtractTrainNumber(line);
            if (!isBus && string.IsNullOrEmpty(trainDigits)) return null;

            string cacheKey = isBus
                ? $"rjbus:{NormalizeCityKey(firstStopName ?? "")}:{NormalizeCityKey(lastStopName ?? "")}:{firstDepTime}:{targetDate:yyyy-MM-dd}"
                : $"rj:{trainDigits}:{targetDate:yyyy-MM-dd}";
            if (Cache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
                return cached.Value;
            }

            TrainCompositionInfo? result = null;
            try {
                result = await FetchRegioJetLiveCompositionAsync(
                    trainDigits ?? "", isBus, firstStopName ?? "", lastStopName ?? trip.Headsign ?? "", firstDepTime, lastArrTime, targetDate, ct
                );
                if (result is null && targetDate == today) {
                    result = await FetchRegioJetLiveCompositionAsync(
                        trainDigits ?? "", isBus, firstStopName ?? "", lastStopName ?? trip.Headsign ?? "", firstDepTime, lastArrTime, today.AddDays(1), ct
                    );
                }
            } catch {
                result = null;
            }

            Cache[cacheKey] = (DateTime.UtcNow.AddMinutes(result is not null ? 30 : 5), result);
            return result;
        }

        if (isFlixBus) {
            string cacheKey = $"flix:{NormalizeCityKey(firstStopName ?? "")}:{NormalizeCityKey(lastStopName ?? "")}:{firstDepTime}:{targetDate:yyyy-MM-dd}";
            if (Cache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
                return cached.Value;
            }

            TrainCompositionInfo? result = null;
            try {
                string label = !string.IsNullOrWhiteSpace(line) ? line : "FlixBus";
                result = await FetchFlixBusLiveCompositionAsync(
                    label, firstStopName ?? "", lastStopName ?? trip.Headsign ?? "", firstDepTime, targetDate, ct
                );
                if (result is null && targetDate == today) {
                    result = await FetchFlixBusLiveCompositionAsync(
                        label, firstStopName ?? "", lastStopName ?? trip.Headsign ?? "", firstDepTime, today.AddDays(1), ct
                    );
                }
            } catch {
                result = null;
            }

            Cache[cacheKey] = (DateTime.UtcNow.AddMinutes(result is not null ? 20 : 5), result);
            return result;
        }

        if (isCd) {
            string? trainDigits = ExtractTrainNumber(num) ?? ExtractTrainNumber(line);
            if (string.IsNullOrEmpty(trainDigits)) return null;
            string cacheKey = $"cd:{trainDigits}:{targetDate:yyyy-MM-dd}";
            if (Cache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
                return cached.Value;
            }

            TrainCompositionInfo? result = null;
            try {
                result = await FetchCdLiveCompositionAsync(trainDigits, firstStopName, lastStopName ?? trip.Headsign, targetDate, ct);
            } catch {
                result = null;
            }
            Cache[cacheKey] = (DateTime.UtcNow.AddMinutes(result is not null ? 45 : 5), result);
            return result;
        }

        return null;
    }

    private static async Task<TrainCompositionInfo?> FetchCdLiveCompositionAsync(
        string   trainDigits,
        string?  firstStopName,
        string?  lastStopName,
        DateOnly date,
        CancellationToken ct
    ) {
        int? sr70 = ResolveSr70(firstStopName) ?? ResolveSr70(lastStopName);
        if (sr70 is null) return null;

        string paramJson = JsonSerializer.Serialize(new[] { new { TrainNum = trainDigits, SR70 = sr70.Value, Date = date.ToString("dd.MM.yyyy", CultureInfo.InvariantCulture) } });
        string url = $"https://razeniws.cdis.cz/apiws.svc/getTrains?trainParams={Uri.EscapeDataString(paramJson)}&lang=cs&client=cdweb&format=json";
        string raw = (await Http.GetStringAsync(url, ct)).Trim();
        if (raw.StartsWith('(')) raw = raw[1..];
        if (raw.EndsWith(");")) raw = raw[..^2];
        else if (raw.EndsWith(')')) raw = raw[..^1];

        using JsonDocument doc = JsonDocument.Parse(raw);
        if (!doc.RootElement.TryGetProperty("d", out JsonElement dEl) ||
            !dEl.TryGetProperty("Trains", out JsonElement trainsEl) ||
            trainsEl.ValueKind != JsonValueKind.Array || trainsEl.GetArrayLength() == 0) {
            return null;
        }

        JsonElement trainEl = trainsEl[0];
        if (!trainEl.TryGetProperty("Coachs", out JsonElement coachsEl) || coachsEl.ValueKind != JsonValueKind.Array || coachsEl.GetArrayLength() == 0) {
            return null;
        }

        bool hasLoco = false;
        string? locoLabel = null;
        List<TrainCarriageInfo> cars = [];

        foreach (JsonElement ch in coachsEl.EnumerateArray()) {
            string imgAlt = ch.TryGetProperty("ImgAlt", out var ia) ? (ia.GetString() ?? "") : "";
            string ctype  = ch.TryGetProperty("Type", out var ty) ? (ty.GetString() ?? "") : "";
            string? cnum  = ch.TryGetProperty("Num", out var nu) && nu.ValueKind == JsonValueKind.String ? nu.GetString() : null;
            bool noDetail = ch.TryGetProperty("NoDetail", out var nd) && nd.ValueKind == JsonValueKind.True;

            if (imgAlt.Contains("Lokomotiva", StringComparison.OrdinalIgnoreCase) || (noDetail && string.IsNullOrWhiteSpace(cnum))) {
                hasLoco = true;
                if (!string.IsNullOrWhiteSpace(ctype) && !ctype.StartsWith('#')) locoLabel = ctype;
                continue;
            }

            HashSet<string> amenities = [];
            bool is1st = imgAlt.Contains("1. tříd", StringComparison.OrdinalIgnoreCase);
            bool isBistro = imgAlt.Contains("Restaura", StringComparison.OrdinalIgnoreCase) || imgAlt.Contains("Bistro", StringComparison.OrdinalIgnoreCase);

            if (ch.TryGetProperty("Services", out JsonElement svcs) && svcs.ValueKind == JsonValueKind.Array) {
                foreach (JsonElement sv in svcs.EnumerateArray()) {
                    string img = (sv.TryGetProperty("Img", out var si) ? si.GetString() : "") ?? "";
                    switch (img.ToLowerInvariant()) {
                        case "1": is1st = true; amenities.Add("tally_1"); break;
                        case "2": amenities.Add("tally_2"); break;
                        case "wifi": case "wifi2": amenities.Add("wifi"); break;
                        case "zas": amenities.Add("power"); break;
                        case "tichy": amenities.Add("volume_off"); break;
                        case "deti": case "kino": amenities.Add("child_care"); break;
                        case "kolo": case "kolo_r": case "kolo_sr": amenities.Add("pedal_bike"); break;
                        case "inv": case "inv_p": case "inv_pl": amenities.Add("accessible"); break;
                        case "rest": case "bistro": isBistro = true; amenities.Add("utensils"); break;
                    }
                }
            }
            amenities.Add("wc");

            string classLabel = isBistro ? "Bistro / Restaurační" : (is1st ? "1. třída" : "2. třída");
            string accent = isBistro ? "#F59E0B" : (is1st ? "#FBBF24" : "#38BDF8");
            string layoutType = isBistro ? "bistro" : (imgAlt.Contains("kupé", StringComparison.OrdinalIgnoreCase) ? "kupe_6" : "open_2plus2");
            string? zoneHl = amenities.Contains("volume_off") ? "quiet" : (amenities.Contains("child_care") ? "kids" : null);

            cars.Add(new TrainCarriageInfo(
                Number: string.IsNullOrWhiteSpace(cnum) ? (cars.Count + 1).ToString() : cnum,
                Series: string.IsNullOrWhiteSpace(ctype) ? imgAlt : ctype,
                ClassLabel: classLabel,
                ClassLevel: isBistro ? 0 : (is1st ? 1 : 2),
                Accent: accent,
                LayoutType: layoutType,
                ZoneHighlight: zoneHl,
                Sector: "",
                SeatCount: 0,
                Amenities: amenities.ToList(),
                SeatNumbers: [],
                ExactPlan: null
            ));
        }

        if (cars.Count == 0) return null;
        return new TrainCompositionInfo(
            UnitName: $"ČD {trainDigits}",
            Direction: lastStopName ?? "",
            HasLocomotive: hasLoco,
            LocomotiveLabel: locoLabel,
            IsEstimated: false,
            Cars: cars
        );
    }

    private static readonly ConcurrentDictionary<string, string?> FlixCityIdCache = new(StringComparer.OrdinalIgnoreCase);

    private static string CleanFlixCityQuery(string stopName) {
        if (string.IsNullOrWhiteSpace(stopName)) return "";
        string s = stopName.Trim();
        int paren = s.IndexOf('(');
        if (paren > 1) s = s[..paren].Trim();
        int comma = s.IndexOf(',');
        if (comma > 1) s = s[..comma].Trim();
        s = Regex.Replace(s, @"\s+(?:hl\.?\s*n\.?|hl\.?\s*st\.?|hlavní nádraží|hlavná stanica|AS|ÚAN|AN|Hbf|central.*|bus station.*|train station.*|Busbahnhof.*|Flughafen|Airport)$", "", RegexOptions.IgnoreCase).Trim();
        return s;
    }

    private static async Task<string?> ResolveFlixCityIdAsync(string stopName, CancellationToken ct) {
        string q = CleanFlixCityQuery(stopName);
        if (string.IsNullOrWhiteSpace(q)) return null;
        if (FlixCityIdCache.TryGetValue(q, out string? cached)) return cached;
        try {
            string url = $"https://global.api.flixbus.com/search/autocomplete/cities?q={Uri.EscapeDataString(q)}&lang=cs&country=cz&flixbus_cities_only=false";
            string json = await Http.GetStringAsync(url, ct);
            using JsonDocument doc = JsonDocument.Parse(json);
            string? id = doc.RootElement.ValueKind == JsonValueKind.Array && doc.RootElement.GetArrayLength() > 0
                && doc.RootElement[0].TryGetProperty("id", out var idEl) && idEl.ValueKind == JsonValueKind.String
                ? idEl.GetString()
                : null;
            FlixCityIdCache[q] = id;
            return id;
        } catch {
            return null;
        }
    }

    private static async Task<TrainCompositionInfo?> FetchFlixBusLiveCompositionAsync(
        string lineLabel,
        string fromStopName,
        string toStopName,
        string? firstDepTime,
        DateOnly date,
        CancellationToken ct
    ) {
        var tFrom = ResolveFlixCityIdAsync(fromStopName, ct);
        var tTo   = ResolveFlixCityIdAsync(toStopName, ct);
        await Task.WhenAll(tFrom, tTo);
        string? fromCityId = await tFrom;
        string? toCityId   = await tTo;
        if (string.IsNullOrEmpty(fromCityId) || string.IsNullOrEmpty(toCityId)) return null;

        string flixDate = date.ToString("dd.MM.yyyy", CultureInfo.InvariantCulture);
        string searchUrl = $"https://global.api.flixbus.com/search/service/v4/search?from_city_id={Uri.EscapeDataString(fromCityId)}&to_city_id={Uri.EscapeDataString(toCityId)}&departure_date={Uri.EscapeDataString(flixDate)}&products=%7B%22adult%22%3A1%7D&currency=CZK&locale=cs&search_by=cities&include_after_midnight_rides=1";
        string searchJson = await Http.GetStringAsync(searchUrl, ct);
        using JsonDocument searchDoc = JsonDocument.Parse(searchJson);

        if (!searchDoc.RootElement.TryGetProperty("trips", out var tripsEl) || tripsEl.ValueKind != JsonValueKind.Array || tripsEl.GetArrayLength() == 0) return null;
        if (!tripsEl[0].TryGetProperty("results", out var resultsEl) || resultsEl.ValueKind != JsonValueKind.Object) return null;

        int targetMin = -1;
        if (!string.IsNullOrWhiteSpace(firstDepTime) && firstDepTime.Length >= 5
            && int.TryParse(firstDepTime.AsSpan(0, 2), out int th) && int.TryParse(firstDepTime.AsSpan(3, 2), out int tm)) {
            targetMin = th * 60 + tm;
        }

        string? bestRideId = null, bestFromSt = null, bestToSt = null;
        HashSet<string> amenities = ["wc"];
        int bestDiff = int.MaxValue;

        foreach (JsonProperty prop in resultsEl.EnumerateObject()) {
            JsonElement r = prop.Value;
            if (!r.TryGetProperty("legs", out var legsEl) || legsEl.ValueKind != JsonValueKind.Array || legsEl.GetArrayLength() == 0) continue;
            JsonElement leg = legsEl[0];
            string? rid = leg.TryGetProperty("ride_id", out var ridEl) ? ridEl.GetString() : null;
            string? fst = leg.TryGetProperty("departure", out var depObj) && depObj.TryGetProperty("station_id", out var fstEl) ? fstEl.GetString() : null;
            string? tst = leg.TryGetProperty("arrival", out var arrObj) && arrObj.TryGetProperty("station_id", out var tstEl) ? tstEl.GetString() : null;
            string depIso = depObj.ValueKind == JsonValueKind.Object && depObj.TryGetProperty("date", out var dEl) ? (dEl.GetString() ?? "") : "";
            if (string.IsNullOrEmpty(rid) || string.IsNullOrEmpty(fst) || string.IsNullOrEmpty(tst)) continue;

            int depMin = -1;
            int tIdx = depIso.IndexOf('T');
            if (tIdx >= 0 && tIdx + 6 <= depIso.Length
                && int.TryParse(depIso.AsSpan(tIdx + 1, 2), out int dh) && int.TryParse(depIso.AsSpan(tIdx + 4, 2), out int dm)) {
                depMin = dh * 60 + dm;
            }
            int diff = (targetMin >= 0 && depMin >= 0) ? Math.Abs(depMin - targetMin) : 0;
            if (diff > 720) diff = 1440 - diff;

            if (diff < bestDiff) {
                bestDiff = diff;
                bestRideId = rid;
                bestFromSt = fst;
                bestToSt = tst;
                amenities = ["wc"];
                if (leg.TryGetProperty("amenities", out var amEl) && amEl.ValueKind == JsonValueKind.Array) {
                    foreach (var a in amEl.EnumerateArray()) {
                        string av = (a.GetString() ?? "").ToUpperInvariant();
                        if (av.Contains("WIFI")) amenities.Add("wifi");
                        if (av.Contains("POWER") || av.Contains("SOCKET")) amenities.Add("power");
                    }
                }
                if (r.TryGetProperty("remaining", out var remEl) && remEl.ValueKind == JsonValueKind.Object
                    && remEl.TryGetProperty("bike_slots", out var bkEl) && bkEl.ValueKind == JsonValueKind.Number && bkEl.GetInt32() > 0) {
                    amenities.Add("pedal_bike");
                }
            }
        }

        if (string.IsNullOrEmpty(bestRideId) || (targetMin >= 0 && bestDiff > 45)) return null;

        string seatReqJson = JsonSerializer.Serialize(new {
            passengersWithoutSeats = new[] { new { type = "adult", gender = "UNKNOWN" } },
            passengers = new[] { new { type = "adult", gender = "UNKNOWN" } },
            companions = Array.Empty<object>(),
            query = new { limit = new { vehicles = 1 }, sort = new { vehicleAvailableCapacity = "DESC" } },
            currency = "CZK",
            legs = new[] { new { fromId = bestFromSt, toId = bestToSt, rideId = bestRideId } },
            fromId = bestFromSt,
            toId = bestToSt
        });
        using HttpRequestMessage seatReq = new(HttpMethod.Post, $"https://shop.flixbus.cz/ancillaries/proxy/seat-map/by-ride/{Uri.EscapeDataString(bestRideId)}") {
            Content = new StringContent(seatReqJson, Encoding.UTF8, "application/json")
        };
        using HttpResponseMessage seatResp = await Http.SendAsync(seatReq, ct);
        if (!seatResp.IsSuccessStatusCode) return null;
        string seatJson = await seatResp.Content.ReadAsStringAsync(ct);

        using JsonDocument seatDoc = JsonDocument.Parse(seatJson);
        if (!seatDoc.RootElement.TryGetProperty("vehicleLayout", out var vlEl)
            || !vlEl.TryGetProperty("result", out var resEl)
            || !resEl.TryGetProperty("vehicles", out var vehsEl)
            || vehsEl.ValueKind != JsonValueKind.Array || vehsEl.GetArrayLength() == 0) {
            return null;
        }
        if (!vehsEl[0].TryGetProperty("decks", out var decksEl) || decksEl.ValueKind != JsonValueKind.Array || decksEl.GetArrayLength() == 0) {
            return null;
        }

        const float unitScale = 10f;
        const float pad = 12f;
        int deckCount = decksEl.GetArrayLength();
        List<TrainCarriageInfo> cars = [];

        int deckIdx = 0;
        foreach (JsonElement dk in decksEl.EnumerateArray()) {
            deckIdx++;
            string dkLabel = dk.TryGetProperty("label", out var dlEl) ? (dlEl.GetString() ?? deckIdx.ToString()) : deckIdx.ToString();
            if (!dk.TryGetProperty("elements", out var elemsEl) || elemsEl.ValueKind != JsonValueKind.Object) continue;

            float maxX = 22f;
            float maxY = 48f;
            List<ExactSeatPoint> seatPoints = [];
            List<ExactFacilityRect> facilities = [];
            List<int> seatNums = [];

            if (elemsEl.TryGetProperty("others", out var othersEl) && othersEl.ValueKind == JsonValueKind.Array) {
                foreach (JsonElement o in othersEl.EnumerateArray()) {
                    string oType = (o.TryGetProperty("type", out var otEl) ? (otEl.GetString() ?? "") : "").ToLowerInvariant();
                    if (!o.TryGetProperty("dimensions", out var dimEl) || dimEl.ValueKind != JsonValueKind.Object) continue;
                    float ox = dimEl.TryGetProperty("x", out var xe) ? (float)xe.GetDouble() : 0f;
                    float oy = dimEl.TryGetProperty("y", out var ye) ? (float)ye.GetDouble() : 0f;
                    float ow = dimEl.TryGetProperty("w", out var we) ? (float)we.GetDouble() : 0f;
                    float oh = dimEl.TryGetProperty("h", out var he) ? (float)he.GetDouble() : 0f;
                    if (ox + ow > maxX) maxX = ox + ow;
                    if (oy + oh > maxY) maxY = oy + oh;
                    if (ow <= 0f || oh <= 0f) continue;

                    string? mapped = oType switch {
                        "toilet" => "wc",
                        "table" => "table",
                        "driver" => "service",
                        "left-stairs" or "right-stairs" => "rack",
                        "door" => "door_step",
                        _ => null
                    };
                    if (mapped is not null) {
                        facilities.Add(new ExactFacilityRect(
                            mapped,
                            MathF.Round(ox * unitScale + pad, 1),
                            MathF.Round(oy * unitScale + pad, 1),
                            MathF.Round(ow * unitScale, 1),
                            MathF.Round(oh * unitScale, 1)
                        ));
                    }
                }
            }

            if (elemsEl.TryGetProperty("seats", out var seatsEl) && seatsEl.ValueKind == JsonValueKind.Array) {
                int seq = 0;
                foreach (JsonElement s in seatsEl.EnumerateArray()) {
                    if (!s.TryGetProperty("dimensions", out var dimEl) || dimEl.ValueKind != JsonValueKind.Object) continue;
                    float sx = dimEl.TryGetProperty("x", out var xe) ? (float)xe.GetDouble() : 0f;
                    float sy = dimEl.TryGetProperty("y", out var ye) ? (float)ye.GetDouble() : 0f;
                    float sw = dimEl.TryGetProperty("w", out var we) ? (float)we.GetDouble() : 4f;
                    float sh = dimEl.TryGetProperty("h", out var he) ? (float)he.GetDouble() : 4f;
                    if (sx + sw > maxX) maxX = sx + sw;
                    if (sy + sh > maxY) maxY = sy + sh;

                    seq++;
                    string sLabel = s.TryGetProperty("label", out var lblEl) ? (lblEl.GetString() ?? seq.ToString()) : seq.ToString();
                    bool isFree = s.TryGetProperty("availability", out var avEl) && avEl.ValueKind == JsonValueKind.Object
                        && avEl.TryGetProperty("available", out var avBool) && avBool.ValueKind == JsonValueKind.True;
                    bool isRev = s.TryGetProperty("isReverse", out var revEl) && revEl.ValueKind == JsonValueKind.True;

                    seatNums.Add(seq);
                    seatPoints.Add(new ExactSeatPoint(
                        Num: seq,
                        X: MathF.Round(sx * unitScale + pad + 1.5f, 1),
                        Y: MathF.Round(sy * unitScale + pad + 1.5f, 1),
                        W: MathF.Round(MathF.Max(16f, sw * unitScale - 3f), 1),
                        H: MathF.Round(MathF.Max(16f, sh * unitScale - 3f), 1),
                        IsFree: isFree,
                        Facing: isRev ? "down" : "up",
                        Label: sLabel
                    ));
                }
            }

            if (seatPoints.Count == 0) continue;

            float viewW = MathF.Round(maxX * unitScale + pad * 2f, 1);
            float viewH = MathF.Round(maxY * unitScale + pad * 2f, 1);
            string deckTitle = deckCount > 1
                ? (dkLabel == "0" ? "Přízemí" : "Horní patro")
                : "FlixBus";

            cars.Add(new TrainCarriageInfo(
                Number: deckCount > 1 ? $"P{deckIdx}" : "Bus",
                Series: deckCount > 1 ? $"Dvoupatrový FlixBus ({deckTitle})" : "FlixBus",
                ClassLabel: deckTitle,
                ClassLevel: 2,
                Accent: "#73D700",
                LayoutType: "open_2plus2",
                ZoneHighlight: null,
                Sector: "",
                SeatCount: seatPoints.Count,
                Amenities: amenities.ToList(),
                SeatNumbers: seatNums,
                ExactPlan: new ExactCoachPlan(viewW, viewH, seatPoints, facilities, [])
            ));
        }

        if (cars.Count == 0) return null;
        return new TrainCompositionInfo(
            UnitName: lineLabel,
            Direction: toStopName,
            HasLocomotive: false,
            LocomotiveLabel: null,
            IsEstimated: false,
            Cars: cars
        );
    }

    private sealed record CachedSvgTemplate(
        float ViewW,
        float ViewH,
        List<(int Num, float X, float Y, float W, float H, string Facing)> Seats,
        List<ExactFacilityRect> Facilities,
        List<ExactDividerLine> Dividers
    );

    private readonly record struct Affine2D(float A, float B, float C, float D, float E, float F) {
        public static readonly Affine2D Identity = new(1f, 0f, 0f, 1f, 0f, 0f);
        public (float X, float Y) Apply(float x, float y) => (A * x + C * y + E, B * x + D * y + F);
        public Affine2D Multiply(Affine2D o) => new(
            A * o.A + C * o.B,
            B * o.A + D * o.B,
            A * o.C + C * o.D,
            B * o.C + D * o.D,
            A * o.E + C * o.F + E,
            B * o.E + D * o.F + F
        );
    }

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
            .Select(s => new ExactSeatPoint(s.Num, s.X, s.Y, s.W, s.H, freeSet.Contains(s.Num), s.Facing))
            .ToList();
        return new ExactCoachPlan(tmpl.ViewW, tmpl.ViewH, seats, tmpl.Facilities, tmpl.Dividers);
    }

    private static Affine2D ParseTransform(string? attr) {
        if (string.IsNullOrWhiteSpace(attr)) return Affine2D.Identity;
        Affine2D acc = Affine2D.Identity;
        foreach (Match m in Regex.Matches(attr, @"(matrix|translate|scale|rotate)\s*\(([^)]+)\)", RegexOptions.IgnoreCase)) {
            string fn = m.Groups[1].Value.ToLowerInvariant();
            float[] vals = Regex.Matches(m.Groups[2].Value, @"[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")
                .Select(n => float.TryParse(n.Value, NumberStyles.Float, CultureInfo.InvariantCulture, out float v) ? v : 0f)
                .ToArray();
            Affine2D next = Affine2D.Identity;
            if (fn == "matrix" && vals.Length >= 6) {
                next = new Affine2D(vals[0], vals[1], vals[2], vals[3], vals[4], vals[5]);
            } else if (fn == "translate" && vals.Length >= 1) {
                next = new Affine2D(1f, 0f, 0f, 1f, vals[0], vals.Length >= 2 ? vals[1] : 0f);
            } else if (fn == "scale" && vals.Length >= 1) {
                next = new Affine2D(vals[0], 0f, 0f, vals.Length >= 2 ? vals[1] : vals[0], 0f, 0f);
            } else if (fn == "rotate" && vals.Length >= 1) {
                float rad = vals[0] * MathF.PI / 180f;
                float cos = MathF.Cos(rad), sin = MathF.Sin(rad);
                next = new Affine2D(cos, sin, -sin, cos, 0f, 0f);
            }
            acc = acc.Multiply(next);
        }
        return acc;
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

        // Index all <symbol> and <defs> reusable elements by id
        Dictionary<string, XElement> symbols = new(StringComparer.OrdinalIgnoreCase);
        foreach (XElement sym in root.Descendants()) {
            if (sym.Name.LocalName == "symbol") {
                string? sid = sym.Attribute("id")?.Value;
                if (!string.IsNullOrWhiteSpace(sid)) symbols[sid] = sym;
            }
        }

        Dictionary<int, (float X, float Y, float W, float H)> seatBoxes = new();
        List<(float X, float Y, float W, float H, string Facing)> seatGraphics = [];
        List<ExactFacilityRect> facilities = [];
        List<ExactDividerLine> dividers = [];

        void Walk(XElement el, Affine2D curTransform, int depth) {
            if (depth > 10) return;
            string tag = el.Name.LocalName;
            if (tag is "symbol" or "defs" or "mask" or "clipPath" or "style" or "title" or "desc") return;

            Affine2D m = curTransform.Multiply(ParseTransform(el.Attribute("transform")?.Value));
            string id = el.Attribute("id")?.Value ?? "";

            // Expand <use xlink:href="#symId" x="..." y="..." width="..." height="..." transform="..."/>
            if (tag == "use") {
                string href = el.Attributes().FirstOrDefault(a => a.Name.LocalName == "href")?.Value ?? "";
                string symId = href.TrimStart('#');
                float ux = TryF(el, "x", out float vx) ? vx : 0f;
                float uy = TryF(el, "y", out float vy) ? vy : 0f;
                Affine2D um = m.Multiply(new Affine2D(1f, 0f, 0f, 1f, ux, uy));

                if (!string.IsNullOrEmpty(symId) && symbols.TryGetValue(symId, out XElement? symEl)) {
                    // Apply SVG <symbol viewBox> -> <use width/height> viewport transform
                    string? symVb = symEl.Attribute("viewBox")?.Value;
                    if (!string.IsNullOrWhiteSpace(symVb)) {
                        string[] sp = Regex.Split(symVb.Trim(), @"[\s,]+");
                        if (sp.Length == 4
                            && float.TryParse(sp[0], NumberStyles.Float, CultureInfo.InvariantCulture, out float svx)
                            && float.TryParse(sp[1], NumberStyles.Float, CultureInfo.InvariantCulture, out float svy)
                            && float.TryParse(sp[2], NumberStyles.Float, CultureInfo.InvariantCulture, out float svw)
                            && float.TryParse(sp[3], NumberStyles.Float, CultureInfo.InvariantCulture, out float svh)
                            && svw > 0f && svh > 0f) {
                            float uw = TryF(el, "width", out float uwv) && uwv > 0f ? uwv : svw;
                            float uh = TryF(el, "height", out float uhv) && uhv > 0f ? uhv : svh;
                            um = um
                                .Multiply(new Affine2D(uw / svw, 0f, 0f, uh / svh, 0f, 0f))
                                .Multiply(new Affine2D(1f, 0f, 0f, 1f, -svx, -svy));
                        }
                    }

                    string sLow = symId.ToLowerInvariant();
                    // Emit semantic zones/doors directly from known RegioJet symbol names
                    if (sLow.Contains("door-interior") && TryGetSubtreeBBox(symEl, um, out float dx, out float dy, out float dw, out float dh)) {
                        float midY = MathF.Round(dy + dh / 2f - vbY, 1);
                        AddUniqueDivider(dividers, new ExactDividerLine(MathF.Round(dx - vbX, 1), midY, MathF.Round(dx + dw - vbX, 1), midY, true));
                        return;
                    }
                    if (sLow == "steps" && TryGetSubtreeBBox(symEl, um, out float stx, out float sty, out float stw, out float sth)) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("door_step", MathF.Round(stx - vbX, 1), MathF.Round(sty - vbY, 1), MathF.Round(stw, 1), MathF.Round(sth, 1)));
                        return;
                    }
                    if (sLow.Contains("wheelchair") && TryGetSubtreeBBox(symEl, um, out float wx, out float wy, out float ww, out float wh)) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("wheelchair", MathF.Round(wx - vbX, 1), MathF.Round(wy - vbY, 1), MathF.Round(ww, 1), MathF.Round(wh, 1)));
                        return;
                    }
                    if (sLow.Contains("silence") && TryGetSubtreeBBox(symEl, um, out float qx, out float qy, out float qw, out float qh)) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("quiet", MathF.Round(qx - vbX, 1), MathF.Round(qy - vbY, 1), MathF.Round(qw, 1), MathF.Round(qh, 1)));
                    }
                    if (sLow.Contains("children") && TryGetSubtreeBBox(symEl, um, out float kx, out float ky, out float kw, out float kh)) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("kids", MathF.Round(kx - vbX, 1), MathF.Round(ky - vbY, 1), MathF.Round(kw, 1), MathF.Round(kh, 1)));
                    }
                    if (sLow.Contains("coupe-empty") && TryGetSubtreeBBox(symEl, um, out float lx, out float ly, out float lw, out float lh)) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("luggage_zone", MathF.Round(lx - vbX, 1), MathF.Round(ly - vbY, 1), MathF.Round(lw, 1), MathF.Round(lh, 1)));
                    }
                    if (sLow == "wc-empty" && TryGetSubtreeBBox(symEl, um, out float ex, out float ey, out float ew, out float eh)) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("service", MathF.Round(ex - vbX, 1), MathF.Round(ey - vbY, 1), MathF.Round(ew, 1), MathF.Round(eh, 1)));
                        return;
                    }
                    if (sLow.StartsWith("coupe-") && TryGetSubtreeBBox(symEl, um, out float cx, out float cy, out float cw, out float ch)) {
                        // Compartment divider walls: top & bottom horizontal walls + left corridor wall
                        float x0c = MathF.Round(cx - vbX, 1), x1c = MathF.Round(cx + cw - vbX, 1);
                        float y0c = MathF.Round(cy - vbY, 1), y1c = MathF.Round(cy + ch - vbY, 1);
                        AddUniqueDivider(dividers, new ExactDividerLine(x0c, y0c, x1c, y0c, false));
                        AddUniqueDivider(dividers, new ExactDividerLine(x0c, y1c, x1c, y1c, false));
                        AddUniqueDivider(dividers, new ExactDividerLine(x0c, y0c, x0c, y1c, false));
                    }
                    if (sLow is "seat-blue" or "seat-grey" or "seat-gray" or "seat-grey-business") {
                        if (TryGetSubtreeBBox(symEl, um, out float gx, out float gy, out float gw, out float gh)
                            && gw is >= 18f and <= 70f && gh is >= 18f and <= 70f) {
                            // In RegioJet seat symbols, the headrest/backrest bar sits at +Y in local coords.
                            // When um.D > 0, backrest is at bottom (+Y) -> passenger faces UP (front).
                            // When um.D < 0, backrest is at top (-Y) -> passenger faces DOWN (rear).
                            string facing = um.D >= 0f ? "up" : "down";
                            seatGraphics.Add((MathF.Round(gx - vbX, 1), MathF.Round(gy - vbY, 1), MathF.Round(gw, 1), MathF.Round(gh, 1), facing));
                        }
                        return;
                    }
                    if (sLow is "bumper" or "window" or "windows") {
                        return; // already handled by outer hull
                    }
                    foreach (XElement child in symEl.Elements()) {
                        Walk(child, um, depth + 1);
                    }
                }
                return;
            }

            // 1. Seats: <g id="s2"> or <path/circle/rect id="c2">
            Match sm = Regex.Match(id, @"^[sc](\d{1,3})$");
            if (sm.Success && int.TryParse(sm.Groups[1].Value, out int seatNum)) {
                XElement? shape = id.StartsWith('c')
                    ? el
                    : el.Descendants().FirstOrDefault(d =>
                        (d.Attribute("id")?.Value ?? "").Equals($"c{seatNum}", StringComparison.OrdinalIgnoreCase)
                        || d.Name.LocalName is "path" or "rect" or "circle" or "ellipse");
                if (shape is not null && TryGetElementBBox(shape, m, out float sx, out float sy, out float sw, out float sh)) {
                    if (sw is >= 8f and <= 60f && sh is >= 8f and <= 60f) {
                        seatBoxes[seatNum] = (MathF.Round(sx - vbX, 1), MathF.Round(sy - vbY, 1), MathF.Round(sw, 1), MathF.Round(sh, 1));
                    }
                }
                return;
            }

            // 2. Named interior doors (non-symbol SVGs like Bp1_ver_flipped_2)
            if (tag == "g" && id.StartsWith("door-interior", StringComparison.OrdinalIgnoreCase)) {
                if (TryGetSubtreeBBox(el, m, out float dx, out float dy, out float dw, out float dh)) {
                    float midY = MathF.Round(dy + dh / 2f - vbY, 1);
                    AddUniqueDivider(dividers, new ExactDividerLine(MathF.Round(dx - vbX, 1), midY, MathF.Round(dx + dw - vbX, 1), midY, true));
                }
                return;
            }

            // 3. Named WCs & racks
            if (tag == "g" && id.StartsWith("wc", StringComparison.OrdinalIgnoreCase)) {
                if (TryGetSubtreeBBox(el, m, out float fx, out float fy, out float fw, out float fh) && fw >= 20f && fh >= 20f) {
                    string ftype = id.Contains("empty", StringComparison.OrdinalIgnoreCase) ? "service" : "wc";
                    AddUniqueFacility(facilities, new ExactFacilityRect(ftype, MathF.Round(fx - vbX, 1), MathF.Round(fy - vbY, 1), MathF.Round(fw, 1), MathF.Round(fh, 1)));
                }
                return;
            }
            if (tag == "g" && id.StartsWith("rack", StringComparison.OrdinalIgnoreCase)) {
                if (TryGetSubtreeBBox(el, m, out float fx, out float fy, out float fw, out float fh) && fw >= 18f && fh >= 18f) {
                    AddUniqueFacility(facilities, new ExactFacilityRect("rack", MathF.Round(fx - vbX, 1), MathF.Round(fy - vbY, 1), MathF.Round(fw, 1), MathF.Round(fh, 1)));
                }
                return;
            }

            // 4. Colored shapes: tables, WCs, dark-navy service rooms, quiet/kids zones, compartment divider lines
            if (tag is "path" or "rect" or "polygon" or "polyline" or "line") {
                string fill = (el.Attribute("fill")?.Value ?? "").Trim().ToUpperInvariant();
                string stroke = (el.Attribute("stroke")?.Value ?? "").Trim().ToUpperInvariant();
                if (fill is "#B07F48" or "#B17F4A" or "#A87943" or "#C49A6C" or "#B08048" or "#B57E45") {
                    if (TryGetElementBBox(el, m, out float fx, out float fy, out float fw, out float fh) && fw >= 6f && fh >= 6f && fw <= 150f && fh <= 80f) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("table", MathF.Round(fx - vbX, 1), MathF.Round(fy - vbY, 1), MathF.Round(fw, 1), MathF.Round(fh, 1)));
                    }
                    return;
                }
                if (fill == "#849BB7") {
                    if (TryGetElementBBox(el, m, out float fx, out float fy, out float fw, out float fh) && fw >= 22f && fh >= 22f) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("wc", MathF.Round(fx - vbX, 1), MathF.Round(fy - vbY, 1), MathF.Round(fw, 1), MathF.Round(fh, 1)));
                    }
                    return;
                }
                if (fill is "#1E3D69" or "#1E3E6A" or "#192945" or "#1D2F53" or "#19325A" or "#1B2E4E") {
                    if (TryGetElementBBox(el, m, out float fx, out float fy, out float fw, out float fh) && fw >= 18f && fh >= 18f && fw <= 140f && fh <= 160f) {
                        AddUniqueFacility(facilities, new ExactFacilityRect("service", MathF.Round(fx - vbX, 1), MathF.Round(fy - vbY, 1), MathF.Round(fw, 1), MathF.Round(fh, 1)));
                    }
                    return;
                }
                // Horizontal/vertical divider walls in flat SVGs
                if ((tag == "line" || stroke is "#4F4E4D" or "#4F4E4E" or "#656565" or "#333333")
                    && TryGetElementBBox(el, m, out float lx, out float ly, out float lw, out float lh)) {
                    float nx = lx - vbX, ny = ly - vbY;
                    if (ny > 55f && ny < vbH - 55f) {
                        bool isDashed = !string.IsNullOrWhiteSpace(el.Attribute("stroke-dasharray")?.Value);
                        float minSpan = isDashed ? 22f : 45f;
                        if (lw >= minSpan && lh <= 3.5f) {
                            AddUniqueDivider(dividers, new ExactDividerLine(MathF.Round(nx, 1), MathF.Round(ny + lh / 2f, 1), MathF.Round(nx + lw, 1), MathF.Round(ny + lh / 2f, 1), isDashed));
                        } else if (lh >= 45f && lw <= 3.5f && nx > 18f && nx < vbW - 18f) {
                            AddUniqueDivider(dividers, new ExactDividerLine(MathF.Round(nx + lw / 2f, 1), MathF.Round(ny, 1), MathF.Round(nx + lw / 2f, 1), MathF.Round(ny + lh, 1), isDashed));
                        }
                    }
                }
                return;
            }

            foreach (XElement child in el.Elements()) {
                Walk(child, m, depth + 1);
            }
        }

        Walk(root, Affine2D.Identity, 0);

        if (seatBoxes.Count == 0) return null;

        // Upgrade tiny clickable seat badges (c{num} circles) to full rectangular seat graphic boxes + exact orientation
        var usedGraphics = new HashSet<int>();
        var tables = facilities.Where(f => f.Type == "table").ToList();
        var orderedSeats = new List<(int Num, float X, float Y, float W, float H, string Facing)>(seatBoxes.Count);

        foreach (var kv in seatBoxes.OrderBy(k => k.Key)) {
            int num = kv.Key;
            var (sx, sy, sw, sh) = kv.Value;
            float scx = sx + sw / 2f;
            float scy = sy + sh / 2f;

            int bestG = -1;
            float bestDist = 34f;
            for (int gi = 0; gi < seatGraphics.Count; gi++) {
                if (usedGraphics.Contains(gi)) continue;
                var g = seatGraphics[gi];
                float gcx = g.X + g.W / 2f;
                float gcy = g.Y + g.H / 2f;
                float dx = scx - gcx, dy = scy - gcy;
                float d = MathF.Sqrt(dx * dx + dy * dy);
                if (d < bestDist) {
                    bestDist = d;
                    bestG = gi;
                }
            }

            if (bestG >= 0) {
                usedGraphics.Add(bestG);
                var g = seatGraphics[bestG];
                // Subtle 1.5px inset so adjacent full-width seats have a crisp visual seam
                float inset = 1.5f;
                float fw = MathF.Max(14f, g.W - inset * 2f);
                float fh = MathF.Max(14f, g.H - inset * 2f);
                orderedSeats.Add((num, MathF.Round(g.X + inset, 1), MathF.Round(g.Y + inset, 1), MathF.Round(fw, 1), MathF.Round(fh, 1), g.Facing));
            } else {
                // Non-symbol flat SVGs (e.g. Relax Bm3xx): infer orientation from nearest table
                string facing = "up";
                float nearestTableDist = 48f;
                foreach (var t in tables) {
                    bool xOverlap = (sx + sw) > t.X - 6f && sx < (t.X + t.W + 6f);
                    if (!xOverlap) continue;
                    float tcy = t.Y + t.H / 2f;
                    float dy = MathF.Abs(scy - tcy);
                    if (dy < nearestTableDist) {
                        nearestTableDist = dy;
                        facing = scy > tcy ? "up" : "down";
                    }
                }
                orderedSeats.Add((num, sx, sy, sw, sh, facing));
            }
        }

        return new CachedSvgTemplate(MathF.Round(vbW, 1), MathF.Round(vbH, 1), orderedSeats, facilities, dividers);
    }

    private static void AddUniqueFacility(List<ExactFacilityRect> list, ExactFacilityRect item) {
        foreach (var ex in list) {
            if (ex.Type == item.Type && MathF.Abs(ex.X - item.X) < 5f && MathF.Abs(ex.Y - item.Y) < 5f) return;
        }
        list.Add(item);
    }

    private static void AddUniqueDivider(List<ExactDividerLine> list, ExactDividerLine item) {
        foreach (var ex in list) {
            if (MathF.Abs(ex.X1 - item.X1) < 4f && MathF.Abs(ex.Y1 - item.Y1) < 4f && MathF.Abs(ex.X2 - item.X2) < 4f && MathF.Abs(ex.Y2 - item.Y2) < 4f) return;
        }
        list.Add(item);
    }

    private static bool TryGetSubtreeBBox(XElement group, Affine2D m, out float x, out float y, out float w, out float h) {
        float minX = float.MaxValue, minY = float.MaxValue, maxX = float.MinValue, maxY = float.MinValue;
        bool any = false;
        void Scan(XElement node, Affine2D cur) {
            Affine2D nm = cur.Multiply(ParseTransform(node.Attribute("transform")?.Value));
            if (node.Name.LocalName is "path" or "rect" or "circle" or "ellipse" or "polygon" or "polyline" or "line") {
                if (TryGetElementBBox(node, nm, out float ex, out float ey, out float ew, out float eh)) {
                    minX = MathF.Min(minX, ex); minY = MathF.Min(minY, ey);
                    maxX = MathF.Max(maxX, ex + ew); maxY = MathF.Max(maxY, ey + eh);
                    any = true;
                }
            }
            foreach (XElement ch in node.Elements()) Scan(ch, nm);
        }
        Scan(group, m);
        if (!any) { x = y = w = h = 0; return false; }
        x = minX; y = minY; w = maxX - minX; h = maxY - minY;
        return w >= 0f && h >= 0f && (w > 0f || h > 0f);
    }

    private static bool TryGetElementBBox(XElement el, Affine2D m, out float x, out float y, out float w, out float h) {
        x = y = w = h = 0f;
        string tag = el.Name.LocalName;
        float lx, ly, lw, lh;
        if (tag == "rect") {
            if (!TryF(el, "x", out lx)) lx = 0f;
            if (!TryF(el, "y", out ly)) ly = 0f;
            if (!TryF(el, "width", out lw) || !TryF(el, "height", out lh) || lw <= 0f || lh <= 0f) return false;
        } else if (tag == "circle") {
            if (!TryF(el, "cx", out float cx) || !TryF(el, "cy", out float cy) || !TryF(el, "r", out float r) || r <= 0f) return false;
            lx = cx - r; ly = cy - r; lw = r * 2f; lh = r * 2f;
        } else if (tag == "ellipse") {
            if (!TryF(el, "cx", out float cx) || !TryF(el, "cy", out float cy) || !TryF(el, "rx", out float rx) || !TryF(el, "ry", out float ry) || rx <= 0f || ry <= 0f) return false;
            lx = cx - rx; ly = cy - ry; lw = rx * 2f; lh = ry * 2f;
        } else if (tag == "line") {
            if (!TryF(el, "x1", out float x1) || !TryF(el, "y1", out float y1) || !TryF(el, "x2", out float x2) || !TryF(el, "y2", out float y2)) return false;
            var (tx1, ty1) = m.Apply(x1, y1);
            var (tx2, ty2) = m.Apply(x2, y2);
            x = MathF.Min(tx1, tx2); y = MathF.Min(ty1, ty2);
            w = MathF.Max(MathF.Abs(tx2 - tx1), 1f); h = MathF.Max(MathF.Abs(ty2 - ty1), 1f);
            return true;
        } else if (tag is "polygon" or "polyline") {
            string pts = el.Attribute("points")?.Value ?? "";
            float[] nums = Regex.Matches(pts, @"[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")
                .Select(n => float.TryParse(n.Value, NumberStyles.Float, CultureInfo.InvariantCulture, out float v) ? v : 0f)
                .ToArray();
            if (nums.Length < 4) return false;
            float minX = float.MaxValue, minY = float.MaxValue, maxX = float.MinValue, maxY = float.MinValue;
            for (int k = 0; k + 1 < nums.Length; k += 2) {
                var (tx, ty) = m.Apply(nums[k], nums[k + 1]);
                minX = MathF.Min(minX, tx); minY = MathF.Min(minY, ty);
                maxX = MathF.Max(maxX, tx); maxY = MathF.Max(maxY, ty);
            }
            x = minX; y = minY; w = maxX - minX; h = maxY - minY;
            return w >= 0f && h >= 0f && (w > 0f || h > 0f);
        } else if (tag == "path") {
            string d = el.Attribute("d")?.Value ?? "";
            if (string.IsNullOrWhiteSpace(d) || !TryComputePathBBox(d, out lx, out ly, out lw, out lh)) return false;
        } else {
            return false;
        }

        var (p1x, p1y) = m.Apply(lx, ly);
        var (p2x, p2y) = m.Apply(lx + lw, ly);
        var (p3x, p3y) = m.Apply(lx, ly + lh);
        var (p4x, p4y) = m.Apply(lx + lw, ly + lh);
        float fMinX = MathF.Min(MathF.Min(p1x, p2x), MathF.Min(p3x, p4x));
        float fMinY = MathF.Min(MathF.Min(p1y, p2y), MathF.Min(p3y, p4y));
        float fMaxX = MathF.Max(MathF.Max(p1x, p2x), MathF.Max(p3x, p4x));
        float fMaxY = MathF.Max(MathF.Max(p1y, p2y), MathF.Max(p3y, p4y));
        x = fMinX; y = fMinY; w = fMaxX - fMinX; h = fMaxY - fMinY;
        return w >= 0f && h >= 0f && (w > 0f || h > 0f);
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
        return w >= 0f && h >= 0f && (w > 0f || h > 0f);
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
        bool isBus,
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

        string expectedVehType = isBus ? "BUS" : "TRAIN";
        List<(string RouteId, long DepSt, long ArrSt, string FirstClassKey, int Score)> candidates = [];
        HashSet<string> seenIds = new(StringComparer.Ordinal);
        foreach (JsonElement r in routesEl.EnumerateArray()) {
            bool matchesType = false;
            if (r.TryGetProperty("vehicleTypes", out JsonElement vt) && vt.ValueKind == JsonValueKind.Array) {
                foreach (JsonElement v in vt.EnumerateArray()) {
                    if (string.Equals(v.GetString(), expectedVehType, StringComparison.OrdinalIgnoreCase)) matchesType = true;
                }
            }
            if (!matchesType) continue;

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
                if (!isBus && !lineCode.Contains(trainDigits, StringComparison.Ordinal)) continue;
                if (isBus && cand.Score > 25) continue;

                long secId = sec.GetProperty("id").GetInt64();
                long secDep = sec.GetProperty("departureStationId").GetInt64();
                long secArr = sec.GetProperty("arrivalStationId").GetInt64();
                string dirTo = sec.TryGetProperty("line", out JsonElement l2) && l2.TryGetProperty("to", out JsonElement toEl)
                    ? (toEl.GetString() ?? toStopName)
                    : toStopName;

                List<string> allClassKeys = [];
                if (detDoc.RootElement.TryGetProperty("priceClasses", out JsonElement detPcs) && detPcs.ValueKind == JsonValueKind.Array) {
                    foreach (JsonElement pc in detPcs.EnumerateArray()) {
                        string? k = pc.TryGetProperty("seatClassKey", out JsonElement kEl) ? kEl.GetString() : null;
                        if (!string.IsNullOrWhiteSpace(k) && !allClassKeys.Contains(k)) allClassKeys.Add(k);
                    }
                }
                if (allClassKeys.Count == 0) allClassKeys.Add(cand.FirstClassKey);

                // Query freeSeats in parallel across all seatClasses so EVERY car gets true live free/occupied status
                Task<(string ScKey, string? Json)>[] fsTasks = allClassKeys.Select(async scKey => {
                    try {
                        string payload = JsonSerializer.Serialize(new {
                            sections = new[] { new { sectionId = secId, fromStationId = secDep, toStationId = secArr } },
                            seatClass = scKey,
                            tariffs = new[] { "REGULAR" }
                        });
                        using HttpRequestMessage req = new(HttpMethod.Post, "https://brn-ybus-pubapi.sa.cz/restapi/routes/freeSeats") {
                            Content = new StringContent(payload, Encoding.UTF8, "application/json")
                        };
                        using HttpResponseMessage resp = await Http.SendAsync(req, ct);
                        return (scKey, resp.IsSuccessStatusCode ? await resp.Content.ReadAsStringAsync(ct) : null);
                    } catch { return (scKey, (string?)null); }
                }).ToArray();
                (string ScKey, string? Json)[] fsResults = await Task.WhenAll(fsTasks);
                string? primaryFsJson = fsResults.Select(x => x.Json).FirstOrDefault(j => !string.IsNullOrWhiteSpace(j));
                if (primaryFsJson is null) continue;

                // Merge free seat indices per car number across all seatClasses & track which class owns each free seat
                Dictionary<int, HashSet<int>> mergedFreeByCar = new();
                Dictionary<int, Dictionary<int, string>> seatClassByCar = new();
                foreach (var (scKey, fj) in fsResults) {
                    if (string.IsNullOrWhiteSpace(fj)) continue;
                    try {
                        using JsonDocument fdoc = JsonDocument.Parse(fj);
                        if (fdoc.RootElement.ValueKind != JsonValueKind.Array || fdoc.RootElement.GetArrayLength() == 0) continue;
                        if (!fdoc.RootElement[0].TryGetProperty("vehicles", out JsonElement fvehs) || fvehs.ValueKind != JsonValueKind.Array) continue;
                        foreach (JsonElement fv in fvehs.EnumerateArray()) {
                            int cnum = fv.TryGetProperty("number", out JsonElement ne) ? ne.GetInt32() : -1;
                            if (cnum < 0) continue;
                            if (!mergedFreeByCar.TryGetValue(cnum, out HashSet<int>? set)) {
                                set = [];
                                mergedFreeByCar[cnum] = set;
                            }
                            if (!seatClassByCar.TryGetValue(cnum, out Dictionary<int, string>? scMap)) {
                                scMap = new();
                                seatClassByCar[cnum] = scMap;
                            }
                            if (fv.TryGetProperty("decks", out JsonElement fdks) && fdks.ValueKind == JsonValueKind.Array && fdks.GetArrayLength() > 0) {
                                if (fdks[0].TryGetProperty("freeSeats", out JsonElement fsArr) && fsArr.ValueKind == JsonValueKind.Array) {
                                    foreach (JsonElement fsItem in fsArr.EnumerateArray()) {
                                        if (fsItem.TryGetProperty("index", out JsonElement ie) && ie.TryGetInt32(out int sidx)) {
                                            set.Add(sidx);
                                            scMap[sidx] = scKey;
                                        }
                                    }
                                }
                            }
                        }
                    } catch { }
                }

                using JsonDocument fsDoc = JsonDocument.Parse(primaryFsJson);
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

                    // Multi-deck support for RegioJet buses (e.g. Setra Přízemí + Patro)
                    if (isBus && v.TryGetProperty("decks", out JsonElement busDecks) && busDecks.ValueKind == JsonValueKind.Array && busDecks.GetArrayLength() > 0) {
                        int dIdx = 0;
                        foreach (JsonElement dk in busDecks.EnumerateArray()) {
                            dIdx++;
                            string dName = dk.TryGetProperty("name", out JsonElement dnEl2) ? (dnEl2.GetString() ?? "") : "";
                            string? dUrl = dk.TryGetProperty("layoutURL", out JsonElement luEl2) ? luEl2.GetString() : null;
                            List<int> dSeats = [];
                            HashSet<int> dFree = [];
                            foreach (string prop in new[] { "freeSeats", "occupiedSeats" }) {
                                if (dk.TryGetProperty(prop, out JsonElement sArr) && sArr.ValueKind == JsonValueKind.Array) {
                                    foreach (JsonElement s in sArr.EnumerateArray()) {
                                        if (s.TryGetProperty("index", out JsonElement idxEl) && idxEl.TryGetInt32(out int idx)) {
                                            dSeats.Add(idx);
                                            if (prop == "freeSeats") dFree.Add(idx);
                                        }
                                    }
                                }
                            }
                            dSeats = dSeats.Distinct().OrderBy(x => x).ToList();
                            ExactCoachPlan? dPlan = await BuildExactPlanFromSvgAsync(dUrl, dFree, ct);
                            string deckLabel = busDecks.GetArrayLength() > 1
                                ? (dIdx == 1 ? "Přízemí" : "Patro")
                                : (string.IsNullOrWhiteSpace(dName) ? "Autobus" : dName);
                            cars.Add(new TrainCarriageInfo(
                                Number: dIdx.ToString(),
                                Series: string.IsNullOrWhiteSpace(dName) ? "RegioJet Bus" : dName,
                                ClassLabel: deckLabel,
                                ClassLevel: 2,
                                Accent: "#FACC15",
                                LayoutType: "open_2plus2",
                                ZoneHighlight: null,
                                Sector: "",
                                SeatCount: dPlan?.Seats.Count ?? dSeats.Count,
                                Amenities: amenities.ToList(),
                                SeatNumbers: dSeats,
                                ExactPlan: dPlan
                            ));
                        }
                        continue;
                    }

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
                    if (mergedFreeByCar.TryGetValue(carNum, out HashSet<int>? allFree)) freeSet = allFree;
                    ExactCoachPlan? exactPlan = await BuildExactPlanFromSvgAsync(layoutUrl, freeSet, ct);

                    string dnLow = deckName.ToLowerInvariant();
                    // Visually divide combo Business / Relax (A 48) coaches along their real interior SVG divider
                    bool isTrueBizRelax = classKeys.Contains("C2") && classKeys.Contains("C1");
                    bool isComboA48 = isTrueBizRelax || ((classKeys.Contains("TRAIN_1ST_CLASS") || dnLow.Contains("business")) && dnLow.Contains("a (48)"));
                    if (exactPlan is not null && isComboA48 && exactPlan.Seats.Count >= 16) {
                        var midDiv = exactPlan.Dividers
                            .Where(dv => MathF.Abs(dv.Y1 - dv.Y2) < 6f
                                      && MathF.Abs(dv.X2 - dv.X1) > exactPlan.ViewW * 0.45f
                                      && dv.Y1 > exactPlan.ViewH * 0.25f
                                      && dv.Y1 < exactPlan.ViewH * 0.75f)
                            .OrderBy(dv => MathF.Abs(((dv.Y1 + dv.Y2) / 2f) - exactPlan.ViewH * 0.5f))
                            .FirstOrDefault();
                        if (midDiv is not null) {
                            float splitY = (midDiv.Y1 + midDiv.Y2) / 2f;
                            var topSeats = exactPlan.Seats.Where(s => s.Y + s.H / 2f < splitY).ToList();
                            var botSeats = exactPlan.Seats.Where(s => s.Y + s.H / 2f >= splitY).ToList();
                            if (topSeats.Count >= 4 && botSeats.Count >= 4) {
                                seatClassByCar.TryGetValue(carNum, out Dictionary<int, string>? scMap);
                                int topBizVotes = scMap is null ? 0 : topSeats.Count(s => scMap.TryGetValue(s.Num, out string? k) && k == "C2");
                                int botBizVotes = scMap is null ? 0 : botSeats.Count(s => scMap.TryGetValue(s.Num, out string? k) && k == "C2");
                                bool topIsBiz = topBizVotes != botBizVotes
                                    ? topBizVotes > botBizVotes
                                    : topSeats.Average(s => s.Num) < botSeats.Average(s => s.Num);

                                float topY1 = MathF.Max(14f, topSeats.Min(s => s.Y) - 6f);
                                float topY2 = splitY - 2f;
                                float botY1 = splitY + 2f;
                                float botY2 = MathF.Min(exactPlan.ViewH - 14f, botSeats.Max(s => s.Y + s.H) + 6f);
                                float secX = 12f;
                                float secW = MathF.Max(40f, exactPlan.ViewW - 24f);

                                string bizLbl = isTrueBizRelax ? "BUSINESS" : "BUSINESS KUPÉ";
                                string relLbl = isTrueBizRelax ? "RELAX" : "RELAX VELKOPROSTOR";

                                List<ExactFacilityRect> updatedFacs = [
                                    new ExactFacilityRect(
                                        topIsBiz ? "class_business" : "class_relax",
                                        secX, topY1, secW, MathF.Max(10f, topY2 - topY1),
                                        topIsBiz ? bizLbl : relLbl
                                    ),
                                    new ExactFacilityRect(
                                        topIsBiz ? "class_relax" : "class_business",
                                        secX, botY1, secW, MathF.Max(10f, botY2 - botY1),
                                        topIsBiz ? relLbl : bizLbl
                                    ),
                                    ..exactPlan.Facilities
                                ];
                                exactPlan = exactPlan with { Facilities = updatedFacs };
                            }
                        }
                    }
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
                        UnitName: isBus ? "RegioJet Bus" : $"RegioJet {lineCode.Trim()}",
                        Direction: dirTo,
                        HasLocomotive: !isBus,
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
