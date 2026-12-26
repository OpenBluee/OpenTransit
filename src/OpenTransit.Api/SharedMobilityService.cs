using System.Text.Json;

namespace OpenTransit.Api;

public sealed record SharedMobilityStation(
    string Provider,
    string VehicleType, // "bike" or "scooter"
    string City,
    string Name,
    double Latitude,
    double Longitude,
    int    BikesAvailable
);

public sealed record NearbyMobilityMatch(
    SharedMobilityStation Station,
    int                   DistanceMeters
);

public sealed class SharedMobilityService(IHttpClientFactory httpFactory) : BackgroundService {
    private const double MetersPerDegLat = 111320.0;
    private const double CellMeters      = 500.0;
    private const double CellLat         = CellMeters / MetersPerDegLat;
    private const double CellLon         = CellMeters / (MetersPerDegLat * 0.6428);

    private sealed record GbfsFeedSpec(string Provider, string DefaultCity, string VehicleType, string DiscoveryUrl, bool IsFreeFloating);

    private static readonly string[] NextbikeCountries = ["cz", "sk", "ch"];

    private static readonly GbfsFeedSpec[] GbfsFeeds = [
        // Switzerland (CH)
        new("Velospot",        "Switzerland", "bike",    "https://api.mobidata-bw.de/sharing/gbfs/v3/velospot_ch/gbfs", false),
        new("Lime",            "Zürich",      "scooter", "https://api.mobidata-bw.de/sharing/gbfs/v3/lime_zurich/gbfs", true),
        new("Lime",            "Basel",       "scooter", "https://api.mobidata-bw.de/sharing/gbfs/v3/lime_basel/gbfs",  true),
        new("Voi",             "Switzerland", "scooter", "https://api.mobidata-bw.de/sharing/gbfs/v3/voi_ch/gbfs",      true),
        // Luxembourg (LU)
        new("Vel'OH!",         "Luxembourg",  "bike",    "https://api.cyclocity.fr/contracts/luxembourg/gbfs/v3/gbfs.json", false),
        // Denmark (DK)
        new("Donkey Republic", "København",   "bike",    "https://stables.donkey.bike/api/public/gbfs/3.0/donkey_copenhagen/gbfs.json", false),
        new("Donkey Republic", "Aarhus",      "bike",    "https://stables.donkey.bike/api/public/gbfs/3.0/donkey_aarhus/gbfs.json",     false),
        new("Donkey Republic", "Odense",      "bike",    "https://stables.donkey.bike/api/public/gbfs/3.0/donkey_odense/gbfs.json",     false),
        new("Donkey Republic", "Aalborg",     "bike",    "https://stables.donkey.bike/api/public/gbfs/3.0/donkey_aalborg/gbfs.json",    false),
        new("Dott",            "København",   "scooter", "https://gbfs.api.ridedott.com/public/v2/copenhagen/gbfs.json", true),
        // Ireland (IE)
        new("Dublinbikes",     "Dublin",      "bike",    "https://api.cyclocity.fr/contracts/dublin/gbfs/v3/gbfs.json", false),
        // Netherlands (NL)
        new("Check",           "Amsterdam",   "scooter", "https://api.ridecheck.app/gbfs/v3/amsterdam/gbfs.json",  true),
        new("Check",           "Rotterdam",   "scooter", "https://api.ridecheck.app/gbfs/v3/rotterdam/gbfs.json",  true),
        new("Check",           "Den Haag",    "scooter", "https://api.ridecheck.app/gbfs/v3/denhaag/gbfs.json",    true),
        new("Check",           "Eindhoven",   "scooter", "https://api.ridecheck.app/gbfs/v3/eindhoven/gbfs.json",  true),
        new("Check",           "Delft",       "scooter", "https://api.ridecheck.app/gbfs/v3/delft/gbfs.json",      true),
        new("Check",           "Groningen",   "scooter", "https://api.ridecheck.app/gbfs/v3/groningen/gbfs.json",  true)
    ];

    private volatile Dictionary<(int, int), List<SharedMobilityStation>> _grid = new();
    private volatile HashSet<string> _freeFloatingCities = new(StringComparer.OrdinalIgnoreCase);
    private volatile Dictionary<string, int> _providerCounts = new(StringComparer.OrdinalIgnoreCase);
    private volatile int _stationCount;
    private volatile int _liveBikeCount;
    private DateTime? _lastUpdatedUtc;

