using System.Collections.Concurrent;
using System.Globalization;
using System.Text;
using System.Text.Json;
using OpenTransit.Core;

namespace OpenTransit.Api;

public sealed record NavPlaceResult(
    string  Name,
    string  Subtitle,
    double  Lat,
    double  Lon,
    string  Type,       // "stop", "address", "street", "poi"
    uint?   StopIndex
);

public sealed record PublicToiletItem(
    long    Id,
    string  Name,
    double  Lat,
    double  Lon,
    int     DistanceMeters,
    string? Fee,           // "free", "paid", null
    string? Charge,
    string? Wheelchair,    // "yes", "limited", "no", null
    string? OpeningHours,
    bool    ChangingTable,
    string? Operator,
    string  Source = "osm",      // "osm", "osm_place", "community"
    string? CommunityId = null,
    int     Confirms = 0,
    int     GoneVotes = 0
);

public sealed record NavManeuverStep(
    string Instruction,
    string ManeuverType,   // "depart", "arrive", "left", "right", "slight-left", "slight-right", "sharp-left", "sharp-right", "uturn", "straight", "roundabout"
    string StreetName,
    int    DistanceMeters,
    int    DurationSeconds,
    double Lat,
    double Lon
);

public sealed record NavTransitStopPoint(
    string  Name,
    double  Lat,
    double  Lon,
    string? Time
);

public sealed record NavSegment(
    string                     Kind,            // "walk", "bike", "transit"
    string                     Title,
    string?                    Subtitle,
    int                        DistanceMeters,
    int                        DurationSeconds,
    List<double[]>             Coordinates,     // [lat, lon]
    List<NavManeuverStep>      Steps,
    // Transit-specific
    string?                    LineName,
    string?                    Mode,            // "train", "metro", "tram", "bus", "other"
    string?                    Headsign,
    string?                    FromStop,
    string?                    ToStop,
    string?                    DepartureTime,
    string?                    ArrivalTime,
    string?                    Platform,
    int?                       StopCount,
    List<NavTransitStopPoint>? IntermediateStops,
    // Shared mobility (Nextbike / GBFS)
    string?                    MobilityProvider,
    string?                    PickupStation,
    string?                    DropoffStation,
    int?                       BikesAvailable
);

public sealed record NavPlanResponse(
    string           Mode,             // "transit", "walk", "bike"
    int              TotalDistanceMeters,
    int              TotalDurationSeconds,
    string           DepartureTime,
    string           ArrivalTime,
    string           Summary,
    List<NavSegment> Segments
);

public sealed class NavigationService(IHttpClientFactory httpFactory) {
    private sealed record CacheEntry<T>(T Value, DateTime ExpiresUtc);

    private readonly ConcurrentDictionary<string, CacheEntry<List<NavPlaceResult>>> _geocodeCache = new();
    private readonly ConcurrentDictionary<string, CacheEntry<List<PublicToiletItem>>> _toiletCache = new();
    private readonly ConcurrentDictionary<string, CacheEntry<(int Dist, int Dur, List<double[]> Coords, List<NavManeuverStep> Steps, bool Routed)>> _routeCache = new();
    private readonly SemaphoreSlim _overpassGate = new(1, 1);

