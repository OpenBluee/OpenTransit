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
    private const string NextbikeCzUrl   = "https://maps2.nextbike.net/maps/nextbike-live.json?countries=cz";
    private const double MetersPerDegLat = 111320.0;
    private const double CellMeters      = 500.0;
    private const double CellLat         = CellMeters / MetersPerDegLat;
    private const double CellLon         = CellMeters / (MetersPerDegLat * 0.6428);

    private volatile Dictionary<(int, int), List<SharedMobilityStation>> _grid = new();
    private volatile HashSet<string> _freeFloatingCities = new(StringComparer.OrdinalIgnoreCase);
    private volatile int _stationCount;
    private volatile int _liveBikeCount;
    private DateTime? _lastUpdatedUtc;

    public int StationCount => _stationCount;
    public int LiveBikeCount => _liveBikeCount;
    public DateTime? LastUpdatedUtc => _lastUpdatedUtc;

    protected override async Task ExecuteAsync(CancellationToken stoppingToken) {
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
            using HttpRequestMessage req = new(HttpMethod.Get, NextbikeCzUrl);
            req.Headers.UserAgent.ParseAdd("OpenTransit/1.10 (+https://opentransit.tadeasnosek.cz)");
            using HttpResponseMessage resp = await http.SendAsync(req, ct);
            if (!resp.IsSuccessStatusCode) return;

            string json = await resp.Content.ReadAsStringAsync(ct);
            using JsonDocument doc = JsonDocument.Parse(json);

            Dictionary<(int, int), List<SharedMobilityStation>> newGrid = new();
            HashSet<string> newFreeFloating = new(StringComparer.OrdinalIgnoreCase) { "Mladá Boleslav" };
            int stations = 0;
            int liveBikes = 0;

            if (doc.RootElement.TryGetProperty("countries", out JsonElement countries)) {
                foreach (JsonElement country in countries.EnumerateArray()) {
                    if (!country.TryGetProperty("cities", out JsonElement cities)) continue;
                    foreach (JsonElement city in cities.EnumerateArray()) {
                        string cityName = city.TryGetProperty("name", out var cn) ? (cn.GetString() ?? "") : "";
                        bool returnOfficialOnly = city.TryGetProperty("return_to_official_only", out var roo) && roo.ValueKind == JsonValueKind.True;
                        if (!returnOfficialOnly && !string.IsNullOrWhiteSpace(cityName)) {
                            newFreeFloating.Add(cityName);
                        }
                        if (!city.TryGetProperty("places", out JsonElement places)) continue;

                        foreach (JsonElement p in places.EnumerateArray()) {
                            if (p.TryGetProperty("bike", out var isFreeBike) && isFreeBike.ValueKind == JsonValueKind.True && !string.IsNullOrWhiteSpace(cityName)) {
                                newFreeFloating.Add(cityName);
                            }
                            if (!p.TryGetProperty("lat", out var latEl) || !p.TryGetProperty("lng", out var lngEl)) continue;
                            double lat = latEl.GetDouble();
                            double lon = lngEl.GetDouble();
                            if (lat == 0 && lon == 0) continue;

                            string name = p.TryGetProperty("name", out var nm) ? (nm.GetString() ?? "Stanice") : "Stanice";
                            int bikes = 0;
                            if (p.TryGetProperty("bikes_available_to_rent", out var ba)) bikes = ba.GetInt32();
                            else if (p.TryGetProperty("bikes", out var bk)) bikes = bk.GetInt32();

                            SharedMobilityStation st = new(
                                Provider:       "Nextbike",
                                VehicleType:    "bike",
                                City:           cityName,
                                Name:           name,
                                Latitude:       lat,
                                Longitude:      lon,
                                BikesAvailable: bikes
                            );

                            int gx = (int)Math.Floor(lat / CellLat);
                            int gy = (int)Math.Floor(lon / CellLon);
                            if (!newGrid.TryGetValue((gx, gy), out List<SharedMobilityStation>? bucket)) {
                                bucket = [];
                                newGrid[(gx, gy)] = bucket;
                            }
                            bucket.Add(st);
                            stations++;
                            liveBikes += bikes;
                        }
                    }
                }
            }

            if (stations > 0) {
                _grid = newGrid;
                _freeFloatingCities = newFreeFloating;
                _stationCount = stations;
                _liveBikeCount = liveBikes;
                _lastUpdatedUtc = DateTime.UtcNow;
                Console.WriteLine($"[Mobility] Loaded {stations:N0} Nextbike CZ stations ({liveBikes:N0} live bikes, {newFreeFloating.Count} free-floating cities).");
            }
        } catch (Exception ex) {
            Console.WriteLine($"[Mobility] Refresh failed: {ex.Message}");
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