    public int StationCount => _stationCount;
    public int LiveBikeCount => _liveBikeCount;
    public IReadOnlyDictionary<string, int> ProviderCounts => _providerCounts;
    public DateTime? LastUpdatedUtc => _lastUpdatedUtc;

    protected override async Task ExecuteAsync(CancellationToken stoppingToken) {
        await Task.Delay(TimeSpan.FromSeconds(3), stoppingToken);
        while (!stoppingToken.IsCancellationRequested) {
            await RefreshAsync(stoppingToken);
            try {
                await Task.Delay(TimeSpan.FromMinutes(5), stoppingToken);
            } catch (OperationCanceledException) {
                break;
            }
        }
    }

    public async Task RefreshAsync(CancellationToken ct) {
        try {
            HttpClient http = httpFactory.CreateClient("RealtimeFeeds");
            Dictionary<(int, int), List<SharedMobilityStation>> newGrid = new();
            HashSet<string> newFreeFloating = new(StringComparer.OrdinalIgnoreCase) { "Mladá Boleslav" };
            Dictionary<string, int> providerCounts = new(StringComparer.OrdinalIgnoreCase);
            object mergeLock = new();
            int stations = 0;
            int liveBikes = 0;

            void AddStation(SharedMobilityStation st) {
                int gx = (int)Math.Floor(st.Latitude / CellLat);
                int gy = (int)Math.Floor(st.Longitude / CellLon);
                lock (mergeLock) {
                    if (!newGrid.TryGetValue((gx, gy), out List<SharedMobilityStation>? bucket)) {
                        bucket = [];
                        newGrid[(gx, gy)] = bucket;
                    }
                    bucket.Add(st);
                    stations++;
                    liveBikes += st.BikesAvailable;
                    providerCounts[st.Provider] = providerCounts.GetValueOrDefault(st.Provider) + st.BikesAvailable;
                }
            }

            List<Task> tasks = [];

            foreach (string cc in NextbikeCountries) {
                string country = cc;
                tasks.Add(Task.Run(async () => {
                    await LoadNextbikeAsync(http, country, AddStation, city => {
                        lock (mergeLock) newFreeFloating.Add(city);
                    }, ct);
                }, ct));
            }

            foreach (GbfsFeedSpec spec in GbfsFeeds) {
                GbfsFeedSpec s = spec;
                if (s.IsFreeFloating) {
                    lock (mergeLock) newFreeFloating.Add(s.DefaultCity);
                }
                tasks.Add(Task.Run(async () => {
                    await LoadGbfsAsync(http, s, AddStation, ct);
                }, ct));
            }

            await Task.WhenAll(tasks);

            if (stations > 0) {
                _grid = newGrid;
                _freeFloatingCities = newFreeFloating;
                _providerCounts = providerCounts;
                _stationCount = stations;
                _liveBikeCount = liveBikes;
                _lastUpdatedUtc = DateTime.UtcNow;
                string summary = string.Join(", ", providerCounts.OrderByDescending(kv => kv.Value).Select(kv => $"{kv.Key}={kv.Value:N0}"));
                Console.WriteLine($"[Mobility] Loaded {stations:N0} stations/zones ({liveBikes:N0} live vehicles): {summary}");
            }
        } catch (Exception ex) {
            Console.WriteLine($"[Mobility] Refresh failed: {ex.Message}");
        }
    }