    private static readonly string[] OverpassEndpoints = [
        "https://overpass.openstreetmap.fr/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    ];

    public async Task<List<NavPlaceResult>> SearchPlacesAsync(
        string          query,
        double?         biasLat,
        double?         biasLon,
        StopSearchIndex stopIndex,
        CancellationToken ct
    ) {
        string q = query.Trim();
        if (q.Length < 2) return [];

        string cacheKey = $"{q.ToLowerInvariant()}|{(biasLat.HasValue ? Math.Round(biasLat.Value, 2) : 0)}|{(biasLon.HasValue ? Math.Round(biasLon.Value, 2) : 0)}";
        if (_geocodeCache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
            return cached.Value;
        }

        List<NavPlaceResult> results = [];
        HashSet<string> seen = new(StringComparer.OrdinalIgnoreCase);

        // 1. Local OpenTransit stops (instant)
        try {
            var localStops = stopIndex.Search(q, 5);
            foreach (var st in localStops) {
                if (st.Latitude == 0 && st.Longitude == 0) continue;
                string key = $"{st.Name}|{Math.Round(st.Latitude, 3)}|{Math.Round(st.Longitude, 3)}";
                if (!seen.Add(key)) continue;
                string sub = st.StopType switch {
                    "train" => "Železniční stanice",
                    "metro" => "Stanice metra",
                    "tram"  => "Tramvajová zastávka",
                    "city"  => "Město / obec",
                    _       => "Zastávka MHD"
                };
                results.Add(new NavPlaceResult(st.Name, sub, st.Latitude, st.Longitude, "stop", st.Index));
            }
        } catch { /* non-fatal */ }

        // 2. Photon OSM geocoder (addresses, streets, POIs)
        try {
            HttpClient http = httpFactory.CreateClient("RealtimeFeeds");
            StringBuilder url = new($"https://photon.komoot.io/api/?q={Uri.EscapeDataString(q)}&limit=8");
            if (biasLat.HasValue && biasLon.HasValue) {
                url.Append(CultureInfo.InvariantCulture, $"&lat={biasLat.Value:F4}&lon={biasLon.Value:F4}");
            }
            using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            cts.CancelAfter(TimeSpan.FromSeconds(4));
            using HttpRequestMessage req = new(HttpMethod.Get, url.ToString());
            req.Headers.UserAgent.ParseAdd("OpenTransit/3.0 (+https://transit.open-blue.eu)");
            using HttpResponseMessage resp = await http.SendAsync(req, cts.Token);
            if (resp.IsSuccessStatusCode) {
                string json = await resp.Content.ReadAsStringAsync(cts.Token);
                using JsonDocument doc = JsonDocument.Parse(json);
                if (doc.RootElement.TryGetProperty("features", out JsonElement features) && features.ValueKind == JsonValueKind.Array) {
                    foreach (JsonElement f in features.EnumerateArray()) {
                        if (!f.TryGetProperty("geometry", out var geom) || !geom.TryGetProperty("coordinates", out var coords) || coords.GetArrayLength() < 2)
                            continue;
                        double lon = coords[0].GetDouble();
                        double lat = coords[1].GetDouble();
                        if (!f.TryGetProperty("properties", out var props)) continue;

                        string name = props.TryGetProperty("name", out var nEl) ? (nEl.GetString() ?? "") : "";
                        string street = props.TryGetProperty("street", out var sEl) ? (sEl.GetString() ?? "") : "";
                        string house = props.TryGetProperty("housenumber", out var hEl) ? (hEl.GetString() ?? "") : "";
                        string city = props.TryGetProperty("city", out var cEl) ? (cEl.GetString() ?? "") : "";
                        string town = string.IsNullOrEmpty(city) && props.TryGetProperty("locality", out var lEl) ? (lEl.GetString() ?? "") : city;
                        string district = props.TryGetProperty("district", out var dEl) ? (dEl.GetString() ?? "") : "";
                        string country = props.TryGetProperty("country", out var coEl) ? (coEl.GetString() ?? "") : "";
                        string osmType = props.TryGetProperty("type", out var tEl) ? (tEl.GetString() ?? "") : "";

                        string title;
                        if (!string.IsNullOrWhiteSpace(name)) {
                            title = !string.IsNullOrWhiteSpace(house) && !name.Contains(house) ? $"{name} {house}" : name;
                        } else if (!string.IsNullOrWhiteSpace(street)) {
                            title = !string.IsNullOrWhiteSpace(house) ? $"{street} {house}" : street;
                        } else {
                            continue;
                        }

                        List<string> subParts = [];
                        if (!string.IsNullOrWhiteSpace(street) && !title.StartsWith(street, StringComparison.OrdinalIgnoreCase)) {
                            subParts.Add(!string.IsNullOrWhiteSpace(house) ? $"{street} {house}" : street);
                        }
                        if (!string.IsNullOrWhiteSpace(district) && !district.Equals(town, StringComparison.OrdinalIgnoreCase)) subParts.Add(district);
                        if (!string.IsNullOrWhiteSpace(town)) subParts.Add(town);
                        if (!string.IsNullOrWhiteSpace(country)) subParts.Add(country);
                        string subtitle = string.Join(", ", subParts);

                        string key = $"{title}|{Math.Round(lat, 3)}|{Math.Round(lon, 3)}";
                        if (!seen.Add(key)) continue;

                        string kind = osmType is "house" ? "address" : osmType is "street" ? "street" : "poi";
                        results.Add(new NavPlaceResult(title, subtitle, lat, lon, kind, null));
                    }
                }
            }
        } catch { /* non-fatal */ }

        // Sort by proximity if bias coordinates are present, keeping exact stop prefix matches high
        if (biasLat.HasValue && biasLon.HasValue && results.Count > 1) {
            results = results
                .OrderBy(r => {
                    double d = SharedMobilityService.FastMeters(biasLat.Value, biasLon.Value, r.Lat, r.Lon);
                    bool exactPrefix = r.Name.StartsWith(q, StringComparison.OrdinalIgnoreCase);
                    return (exactPrefix ? 0.0 : 15_000.0) + Math.Min(d, 500_000.0);
                })
                .Take(10)
                .ToList();
        } else {
            results = results.Take(10).ToList();
        }

        if (_geocodeCache.Count > 500) _geocodeCache.Clear();
        _geocodeCache[cacheKey] = new CacheEntry<List<NavPlaceResult>>(results, DateTime.UtcNow.AddMinutes(10));
        return results;
    }

    public async Task<List<PublicToiletItem>> GetPublicToiletsAsync(
        double lat,
        double lon,
        int    radiusMeters,
        CancellationToken ct
    ) {
        int clampedRadius = Math.Clamp(radiusMeters, 200, 5000);
        // Quantize to ~800m grid for cache sharing while panning
        int gx = (int)Math.Round(lat * 125.0);
        int gy = (int)Math.Round(lon * 80.0);
        string cacheKey = $"{gx}|{gy}|{clampedRadius / 500}";

        List<PublicToiletItem>? rawList = null;
        if (_toiletCache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
            rawList = cached.Value;
        }

        if (rawList is null) {
            double dLat = clampedRadius / 111_320.0;
            double dLon = clampedRadius / (111_320.0 * Math.Cos(lat * Math.PI / 180.0));
            double s = lat - dLat, n = lat + dLat, w = lon - dLon, e = lon + dLon;
            string ql = string.Create(
                CultureInfo.InvariantCulture,
                $"[out:json][timeout:10];(node[\"amenity\"=\"toilets\"]({s:F5},{w:F5},{n:F5},{e:F5});way[\"amenity\"=\"toilets\"]({s:F5},{w:F5},{n:F5},{e:F5});node[\"toilets\"=\"yes\"]({s:F5},{w:F5},{n:F5},{e:F5}););out center 100;");

            HttpClient http = httpFactory.CreateClient("RealtimeFeeds");
            foreach (string endpoint in OverpassEndpoints) {
                try {
                    using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
                    cts.CancelAfter(TimeSpan.FromSeconds(8));
                    using HttpRequestMessage req = new(HttpMethod.Post, endpoint) {
                        Content = new FormUrlEncodedContent([new KeyValuePair<string, string>("data", ql)])
                    };
                    req.Headers.UserAgent.ParseAdd("OpenTransit/3.1 (+https://transit.open-blue.eu)");
                    using HttpResponseMessage resp = await http.SendAsync(req, cts.Token);
                    if (!resp.IsSuccessStatusCode) continue;

                    string json = await resp.Content.ReadAsStringAsync(cts.Token);
                    using JsonDocument doc = JsonDocument.Parse(json);
                    if (!doc.RootElement.TryGetProperty("elements", out JsonElement elems) || elems.ValueKind != JsonValueKind.Array)
                        continue;

                    List<PublicToiletItem> parsed = [];
                    foreach (JsonElement el in elems.EnumerateArray()) {
                        long id = el.TryGetProperty("id", out var idEl) ? idEl.GetInt64() : 0;
                        double tLat = 0, tLon = 0;
                        if (el.TryGetProperty("lat", out var la) && el.TryGetProperty("lon", out var lo)) {
                            tLat = la.GetDouble();
                            tLon = lo.GetDouble();
                        } else if (el.TryGetProperty("center", out var ctr) && ctr.TryGetProperty("lat", out var cla) && ctr.TryGetProperty("lon", out var clo)) {
                            tLat = cla.GetDouble();
                            tLon = clo.GetDouble();
                        }
                        if (tLat == 0 && tLon == 0) continue;

                        string? name = null, fee = null, charge = null, wheelchair = null, hours = null, op = null;
                        bool changingTable = false;
                        string src = "osm";
                        if (el.TryGetProperty("tags", out JsonElement tags) && tags.ValueKind == JsonValueKind.Object) {
                            if (tags.TryGetProperty("access", out var accEl)) {
                                string acc = accEl.GetString() ?? "";
                                if (acc is "private" or "no") continue; // skip private toilets
                            }
                            string? amenity = ReadTag(tags, "amenity");
                            bool isStandaloneToilet = string.Equals(amenity, "toilets", StringComparison.OrdinalIgnoreCase);
                            src = isStandaloneToilet ? "osm" : "osm_place";
                            string? rawName = ReadTag(tags, "name") ?? ReadTag(tags, "description");
                            name = isStandaloneToilet
                                ? rawName
                                : (!string.IsNullOrWhiteSpace(rawName) ? $"WC – {rawName}" : "Veřejné WC");

                            string? rawFee = ReadTag(tags, "toilets:fee") ?? ReadTag(tags, "fee");
                            charge = ReadTag(tags, "toilets:charge") ?? ReadTag(tags, "charge");
                            if (rawFee is "no" or "false" or "0") fee = "free";
                            else if (rawFee is "yes" or "true" || !string.IsNullOrWhiteSpace(charge)) fee = "paid";

                            string? rawWc = ReadTag(tags, "toilets:wheelchair") ?? ReadTag(tags, "wheelchair");
                            if (rawWc is "yes" or "limited" or "no") wheelchair = rawWc;
                            hours = ReadTag(tags, "opening_hours");
                            string? ctTag = ReadTag(tags, "changing_table") ?? ReadTag(tags, "diaper");
                            changingTable = ctTag is "yes" or "limited";
                            op = ReadTag(tags, "operator");
                        }

                        // Deduplicate within 15m of an already-parsed OSM toilet
                        if (parsed.Any(p => SharedMobilityService.FastMeters(p.Lat, p.Lon, tLat, tLon) < 15.0)) continue;

                        parsed.Add(new PublicToiletItem(
                            Id: id,
                            Name: string.IsNullOrWhiteSpace(name) ? "Veřejné WC" : name,
                            Lat: tLat,
                            Lon: tLon,
                            DistanceMeters: (int)Math.Round(SharedMobilityService.FastMeters(lat, lon, tLat, tLon)),
                            Fee: fee,
                            Charge: charge,
                            Wheelchair: wheelchair,
                            OpeningHours: hours,
                            ChangingTable: changingTable,
                            Operator: op,
                            Source: src
                        ));
                    }

                    rawList = parsed;
                    if (_toiletCache.Count > 300) _toiletCache.Clear();
                    _toiletCache[cacheKey] = new CacheEntry<List<PublicToiletItem>>(rawList, DateTime.UtcNow.AddMinutes(30));
                    break;
                } catch {
                    // try next Overpass mirror
                }
            }
            } finally {
                _overpassGate.Release();
            }
        }

        if (rawList is null) return [];

        return rawList
            .Select(t => t with { DistanceMeters = (int)Math.Round(SharedMobilityService.FastMeters(lat, lon, t.Lat, t.Lon)) })
            .Where(t => t.DistanceMeters <= clampedRadius)
            .OrderBy(t => t.DistanceMeters)
            .ToList();
    }

    public async Task<List<PublicToiletItem>> GetGuessedToiletsAsync(
        double lat,
        double lon,
        int    radiusMeters,
        bool   includeNouzovka,
        CancellationToken ct
    ) {
        int clampedRadius = Math.Clamp(radiusMeters, 200, 3500);
        // Coarser ~2.5km tile grid so panning around a town hits memory cache instead of hammering Overpass
        int gx = (int)Math.Round(lat * 40.0);
        int gy = (int)Math.Round(lon * 28.0);
        string cacheKey = $"guess|{(includeNouzovka ? 1 : 0)}|{gx}|{gy}";

        List<PublicToiletItem>? rawList = null;
        if (_toiletCache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
            rawList = cached.Value;
        }

        if (rawList is null) {
            await _overpassGate.WaitAsync(ct);
            try {
                if (_toiletCache.TryGetValue(cacheKey, out var cached2) && cached2.ExpiresUtc > DateTime.UtcNow) {
                    rawList = cached2.Value;
                }
            } finally {
                _overpassGate.Release();
            }
        }

        if (rawList is null) {
            int fetchRadius = Math.Max(clampedRadius, 2200);
            double dLat = fetchRadius / 111_320.0;
            double dLon = fetchRadius / (111_320.0 * Math.Cos(lat * Math.PI / 180.0));
            double s = lat - dLat, n = lat + dLat, w = lon - dLon, e = lon + dLon;

            double hRadius = Math.Min(clampedRadius, 500.0);
            double hdLat = hRadius / 111_320.0;
            double hdLon = hRadius / (111_320.0 * Math.Cos(lat * Math.PI / 180.0));
            double hs = lat - hdLat, hn = lat + hdLat, hw = lon - hdLon, he = lon + hdLon;

            string nouzovkaClause = includeNouzovka
                ? string.Create(CultureInfo.InvariantCulture, $"node[\"addr:housenumber\"]({hs:F5},{hw:F5},{hn:F5},{he:F5});")
                : "";
            // Single combined Overpass query (real WCs + village/town logical guesses + optional Nouzovka houses)
            // Avoids triggering Overpass per-IP back-to-back rate limits!
            string ql = string.Create(
                CultureInfo.InvariantCulture,
                $"[out:json][timeout:12];(node[\"amenity\"=\"toilets\"]({s:F5},{w:F5},{n:F5},{e:F5});way[\"amenity\"=\"toilets\"]({s:F5},{w:F5},{n:F5},{e:F5});node[\"toilets\"=\"yes\"]({s:F5},{w:F5},{n:F5},{e:F5});node[\"amenity\"~\"^(pub|bar|restaurant|cafe|fast_food|fuel|townhall|bus_station|community_centre|library)$\"]({s:F5},{w:F5},{n:F5},{e:F5});way[\"amenity\"~\"^(pub|restaurant|fuel|townhall)$\"]({s:F5},{w:F5},{n:F5},{e:F5});node[\"railway\"=\"station\"]({s:F5},{w:F5},{n:F5},{e:F5});node[\"shop\"~\"^(supermarket|convenience|mall)$\"]({s:F5},{w:F5},{n:F5},{e:F5});{nouzovkaClause});out center 140;");

            HttpClient http = httpFactory.CreateClient("RealtimeFeeds");
            await _overpassGate.WaitAsync(ct);
            try {
            foreach (string endpoint in OverpassEndpoints) {
                try {
                    using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
                    cts.CancelAfter(TimeSpan.FromSeconds(10));
                    using HttpRequestMessage req = new(HttpMethod.Post, endpoint) {
                        Content = new FormUrlEncodedContent([new KeyValuePair<string, string>("data", ql)])
                    };
                    req.Headers.UserAgent.ParseAdd("OpenWC/3.1 (+https://transit.open-blue.eu)");
                    using HttpResponseMessage resp = await http.SendAsync(req, cts.Token);
                    if (!resp.IsSuccessStatusCode) continue;

                    string json = await resp.Content.ReadAsStringAsync(cts.Token);
                    if (string.IsNullOrWhiteSpace(json) || json.TrimStart().StartsWith('<')) continue;
                    using JsonDocument doc = JsonDocument.Parse(json);
                    if (!doc.RootElement.TryGetProperty("elements", out JsonElement elems) || elems.ValueKind != JsonValueKind.Array)
                        continue;

                    List<PublicToiletItem> parsed = [];
                    int houseCount = 0;
                    foreach (JsonElement el in elems.EnumerateArray()) {
                        long id = el.TryGetProperty("id", out var idEl) ? idEl.GetInt64() : 0;
                        double tLat = 0, tLon = 0;
                        if (el.TryGetProperty("lat", out var la) && el.TryGetProperty("lon", out var lo)) {
                            tLat = la.GetDouble();
                            tLon = lo.GetDouble();
                        } else if (el.TryGetProperty("center", out var ctr) && ctr.TryGetProperty("lat", out var cla) && ctr.TryGetProperty("lon", out var clo)) {
                            tLat = cla.GetDouble();
                            tLon = clo.GetDouble();
                        }
                        if (tLat == 0 && tLon == 0) continue;
                        if (!el.TryGetProperty("tags", out JsonElement tags) || tags.ValueKind != JsonValueKind.Object) continue;

                        string? amenity  = ReadTag(tags, "amenity");
                        string? shop     = ReadTag(tags, "shop");
                        string? railway  = ReadTag(tags, "railway");
                        string? tourism  = ReadTag(tags, "tourism");
                        string? building = ReadTag(tags, "building");
                        string? rawName  = ReadTag(tags, "name");
                        string? hours    = ReadTag(tags, "opening_hours");
                        string? hnum     = ReadTag(tags, "addr:housenumber") ?? ReadTag(tags, "addr:conscriptionnumber");
                        string? toiletsTag = ReadTag(tags, "toilets");

                        // 1. Real verified OSM WC
                        if (string.Equals(amenity, "toilets", StringComparison.OrdinalIgnoreCase) || string.Equals(toiletsTag, "yes", StringComparison.OrdinalIgnoreCase)) {
                            bool isStandalone = string.Equals(amenity, "toilets", StringComparison.OrdinalIgnoreCase);
                            string? rawFee = ReadTag(tags, "toilets:fee") ?? ReadTag(tags, "fee");
                            string? chg = ReadTag(tags, "toilets:charge") ?? ReadTag(tags, "charge");
                            string? feeVal = rawFee is "no" or "false" or "0" ? "free" : (rawFee is "yes" or "true" || !string.IsNullOrWhiteSpace(chg) ? "paid" : null);
                            if (parsed.Any(p => SharedMobilityService.FastMeters(p.Lat, p.Lon, tLat, tLon) < 15.0)) continue;
                            parsed.Add(new PublicToiletItem(
                                Id: id,
                                Name: isStandalone ? (rawName ?? "Veřejné WC") : (!string.IsNullOrWhiteSpace(rawName) ? $"WC – {rawName}" : "Veřejné WC"),
                                Lat: tLat,
                                Lon: tLon,
                                DistanceMeters: (int)Math.Round(SharedMobilityService.FastMeters(lat, lon, tLat, tLon)),
                                Fee: feeVal,
                                Charge: chg,
                                Wheelchair: ReadTag(tags, "toilets:wheelchair") ?? ReadTag(tags, "wheelchair"),
                                OpeningHours: hours,
                                ChangingTable: (ReadTag(tags, "changing_table") ?? ReadTag(tags, "diaper")) is "yes" or "limited",
                                Operator: ReadTag(tags, "operator"),
                                Source: isStandalone ? "osm" : "osm_place"
                            ));
                            continue;
                        }

                        // 2. Nouzovka private residential house
                        if ((!string.IsNullOrEmpty(building) || !string.IsNullOrEmpty(hnum)) && string.IsNullOrEmpty(amenity) && string.IsNullOrEmpty(shop) && string.IsNullOrEmpty(railway) && string.IsNullOrEmpty(tourism)) {
                            if (!includeNouzovka || houseCount >= 50) continue;
                            string? street = ReadTag(tags, "addr:street");
                            string addrLabel = !string.IsNullOrWhiteSpace(street)
                                ? (!string.IsNullOrWhiteSpace(hnum) ? $"{street} {hnum}" : street)
                                : (!string.IsNullOrWhiteSpace(hnum) ? $"č.p. {hnum}" : "rodinný dům");
                            houseCount++;
                            parsed.Add(new PublicToiletItem(
                                Id: id + 500_000_000_000L,
                                Name: $"Nouzovka – {addrLabel}",
                                Lat: tLat,
                                Lon: tLon,
                                DistanceMeters: (int)Math.Round(SharedMobilityService.FastMeters(lat, lon, tLat, tLon)),
                                Fee: "free",
                                Charge: null,
                                Wheelchair: null,
                                OpeningHours: null,
                                ChangingTable: false,
                                Operator: "Soukromý dům – zazvoň a popros fakt slušně",
                                Source: "nouzovka"
                            ));
                            continue;
                        }

                        // 3. Logical village/town guess
                        var (label, tipNote, feeHint) = amenity switch {
                            "pub" or "bar" => (rawName is not null ? $"Hospoda {rawName}" : "Hospoda", "Tip 92% – dej si malou kofolu a máš klid", "free"),
                            "restaurant"   => (rawName is not null ? $"Restaurace {rawName}" : "Restaurace", "Tip 94% – tvař se sebevědomě jako host", "free"),
                            "cafe"         => (rawName is not null ? $"Kavárna {rawName}" : "Kavárna", "Tip 88% – občas na kód z účtenky", "free"),
                            "fast_food"    => (rawName ?? "Fast food", "Tip 85% – často bývá pro zákazníky", "free"),
                            "fuel"         => (rawName is not null ? $"Benzínka {rawName}" : "Čerpací stanice", "Tip 95% – klíček bývá na pokladně", "free"),
                            "townhall"     => (rawName ?? "Obecní úřad", "Tip 80% – v úředních hodinách skoro jistota", "free"),
                            "community_centre" or "library" => (rawName ?? "Kulturní dům / knihovna", "Tip 78% – když je otevřeno, záchod tam je", "free"),
                            "bus_station"  => (rawName ?? "Autobusové nádraží", "Tip 75% – občas za 10 Kč v drobných", "paid"),
                            _ when railway == "station" => (rawName is not null ? $"Nádraží {rawName}" : "Železniční stanice", "Tip 76% – v čekárně nebo u pokladny", "paid"),
                            _ when shop is "supermarket" or "mall" => (rawName ?? "Obchodní centrum", "Tip 86% – většinou u vstupu nebo za pokladnami", "free"),
                            _ when shop == "convenience" => (rawName ?? "Večerka / obchod", "Tip 60% – v nouzi zkus poprosit obsluhu", "free"),
                            _ when tourism is "hotel" or "guest_house" => (rawName ?? "Penzion / hotel", "Tip 82% – u recepce se dá slušně zeptat", "free"),
                            _ => (rawName ?? "Tip na WC", "Tip 70% – pravděpodobně tu bude záchod", (string?)null)
                        };

                        if (parsed.Any(p => SharedMobilityService.FastMeters(p.Lat, p.Lon, tLat, tLon) < 20.0)) continue;
                        parsed.Add(new PublicToiletItem(
                            Id: id + 300_000_000_000L,
                            Name: label,
                            Lat: tLat,
                            Lon: tLon,
                            DistanceMeters: (int)Math.Round(SharedMobilityService.FastMeters(lat, lon, tLat, tLon)),
                            Fee: feeHint,
                            Charge: null,
                            Wheelchair: ReadTag(tags, "wheelchair"),
                            OpeningHours: hours,
                            ChangingTable: false,
                            Operator: tipNote,
                            Source: "guess"
                        ));
                    }

                    rawList = parsed;
                    if (_toiletCache.Count > 300) _toiletCache.Clear();
                    _toiletCache[cacheKey] = new CacheEntry<List<PublicToiletItem>>(rawList, DateTime.UtcNow.AddMinutes(30));
                    break;
                } catch {
                    // try next Overpass mirror
                }
            }
            } finally {
                _overpassGate.Release();
            }
        }

        if (rawList is null) return [];
        return rawList
            .Select(t => t with { DistanceMeters = (int)Math.Round(SharedMobilityService.FastMeters(lat, lon, t.Lat, t.Lon)) })
            .Where(t => t.DistanceMeters <= clampedRadius)
            .OrderBy(t => t.DistanceMeters)
            .ToList();
    }