    private static async Task LoadNextbikeAsync(
        HttpClient http,
        string country,
        Action<SharedMobilityStation> addStation,
        Action<string> markFreeFloating,
        CancellationToken ct
    ) {
        try {
            string url = $"https://maps2.nextbike.net/maps/nextbike-live.json?countries={country}";
            string? json = await FetchStringSafeAsync(http, url, ct);
            if (string.IsNullOrEmpty(json)) return;

            using JsonDocument doc = JsonDocument.Parse(json);
            if (!doc.RootElement.TryGetProperty("countries", out JsonElement countries)) return;

            foreach (JsonElement co in countries.EnumerateArray()) {
                if (!co.TryGetProperty("cities", out JsonElement cities)) continue;
                foreach (JsonElement city in cities.EnumerateArray()) {
                    string cityName = city.TryGetProperty("name", out var cn) ? (cn.GetString() ?? "") : "";
                    bool returnOfficialOnly = city.TryGetProperty("return_to_official_only", out var roo) && roo.ValueKind == JsonValueKind.True;
                    if (!returnOfficialOnly && !string.IsNullOrWhiteSpace(cityName)) {
                        markFreeFloating(cityName);
                    }
                    if (!city.TryGetProperty("places", out JsonElement places)) continue;

                    foreach (JsonElement p in places.EnumerateArray()) {
                        if (p.TryGetProperty("bike", out var isFreeBike) && isFreeBike.ValueKind == JsonValueKind.True && !string.IsNullOrWhiteSpace(cityName)) {
                            markFreeFloating(cityName);
                        }
                        if (!p.TryGetProperty("lat", out var latEl) || !p.TryGetProperty("lng", out var lngEl)) continue;
                        double lat = latEl.GetDouble();
                        double lon = lngEl.GetDouble();
                        if (lat == 0 && lon == 0) continue;

                        string name = p.TryGetProperty("name", out var nm) ? (nm.GetString() ?? "Station") : "Station";
                        int bikes = 0;
                        if (p.TryGetProperty("bikes_available_to_rent", out var ba)) bikes = ba.GetInt32();
                        else if (p.TryGetProperty("bikes", out var bk)) bikes = bk.GetInt32();

                        addStation(new SharedMobilityStation(
                            Provider:       "Nextbike",
                            VehicleType:    "bike",
                            City:           cityName,
                            Name:           name,
                            Latitude:       lat,
                            Longitude:      lon,
                            BikesAvailable: bikes
                        ));
                    }
                }
            }
        } catch { /* non-fatal per feed */ }
    }