    public async Task<(int Dist, int Dur, List<double[]> Coords, List<NavManeuverStep> Steps, bool Routed)> GetTurnByTurnRouteAsync(
        double fromLat,
        double fromLon,
        double toLat,
        double toLon,
        bool   isBike,
        string lang,
        CancellationToken ct
    ) {
        bool isCs = !string.Equals(lang, "en", StringComparison.OrdinalIgnoreCase);
        double straight = SharedMobilityService.FastMeters(fromLat, fromLon, toLat, toLon);
        int fallbackDist = Math.Max(1, (int)Math.Round(straight * 1.25));
        int fallbackDur = Math.Max(15, (int)Math.Round(fallbackDist / (isBike ? 4.2 : 1.3)));

        if (straight < 15) {
            return (
                (int)Math.Round(straight),
                Math.Max(10, (int)Math.Round(straight / 1.3)),
                [[fromLat, fromLon], [toLat, toLon]],
                [new NavManeuverStep(isCs ? "Jsi v cíli" : "You have arrived", "arrive", "", (int)Math.Round(straight), 10, toLat, toLon)],
                false
            );
        }

        string cacheKey = string.Create(
            CultureInfo.InvariantCulture,
            $"{(isBike ? 'b' : 'w')}|{(isCs ? 'c' : 'e')}|{fromLat:F5},{fromLon:F5}->{toLat:F5},{toLon:F5}");
        if (_routeCache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
            return cached.Value;
        }

        string[] bases = isBike
            ? ["https://routing.openstreetmap.de/routed-bike/route/v1/driving", "https://router.project-osrm.org/route/v1/cycling"]
            : ["https://routing.openstreetmap.de/routed-foot/route/v1/foot", "https://router.project-osrm.org/route/v1/foot"];

        HttpClient http = httpFactory.CreateClient("RealtimeFeeds");
        foreach (string osrmBase in bases) {
            try {
                string url = string.Create(
                    CultureInfo.InvariantCulture,
                    $"{osrmBase}/{fromLon:F6},{fromLat:F6};{toLon:F6},{toLat:F6}?overview=full&geometries=geojson&steps=true");

                using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
                cts.CancelAfter(TimeSpan.FromSeconds(5));
                using HttpRequestMessage req = new(HttpMethod.Get, url);
                req.Headers.UserAgent.ParseAdd("OpenTransit/3.0 (+https://transit.open-blue.eu)");
                using HttpResponseMessage resp = await http.SendAsync(req, cts.Token);
                if (!resp.IsSuccessStatusCode) continue;

                string json = await resp.Content.ReadAsStringAsync(cts.Token);
                using JsonDocument doc = JsonDocument.Parse(json);
                if (!doc.RootElement.TryGetProperty("routes", out var routes) || routes.GetArrayLength() == 0) continue;

                var route = routes[0];
                int distM = route.TryGetProperty("distance", out var dEl) ? (int)Math.Round(dEl.GetDouble()) : fallbackDist;
                int durS  = route.TryGetProperty("duration", out var tEl) ? Math.Max(15, (int)Math.Round(tEl.GetDouble())) : fallbackDur;

                List<double[]> coords = [];
                if (route.TryGetProperty("geometry", out var geom) && geom.TryGetProperty("coordinates", out var arr)) {
                    foreach (var pt in arr.EnumerateArray()) {
                        if (pt.GetArrayLength() >= 2) {
                            coords.Add([pt[1].GetDouble(), pt[0].GetDouble()]);
                        }
                    }
                }
                if (coords.Count < 2) coords = [[fromLat, fromLon], [toLat, toLon]];

                List<NavManeuverStep> steps = [];
                if (route.TryGetProperty("legs", out var legs) && legs.ValueKind == JsonValueKind.Array) {
                    foreach (var leg in legs.EnumerateArray()) {
                        if (!leg.TryGetProperty("steps", out var stArr) || stArr.ValueKind != JsonValueKind.Array) continue;
                        foreach (var st in stArr.EnumerateArray()) {
                            string street = st.TryGetProperty("name", out var nm) ? (nm.GetString() ?? "") : "";
                            int sDist = st.TryGetProperty("distance", out var sd) ? (int)Math.Round(sd.GetDouble()) : 0;
                            int sDur  = st.TryGetProperty("duration", out var stDur) ? (int)Math.Round(stDur.GetDouble()) : 0;

                            string mType = "straight";
                            string mMod = "";
                            int? exitNum = null;
                            double mLat = toLat, mLon = toLon;

                            if (st.TryGetProperty("maneuver", out var man)) {
                                mType = man.TryGetProperty("type", out var mt) ? (mt.GetString() ?? "continue") : "continue";
                                mMod  = man.TryGetProperty("modifier", out var mm) ? (mm.GetString() ?? "") : "";
                                if (man.TryGetProperty("exit", out var exEl) && exEl.ValueKind == JsonValueKind.Number)
                                    exitNum = exEl.GetInt32();
                                if (man.TryGetProperty("location", out var loc) && loc.GetArrayLength() >= 2) {
                                    mLon = loc[0].GetDouble();
                                    mLat = loc[1].GetDouble();
                                }
                            }

                            var (normType, instr) = FormatManeuver(mType, mMod, street, exitNum, isBike, isCs);
                            steps.Add(new NavManeuverStep(instr, normType, street, sDist, sDur, mLat, mLon));
                        }
                    }
                }

                if (steps.Count == 0) {
                    steps.Add(new NavManeuverStep(
                        isCs ? (isBike ? "Jeď do cíle" : "Jdi do cíle") : (isBike ? "Cycle to destination" : "Walk to destination"),
                        "depart", "", distM, durS, fromLat, fromLon));
                    steps.Add(new NavManeuverStep(
                        isCs ? "Dorazil jsi do cíle" : "You have arrived",
                        "arrive", "", 0, 0, toLat, toLon));
                }

                var result = (distM, durS, coords, steps, true);
                if (_routeCache.Count > 600) _routeCache.Clear();
                _routeCache[cacheKey] = new CacheEntry<(int, int, List<double[]>, List<NavManeuverStep>, bool)>(result, DateTime.UtcNow.AddMinutes(5));
                return result;
            } catch {
                // try fallback OSRM server
            }
        }

        // Straight-line fallback
        return (
            fallbackDist,
            fallbackDur,
            [[fromLat, fromLon], [toLat, toLon]],
            [
                new NavManeuverStep(isCs ? "Pokračuj směrem k cíli" : "Head toward destination", "depart", "", fallbackDist, fallbackDur, fromLat, fromLon),
                new NavManeuverStep(isCs ? "Dorazil jsi do cíle" : "You have arrived", "arrive", "", 0, 0, toLat, toLon)
            ],
            false
        );
    }

    public async Task<NavPlanResponse?> PlanDoorToDoorAsync(
        double                fromLat,
        double                fromLon,
        double                toLat,
        double                toLon,
        string                mode,          // "transit", "walk", "bike"
        bool                  includeBikes,
        string                lang,
        DateTime              nowLocal,
        CountryDataset        ds,
        SharedMobilityService mobility,
        CancellationToken     ct
    ) {
        bool isCs = !string.Equals(lang, "en", StringComparison.OrdinalIgnoreCase);
        string normMode = mode.Trim().ToLowerInvariant();

        if (normMode == "walk") {
            var r = await GetTurnByTurnRouteAsync(fromLat, fromLon, toLat, toLon, false, lang, ct);
            DateTime arr = nowLocal.AddSeconds(r.Dur);
            return new NavPlanResponse(
                Mode: "walk",
                TotalDistanceMeters: r.Dist,
                TotalDurationSeconds: r.Dur,
                DepartureTime: nowLocal.ToString("HH:mm"),
                ArrivalTime: arr.ToString("HH:mm"),
                Summary: isCs ? $"Pěšky • {FormatDist(r.Dist)}" : $"Walk • {FormatDist(r.Dist)}",
                Segments: [
                    new NavSegment(
                        Kind: "walk",
                        Title: isCs ? "Pěšky do cíle" : "Walk to destination",
                        Subtitle: FormatDist(r.Dist),
                        DistanceMeters: r.Dist,
                        DurationSeconds: r.Dur,
                        Coordinates: r.Coords,
                        Steps: r.Steps,
                        LineName: null, Mode: null, Headsign: null, FromStop: null, ToStop: null,
                        DepartureTime: nowLocal.ToString("HH:mm"), ArrivalTime: arr.ToString("HH:mm"),
                        Platform: null, StopCount: null, IntermediateStops: null,
                        MobilityProvider: null, PickupStation: null, DropoffStation: null, BikesAvailable: null
                    )
                ]
            );
        }

        if (normMode == "bike") {
            return await PlanBikeWithNextbikeAsync(fromLat, fromLon, toLat, toLon, includeBikes, lang, nowLocal, mobility, ct);
        }

        // Default: "transit" (door-to-door MHD + walk + optional Nextbike first/last mile)
        TimetableContext ctx = ds.Context;
        MetadataContext? meta = ctx.Metadata;
        if (meta is null) return null;

        var originStops = FindNearbyStops(meta, fromLat, fromLon, 1500.0, 24);
        var destStops   = FindNearbyStops(meta, toLat, toLon, 1500.0, 24);
        if (originStops.Count == 0 || destStops.Count == 0) return null;

        // Earliest walking arrival at closest stop
        int minFirstWalkMin = Math.Max(1, (int)Math.Ceiling(originStops[0].Dist / 75.0));
        DateTime searchStart = nowLocal.AddMinutes(minFirstWalkMin);

        var options = new OpenTransit.Core.RouteOptions(
            MaxWalkMinutes: 15,
            MinTransferMinutes: 2,
            WheelchairAccessibleOnly: false,
            WalkSpeedFactor: 1.0,
            AllowedModes: TransportModeMask.All,
            MaxTransfers: 4
        );

        List<JourneyLeg>? rawLegs = ds.Router.FindEarliestArrival(
            originStops.Select(s => s.Stop.Index).ToList(),
            destStops.Select(s => s.Stop.Index).ToList(),
            searchStart,
            options
        );

        if (rawLegs is null || rawLegs.Count == 0) return null;

        List<JourneyLeg> tripLegsOnly = rawLegs.Where(l => !l.IsTransfer).ToList();
        if (tripLegsOnly.Count == 0) return null;

        StopMetadata firstBoardStop = meta.GetStop(tripLegsOnly[0].DepartureStopId);
        StopMetadata lastAlightStop = meta.GetStop(tripLegsOnly[^1].ArrivalStopId);

        List<NavSegment> segments = [];
        int totalDist = 0;

        // 1. First mile: exact GPS -> firstBoardStop (use Nextbike if includeBikes && > 500m & station nearby in same city)
        double firstDistStraight = SharedMobilityService.FastMeters(fromLat, fromLon, firstBoardStop.Latitude, firstBoardStop.Longitude);
        bool usedFirstBike = false;
        if (includeBikes && firstDistStraight > 500.0 && firstDistStraight <= 4500.0) {
            var bikePlan = await TryBuildNextbikeLegAsync(fromLat, fromLon, firstBoardStop.Latitude, firstBoardStop.Longitude, firstBoardStop.Name, lang, mobility, ct, maxRideMeters: 4500.0);
            if (bikePlan is not null) {
                segments.AddRange(bikePlan);
                totalDist += bikePlan.Sum(s => s.DistanceMeters);
                usedFirstBike = true;
            }
        }
        if (!usedFirstBike && firstDistStraight > 20.0) {
            var r = await GetTurnByTurnRouteAsync(fromLat, fromLon, firstBoardStop.Latitude, firstBoardStop.Longitude, false, lang, ct);
            segments.Add(new NavSegment(
                Kind: "walk",
                Title: isCs ? $"Pěšky na {firstBoardStop.Name}" : $"Walk to {firstBoardStop.Name}",
                Subtitle: FormatDist(r.Dist),
                DistanceMeters: r.Dist,
                DurationSeconds: r.Dur,
                Coordinates: r.Coords,
                Steps: r.Steps,
                LineName: null, Mode: null, Headsign: null, FromStop: null, ToStop: firstBoardStop.Name,
                DepartureTime: null, ArrivalTime: FormatMinutes(tripLegsOnly[0].DepartureTime),
                Platform: string.IsNullOrWhiteSpace(firstBoardStop.PlatformCode) ? null : firstBoardStop.PlatformCode,
                StopCount: null, IntermediateStops: null,
                MobilityProvider: null, PickupStation: null, DropoffStation: null, BikesAvailable: null
            ));
            totalDist += r.Dist;
        }

        // 2. Transit + transfer walking legs
        List<string> lineBadges = [];
        for (int i = 0; i < rawLegs.Count; i++) {
            JourneyLeg leg = rawLegs[i];
            StopMetadata sFrom = meta.GetStop(leg.DepartureStopId);
            StopMetadata sTo   = meta.GetStop(leg.ArrivalStopId);

            if (leg.IsTransfer) {
                // Skip leading/trailing transfers outside first/last transit leg
                if (i == 0 || i == rawLegs.Count - 1) continue;
                var tr = await GetTurnByTurnRouteAsync(sFrom.Latitude, sFrom.Longitude, sTo.Latitude, sTo.Longitude, false, lang, ct);
                segments.Add(new NavSegment(
                    Kind: "walk",
                    Title: isCs ? $"Přestup na {sTo.Name}" : $"Transfer to {sTo.Name}",
                    Subtitle: FormatDist(tr.Dist),
                    DistanceMeters: tr.Dist,
                    DurationSeconds: tr.Dur,
                    Coordinates: tr.Coords,
                    Steps: tr.Steps,
                    LineName: null, Mode: null, Headsign: null, FromStop: sFrom.Name, ToStop: sTo.Name,
                    DepartureTime: FormatMinutes(leg.DepartureTime), ArrivalTime: FormatMinutes(leg.ArrivalTime),
                    Platform: string.IsNullOrWhiteSpace(sTo.PlatformCode) ? null : sTo.PlatformCode,
                    StopCount: null, IntermediateStops: null,
                    MobilityProvider: null, PickupStation: null, DropoffStation: null, BikesAvailable: null
                ));
                totalDist += tr.Dist;
            } else {
                TripMetadata tm = meta.GetTrip(leg.TripId);
                string line = !string.IsNullOrWhiteSpace(tm.RouteShortName) ? tm.RouteShortName
                    : (!string.IsNullOrWhiteSpace(tm.ShortName) ? tm.ShortName : tm.RouteId);
                string modeStr = ClassifyRouteMode(tm.RouteType);
                lineBadges.Add(line);

                // Collect intermediate stops along this trip for GPS stop countdown
                var (coords, stopsList) = ExtractTripGeometryAndStops(ctx, meta, leg);
                int legDist = (int)Math.Round(ComputePolylineMeters(coords));
                int legDur  = Math.Max(60, (leg.ArrivalTime - leg.DepartureTime) * 60);
                totalDist += legDist;

                segments.Add(new NavSegment(
                    Kind: "transit",
                    Title: $"{line} → {tm.Headsign}",
                    Subtitle: $"{sFrom.Name} → {sTo.Name}",
                    DistanceMeters: legDist,
                    DurationSeconds: legDur,
                    Coordinates: coords,
                    Steps: [],
                    LineName: line,
                    Mode: modeStr,
                    Headsign: tm.Headsign,
                    FromStop: sFrom.Name,
                    ToStop: sTo.Name,
                    DepartureTime: FormatMinutes(leg.DepartureTime),
                    ArrivalTime: FormatMinutes(leg.ArrivalTime),
                    Platform: string.IsNullOrWhiteSpace(sFrom.PlatformCode) ? null : sFrom.PlatformCode,
                    StopCount: Math.Max(1, stopsList.Count - 1),
                    IntermediateStops: stopsList,
                    MobilityProvider: null, PickupStation: null, DropoffStation: null, BikesAvailable: null
                ));
            }
        }

        // 3. Last mile: lastAlightStop -> exact destination
        double lastDistStraight = SharedMobilityService.FastMeters(lastAlightStop.Latitude, lastAlightStop.Longitude, toLat, toLon);
        bool usedLastBike = false;
        int lastMileDurSec = 0;
        if (includeBikes && lastDistStraight > 500.0 && lastDistStraight <= 4500.0) {
            var bikePlan = await TryBuildNextbikeLegAsync(lastAlightStop.Latitude, lastAlightStop.Longitude, toLat, toLon, isCs ? "cíl" : "destination", lang, mobility, ct, maxRideMeters: 4500.0);
            if (bikePlan is not null) {
                segments.AddRange(bikePlan);
                totalDist += bikePlan.Sum(s => s.DistanceMeters);
                lastMileDurSec = bikePlan.Sum(s => s.DurationSeconds);
                usedLastBike = true;
            }
        }
        if (!usedLastBike && lastDistStraight > 20.0) {
            var r = await GetTurnByTurnRouteAsync(lastAlightStop.Latitude, lastAlightStop.Longitude, toLat, toLon, false, lang, ct);
            segments.Add(new NavSegment(
                Kind: "walk",
                Title: isCs ? "Pěšky do cíle" : "Walk to destination",
                Subtitle: FormatDist(r.Dist),
                DistanceMeters: r.Dist,
                DurationSeconds: r.Dur,
                Coordinates: r.Coords,
                Steps: r.Steps,
                LineName: null, Mode: null, Headsign: null, FromStop: lastAlightStop.Name, ToStop: null,
                DepartureTime: FormatMinutes(tripLegsOnly[^1].ArrivalTime), ArrivalTime: null,
                Platform: null, StopCount: null, IntermediateStops: null,
                MobilityProvider: null, PickupStation: null, DropoffStation: null, BikesAvailable: null
            ));
            totalDist += r.Dist;
            lastMileDurSec = r.Dur;
        }

        int firstWalkSec = segments.Count > 0 && segments[0].Kind != "transit" ? segments[0].DurationSeconds : 0;
        int firstDepMin = tripLegsOnly[0].DepartureTime;
        int lastArrMin  = tripLegsOnly[^1].ArrivalTime;
        DateTime depDt = nowLocal.Date.AddMinutes(firstDepMin).AddSeconds(-firstWalkSec);
        if (depDt < nowLocal) depDt = nowLocal;
        DateTime arrDt = nowLocal.Date.AddMinutes(lastArrMin).AddSeconds(lastMileDurSec);
        int totalDurSec = Math.Max(60, (int)Math.Round((arrDt - depDt).TotalSeconds));

        string summary = lineBadges.Count > 0
            ? string.Join(" → ", lineBadges)
            : (isCs ? "MHD" : "Transit");

        return new NavPlanResponse(
            Mode: "transit",
            TotalDistanceMeters: totalDist,
            TotalDurationSeconds: totalDurSec,
            DepartureTime: depDt.ToString("HH:mm"),
            ArrivalTime: arrDt.ToString("HH:mm"),
            Summary: summary,
            Segments: segments
        );
    }