    private static async Task LoadGbfsAsync(
        HttpClient http,
        GbfsFeedSpec spec,
        Action<SharedMobilityStation> addStation,
        CancellationToken ct
    ) {
        try {
            string? discJson = await FetchStringSafeAsync(http, spec.DiscoveryUrl, ct);
            if (string.IsNullOrEmpty(discJson)) return;

            Dictionary<string, string> feedUrls = new(StringComparer.OrdinalIgnoreCase);
            using (JsonDocument disc = JsonDocument.Parse(discJson)) {
                if (!disc.RootElement.TryGetProperty("data", out JsonElement data)) return;
                if (data.TryGetProperty("feeds", out JsonElement v3Feeds) && v3Feeds.ValueKind == JsonValueKind.Array) {
                    ExtractFeeds(v3Feeds, feedUrls);
                } else if (data.ValueKind == JsonValueKind.Object) {
                    foreach (JsonProperty langProp in data.EnumerateObject()) {
                        if (langProp.Value.ValueKind == JsonValueKind.Object &&
                            langProp.Value.TryGetProperty("feeds", out JsonElement v2Feeds) &&
                            v2Feeds.ValueKind == JsonValueKind.Array) {
                            ExtractFeeds(v2Feeds, feedUrls);
                            if (feedUrls.Count > 0) break;
                        }
                    }
                }
            }

            // 1. Docked stations: station_information + station_status
            if (feedUrls.TryGetValue("station_information", out string? infoUrl) &&
                feedUrls.TryGetValue("station_status", out string? statusUrl)) {
                Task<string?> tInfo   = FetchStringSafeAsync(http, infoUrl, ct);
                Task<string?> tStatus = FetchStringSafeAsync(http, statusUrl, ct);
                await Task.WhenAll(tInfo, tStatus);

                string? infoJson   = await tInfo;
                string? statusJson = await tStatus;
                if (!string.IsNullOrEmpty(infoJson) && !string.IsNullOrEmpty(statusJson)) {
                    Dictionary<string, int> availById = new(StringComparer.Ordinal);
                    using (JsonDocument sDoc = JsonDocument.Parse(statusJson)) {
                        if (sDoc.RootElement.TryGetProperty("data", out var sd) &&
                            sd.TryGetProperty("stations", out var stArr) &&
                            stArr.ValueKind == JsonValueKind.Array) {
                            foreach (JsonElement s in stArr.EnumerateArray()) {
                                string? id = s.TryGetProperty("station_id", out var idEl) ? idEl.GetString() : null;
                                if (string.IsNullOrEmpty(id)) continue;
                                int cnt = 0;
                                if (s.TryGetProperty("num_vehicles_available", out var nv) && nv.ValueKind == JsonValueKind.Number)
                                    cnt = nv.GetInt32();
                                else if (s.TryGetProperty("num_bikes_available", out var nb) && nb.ValueKind == JsonValueKind.Number)
                                    cnt = nb.GetInt32();
                                availById[id] = cnt;
                            }
                        }
                    }

                    using JsonDocument iDoc = JsonDocument.Parse(infoJson);
                    if (iDoc.RootElement.TryGetProperty("data", out var idata) &&
                        idata.TryGetProperty("stations", out var istArr) &&
                        istArr.ValueKind == JsonValueKind.Array) {
                        foreach (JsonElement s in istArr.EnumerateArray()) {
                            string? id = s.TryGetProperty("station_id", out var idEl) ? idEl.GetString() : null;
                            if (string.IsNullOrEmpty(id)) continue;
                            if (!s.TryGetProperty("lat", out var latEl) || !s.TryGetProperty("lon", out var lonEl)) continue;
                            double lat = latEl.GetDouble();
                            double lon = lonEl.GetDouble();
                            if (lat == 0 && lon == 0) continue;

                            string name = ReadLocalizedString(s, "name") ?? spec.Provider;
                            int avail = availById.GetValueOrDefault(id, 0);
                            addStation(new SharedMobilityStation(
                                Provider:       spec.Provider,
                                VehicleType:    spec.VehicleType,
                                City:           spec.DefaultCity,
                                Name:           name,
                                Latitude:       lat,
                                Longitude:      lon,
                                BikesAvailable: avail
                            ));
                        }
                    }
                    return;
                }
            }

            // 2. Free-floating vehicles: vehicle_status (v3) or free_bike_status (v2)
            string? freeUrl = feedUrls.GetValueOrDefault("vehicle_status") ?? feedUrls.GetValueOrDefault("free_bike_status");
            if (string.IsNullOrEmpty(freeUrl)) return;

            string? freeJson = await FetchStringSafeAsync(http, freeUrl, ct);
            if (string.IsNullOrEmpty(freeJson)) return;

            // Cluster free-floating vehicles into ~120m micro-cells so memory stays tiny and lookup is instant
            const double MicroLat = 120.0 / MetersPerDegLat;
            const double MicroLon = 120.0 / (MetersPerDegLat * 0.6428);
            Dictionary<(int, int), (double LatSum, double LonSum, int Count)> clusters = new();

            using (JsonDocument fDoc = JsonDocument.Parse(freeJson)) {
                if (!fDoc.RootElement.TryGetProperty("data", out var fd)) return;
                JsonElement arr;
                if (fd.TryGetProperty("vehicles", out var vArr) && vArr.ValueKind == JsonValueKind.Array)
                    arr = vArr;
                else if (fd.TryGetProperty("bikes", out var bArr) && bArr.ValueKind == JsonValueKind.Array)
                    arr = bArr;
                else
                    return;

                foreach (JsonElement v in arr.EnumerateArray()) {
                    if (v.TryGetProperty("is_reserved", out var res) && res.ValueKind == JsonValueKind.True) continue;
                    if (v.TryGetProperty("is_disabled", out var dis) && dis.ValueKind == JsonValueKind.True) continue;
                    if (!v.TryGetProperty("lat", out var latEl) || !v.TryGetProperty("lon", out var lonEl)) continue;
                    if (latEl.ValueKind != JsonValueKind.Number || lonEl.ValueKind != JsonValueKind.Number) continue;
                    double lat = latEl.GetDouble();
                    double lon = lonEl.GetDouble();
                    if (lat == 0 && lon == 0) continue;

                    var key = ((int)Math.Floor(lat / MicroLat), (int)Math.Floor(lon / MicroLon));
                    if (clusters.TryGetValue(key, out var cur)) {
                        clusters[key] = (cur.LatSum + lat, cur.LonSum + lon, cur.Count + 1);
                    } else {
                        clusters[key] = (lat, lon, 1);
                    }
                }
            }

            foreach (var (_, cl) in clusters) {
                addStation(new SharedMobilityStation(
                    Provider:       spec.Provider,
                    VehicleType:    spec.VehicleType,
                    City:           spec.DefaultCity,
                    Name:           $"{spec.Provider} ({spec.DefaultCity})",
                    Latitude:       cl.LatSum / cl.Count,
                    Longitude:      cl.LonSum / cl.Count,
                    BikesAvailable: cl.Count
                ));
            }
        } catch { /* non-fatal per feed */ }
    }