    private async Task<NavPlanResponse?> PlanBikeWithNextbikeAsync(
        double                fromLat,
        double                fromLon,
        double                toLat,
        double                toLon,
        bool                  includeBikes,
        string                lang,
        DateTime              nowLocal,
        SharedMobilityService mobility,
        CancellationToken     ct
    ) {
        bool isCs = !string.Equals(lang, "en", StringComparison.OrdinalIgnoreCase);

        // Strict shared-bike (Nextbike / GBFS) rules only — NEVER fabricate unlimited cycling from anywhere to anywhere
        var nbSegments = await TryBuildNextbikeLegAsync(
            fromLat, fromLon, toLat, toLon,
            isCs ? "cíl" : "destination",
            lang, mobility, ct,
            maxRideMeters: 10_000.0);

        if (nbSegments is null || nbSegments.Count == 0) {
            return null;
        }

        int dist = nbSegments.Sum(s => s.DistanceMeters);
        int dur  = nbSegments.Sum(s => s.DurationSeconds);
        var bikeSeg = nbSegments.FirstOrDefault(s => s.Kind == "bike");
        return new NavPlanResponse(
            Mode: "bike",
            TotalDistanceMeters: dist,
            TotalDurationSeconds: dur,
            DepartureTime: nowLocal.ToString("HH:mm"),
            ArrivalTime: nowLocal.AddSeconds(dur).ToString("HH:mm"),
            Summary: $"{bikeSeg?.MobilityProvider ?? "Nextbike"} | {FormatDist(dist)}",
            Segments: nbSegments
        );
    }