    private static void ExtractFeeds(JsonElement feedsArr, Dictionary<string, string> target) {
        foreach (JsonElement f in feedsArr.EnumerateArray()) {
            string? name = f.TryGetProperty("name", out var nEl) ? nEl.GetString() : null;
            string? url  = f.TryGetProperty("url",  out var uEl) ? uEl.GetString() : null;
            if (!string.IsNullOrEmpty(name) && !string.IsNullOrEmpty(url)) {
                target[name] = url;
            }
        }
    }

    private static string? ReadLocalizedString(JsonElement obj, string propName) {
        if (!obj.TryGetProperty(propName, out JsonElement el)) return null;
        if (el.ValueKind == JsonValueKind.String) return el.GetString();
        if (el.ValueKind == JsonValueKind.Array) {
            foreach (JsonElement item in el.EnumerateArray()) {
                if (item.TryGetProperty("text", out var tEl) && tEl.ValueKind == JsonValueKind.String) {
                    string? txt = tEl.GetString();
                    if (!string.IsNullOrWhiteSpace(txt)) return txt;
                }
            }
        }
        return null;
    }

    private static async Task<string?> FetchStringSafeAsync(HttpClient http, string url, CancellationToken ct) {
        try {
            using HttpRequestMessage req = new(HttpMethod.Get, url);
            req.Headers.UserAgent.ParseAdd("OpenTransit/2.13 (+https://transit.open-blue.eu)");
            using HttpResponseMessage resp = await http.SendAsync(req, ct);
            if (!resp.IsSuccessStatusCode) return null;
            return await resp.Content.ReadAsStringAsync(ct);
        } catch {
            return null;
        }
    }

    public bool IsFreeFloatingCity(string cityName) =>
        !string.IsNullOrWhiteSpace(cityName) && _freeFloatingCities.Contains(cityName);

    public NearbyMobilityMatch? FindNearestStation(double lat, double lon, double maxMeters = 450.0, bool preferAvailable = true) {
        if (lat == 0 && lon == 0) return null;
        var grid = _grid;
        if (grid.Count == 0) return null;

        int gx = (int)Math.Floor(lat / CellLat);
        int gy = (int)Math.Floor(lon / CellLon);

        SharedMobilityStation? bestAny = null;
        double bestAnyDist = maxMeters;
        SharedMobilityStation? bestAvail = null;
        double bestAvailDist = maxMeters;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (!grid.TryGetValue((gx + dx, gy + dy), out List<SharedMobilityStation>? bucket)) continue;
                foreach (SharedMobilityStation st in bucket) {
                    double d = FastMeters(lat, lon, st.Latitude, st.Longitude);
                    if (d <= bestAnyDist) {
                        bestAnyDist = d;
                        bestAny = st;
                    }
                    if (preferAvailable && st.BikesAvailable > 0 && d <= bestAvailDist) {
                        bestAvailDist = d;
                        bestAvail = st;
                    }
                }
            }
        }

        if (bestAvail is not null) return new NearbyMobilityMatch(bestAvail, (int)Math.Round(bestAvailDist));
        if (bestAny is not null)   return new NearbyMobilityMatch(bestAny,   (int)Math.Round(bestAnyDist));
        return null;
    }

    public static double FastMeters(double lat1, double lon1, double lat2, double lon2) {
        double avgLatRad = (lat1 + lat2) * 0.5 * (Math.PI / 180.0);
        double dLat      = (lat2 - lat1) * MetersPerDegLat;
        double dLon      = (lon2 - lon1) * MetersPerDegLat * Math.Cos(avgLatRad);
        return Math.Sqrt(dLat * dLat + dLon * dLon);
    }
}