    private async Task<List<NavSegment>?> TryBuildNextbikeLegAsync(
        double                fromLat,
        double                fromLon,
        double                toLat,
        double                toLon,
        string                destLabel,
        string                lang,
        SharedMobilityService mobility,
        CancellationToken     ct,
        double                maxRideMeters = 10_000.0
    ) {
        bool isCs = !string.Equals(lang, "en", StringComparison.OrdinalIgnoreCase);
        // 1. Must have a live pickup station within 600m with at least 1 available bike
        var pickup = mobility.FindNearestStation(fromLat, fromLon, maxMeters: 600.0, preferAvailable: true);
        if (pickup is null || pickup.Station.BikesAvailable <= 0) return null;

        bool freeFloating = mobility.IsFreeFloatingCity(pickup.Station.City);
        // 2. Destination must be in the SAME Nextbike city & provider zone
        var dropoff = mobility.FindNearestStation(toLat, toLon, maxMeters: freeFloating ? 2000.0 : 600.0, preferAvailable: false);
        if (dropoff is null) return null;
        if (!string.Equals(dropoff.Station.Provider, pickup.Station.Provider, StringComparison.OrdinalIgnoreCase)) return null;
        if (!string.Equals(dropoff.Station.City, pickup.Station.City, StringComparison.OrdinalIgnoreCase)) return null;

        // In free-floating cities, user can park right at destination (as long as it's inside the city zone checked above)
        double rideEndLat = freeFloating ? toLat : dropoff.Station.Latitude;
        double rideEndLon = freeFloating ? toLon : dropoff.Station.Longitude;
        double straightRide = SharedMobilityService.FastMeters(pickup.Station.Latitude, pickup.Station.Longitude, rideEndLat, rideEndLon);
        if (straightRide < 250.0 || straightRide > maxRideMeters) return null;

        var ride = await GetTurnByTurnRouteAsync(pickup.Station.Latitude, pickup.Station.Longitude, rideEndLat, rideEndLon, true, lang, ct);
        if (ride.Dist > maxRideMeters * 1.25 || ride.Dur > 45 * 60) return null;

        List<NavSegment> segs = [];

        if (pickup.DistanceMeters > 25) {
            var w1 = await GetTurnByTurnRouteAsync(fromLat, fromLon, pickup.Station.Latitude, pickup.Station.Longitude, false, lang, ct);
            segs.Add(new NavSegment(
                Kind: "walk",
                Title: isCs ? $"Pěšky k {pickup.Station.Provider} ({pickup.Station.Name})" : $"Walk to {pickup.Station.Provider} ({pickup.Station.Name})",
                Subtitle: FormatDist(w1.Dist),
                DistanceMeters: w1.Dist,
                DurationSeconds: w1.Dur,
                Coordinates: w1.Coords,
                Steps: w1.Steps,
                LineName: null, Mode: null, Headsign: null, FromStop: null, ToStop: pickup.Station.Name,
                DepartureTime: null, ArrivalTime: null, Platform: null, StopCount: null, IntermediateStops: null,
                MobilityProvider: pickup.Station.Provider, PickupStation: pickup.Station.Name, DropoffStation: null, BikesAvailable: pickup.Station.BikesAvailable
            ));
        }

        string dropName = freeFloating ? destLabel : dropoff.Station.Name;
        segs.Add(new NavSegment(
            Kind: "bike",
            Title: $"{pickup.Station.Provider} → {dropName}",
            Subtitle: isCs ? $"{FormatDist(ride.Dist)} | {pickup.Station.BikesAvailable} kol volných | {pickup.Station.City}" : $"{FormatDist(ride.Dist)} | {pickup.Station.BikesAvailable} bikes | {pickup.Station.City}",
            DistanceMeters: ride.Dist,
            DurationSeconds: ride.Dur + 90,
            Coordinates: ride.Coords,
            Steps: ride.Steps,
            LineName: pickup.Station.Provider, Mode: "bike", Headsign: dropName,
            FromStop: pickup.Station.Name, ToStop: dropName,
            DepartureTime: null, ArrivalTime: null, Platform: null, StopCount: null, IntermediateStops: null,
            MobilityProvider: pickup.Station.Provider, PickupStation: pickup.Station.Name, DropoffStation: freeFloating ? null : dropoff.Station.Name, BikesAvailable: pickup.Station.BikesAvailable
        ));

        if (!freeFloating && dropoff.DistanceMeters > 25) {
            var w2 = await GetTurnByTurnRouteAsync(dropoff.Station.Latitude, dropoff.Station.Longitude, toLat, toLon, false, lang, ct);
            segs.Add(new NavSegment(
                Kind: "walk",
                Title: isCs ? $"Pěšky na {destLabel}" : $"Walk to {destLabel}",
                Subtitle: FormatDist(w2.Dist),
                DistanceMeters: w2.Dist,
                DurationSeconds: w2.Dur,
                Coordinates: w2.Coords,
                Steps: w2.Steps,
                LineName: null, Mode: null, Headsign: null, FromStop: dropoff.Station.Name, ToStop: destLabel,
                DepartureTime: null, ArrivalTime: null, Platform: null, StopCount: null, IntermediateStops: null,
                MobilityProvider: null, PickupStation: null, DropoffStation: null, BikesAvailable: null
            ));
        }

        return segs;
    }

    private static List<(StopMetadata Stop, double Dist)> FindNearbyStops(MetadataContext meta, double lat, double lon, double maxMeters, int limit) {
        double latSpan = maxMeters / 111_320.0;
        double lonSpan = maxMeters / (111_320.0 * Math.Cos(lat * Math.PI / 180.0));
        List<(StopMetadata Stop, double Dist)> matches = [];
        foreach (StopMetadata s in meta.Stops) {
            if (s.Latitude == 0 && s.Longitude == 0) continue;
            if (Math.Abs(s.Latitude - lat) > latSpan || Math.Abs(s.Longitude - lon) > lonSpan) continue;
            double d = SharedMobilityService.FastMeters(lat, lon, s.Latitude, s.Longitude);
            if (d <= maxMeters) matches.Add((s, d));
        }
        return matches.OrderBy(x => x.Dist).Take(limit).ToList();
    }

    private static (List<double[]> Coords, List<NavTransitStopPoint> Stops) ExtractTripGeometryAndStops(
        TimetableContext ctx,
        MetadataContext  meta,
        JourneyLeg       leg
    ) {
        List<double[]> coords = [];
        List<NavTransitStopPoint> stops = [];
        bool started = false;

        foreach (Connection c in ctx.Connections.Span) {
            if (c.TripId != leg.TripId) continue;
            if (!started) {
                if (c.DepartureStopId == leg.DepartureStopId && Math.Abs(c.DepartureTime - leg.DepartureTime) <= 1) {
                    started = true;
                    StopMetadata depS = meta.GetStop(c.DepartureStopId);
                    if (depS.Latitude != 0 || depS.Longitude != 0) {
                        coords.Add([depS.Latitude, depS.Longitude]);
                        stops.Add(new NavTransitStopPoint(depS.Name, depS.Latitude, depS.Longitude, FormatMinutes(c.DepartureTime)));
                    }
                } else {
                    continue;
                }
            }
            StopMetadata arrS = meta.GetStop(c.ArrivalStopId);
            if (arrS.Latitude != 0 || arrS.Longitude != 0) {
                coords.Add([arrS.Latitude, arrS.Longitude]);
                stops.Add(new NavTransitStopPoint(arrS.Name, arrS.Latitude, arrS.Longitude, FormatMinutes(c.ArrivalTime)));
            }
            if (c.ArrivalStopId == leg.ArrivalStopId && Math.Abs(c.ArrivalTime - leg.ArrivalTime) <= 1) {
                break;
            }
        }

        if (coords.Count < 2) {
            StopMetadata sFrom = meta.GetStop(leg.DepartureStopId);
            StopMetadata sTo   = meta.GetStop(leg.ArrivalStopId);
            coords = [[sFrom.Latitude, sFrom.Longitude], [sTo.Latitude, sTo.Longitude]];
            stops  = [
                new NavTransitStopPoint(sFrom.Name, sFrom.Latitude, sFrom.Longitude, FormatMinutes(leg.DepartureTime)),
                new NavTransitStopPoint(sTo.Name, sTo.Latitude, sTo.Longitude, FormatMinutes(leg.ArrivalTime))
            ];
        }
        return (coords, stops);
    }

    private static double ComputePolylineMeters(List<double[]> coords) {
        double total = 0;
        for (int i = 1; i < coords.Count; i++) {
            total += SharedMobilityService.FastMeters(coords[i - 1][0], coords[i - 1][1], coords[i][0], coords[i][1]);
        }
        return total;
    }

    private static (string NormType, string Instruction) FormatManeuver(
        string type,
        string modifier,
        string street,
        int?   exitNum,
        bool   isBike,
        bool   isCs
    ) {
        string onStreetCs = string.IsNullOrWhiteSpace(street) ? "" : $" na {street}";
        string onStreetEn = string.IsNullOrWhiteSpace(street) ? "" : $" onto {street}";

        if (type == "arrive") {
            return ("arrive", isCs ? "Dorazil jsi do cíle" : "You have arrived at your destination");
        }
        if (type == "depart") {
            return ("depart", isCs
                ? (isBike ? $"Vyraz na kole{onStreetCs}" : $"Vyraz pěšky{onStreetCs}")
                : (isBike ? $"Start cycling{onStreetEn}" : $"Start walking{onStreetEn}"));
        }
        if (type is "roundabout" or "rotary" or "exit roundabout") {
            string exCs = exitNum.HasValue ? $" {exitNum.Value}. výjezdem" : "";
            string exEn = exitNum.HasValue ? $" take exit {exitNum.Value}" : "";
            return ("roundabout", isCs ? $"Na kruhovém objezdu{exCs}{onStreetCs}" : $"At the roundabout,{exEn}{onStreetEn}");
        }

        return modifier switch {
            "left" => ("left", isCs ? $"Zahni doleva{onStreetCs}" : $"Turn left{onStreetEn}"),
            "right" => ("right", isCs ? $"Zahni doprava{onStreetCs}" : $"Turn right{onStreetEn}"),
            "slight left" => ("slight-left", isCs ? $"Mírně doleva{onStreetCs}" : $"Keep slight left{onStreetEn}"),
            "slight right" => ("slight-right", isCs ? $"Mírně doprava{onStreetCs}" : $"Keep slight right{onStreetEn}"),
            "sharp left" => ("sharp-left", isCs ? $"Ostře doleva{onStreetCs}" : $"Sharp left{onStreetEn}"),
            "sharp right" => ("sharp-right", isCs ? $"Ostře doprava{onStreetCs}" : $"Sharp right{onStreetEn}"),
            "uturn" => ("uturn", isCs ? $"Otoč se zpět{onStreetCs}" : $"Make a U-turn{onStreetEn}"),
            _ => ("straight", isCs ? $"Pokračuj rovně{onStreetCs}" : $"Continue straight{onStreetEn}")
        };
    }

    private static string ClassifyRouteMode(int routeType) => routeType switch {
        0 or 900 or 901 or 902 or 903 or 904 or 905 or 906 => "tram",
        1 or 400 or 401 or 402 => "metro",
        2 or 100 or 101 or 102 or 103 or 104 or 105 or 106 or 107 or 109 => "train",
        3 or 700 or 701 or 702 or 704 or 800 => "bus",
        _ => "other"
    };

    private static string FormatMinutes(ushort mins) {
        int m = mins % 1440;
        return $"{m / 60:D2}:{m % 60:D2}";
    }

    private static string FormatDist(int meters) =>
        meters >= 1000 ? string.Create(CultureInfo.InvariantCulture, $"{meters / 1000.0:F1} km") : $"{meters} m";

    private static string? ReadTag(JsonElement tags, string key) =>
        tags.TryGetProperty(key, out var el) && el.ValueKind == JsonValueKind.String ? el.GetString() : null;
}
