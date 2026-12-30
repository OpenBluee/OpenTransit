using System.Globalization;
using System.Text.Json;

namespace OpenTransit.Api;

public sealed class RouteShapeRecord {
    public string         Key        { get; set; } = "";
    public string         Mode       { get; set; } = "road"; // "road" | "rail"
    public bool           MapMatched { get; set; }
    public int            Samples    { get; set; } = 1;
    public List<double[]> Points     { get; set; } = []; // [lat, lon]
}

public sealed record RouteShapeSegmentDto(
    int            FromIndex,
    int            ToIndex,
    List<double[]> Points,
    bool           MapMatched,
    int            Samples
);

public sealed record RouteShapeSubmitResult(
    bool    Accepted,
    string? Reason,
    bool    MapMatched,
    int     PointCount,
    int     Samples
);

/// <summary>
/// Anonymous, crowdsourced stop-to-stop transit geometry store.
/// Stores ONLY road/rail polylines between two public transit stops — zero user IDs,
/// zero device IDs, zero timestamps, and zero personal location data outside stops.
/// Road segments (bus/trolleybus) are map-matched server-side via OSRM; rail/tram segments
/// are cleaned and Douglas-Peucker simplified to follow the real tracks.
/// </summary>
public sealed class CrowdsourcedShapeStore {
    private readonly string _filePath;
    private readonly object _lock = new();
    private readonly Dictionary<string, RouteShapeRecord> _shapes = new(StringComparer.Ordinal);
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(8) };
    private static readonly JsonSerializerOptions JsonOpts = new() { WriteIndented = false };

    static CrowdsourcedShapeStore() {
        Http.DefaultRequestHeaders.UserAgent.ParseAdd("OpenTransit/3.7 (+https://transit.open-blue.eu)");
    }

    public CrowdsourcedShapeStore(string cacheDir) {
        Directory.CreateDirectory(cacheDir);
        _filePath = Path.Combine(cacheDir, "crowdsourced_shapes.json");
        Load();
    }

    public static string NormalizeMode(int routeType) =>
        routeType is 0 or 1 or 2 or 100 or 101 or 102 or 103 or 106 or 109 or 400 or 900 ? "rail" : "road";

    public static string MakeKey(string country, string mode, double fromLat, double fromLon, double toLat, double toLon) {
        string cc = string.IsNullOrWhiteSpace(country) ? "cz" : country.Trim().ToLowerInvariant();
        return string.Create(
            CultureInfo.InvariantCulture,
            $"{cc}:{mode}:{fromLat:F4},{fromLon:F4}->{toLat:F4},{toLon:F4}"
        );
    }

    public (int TotalSegments, int RoadMatchedSegments, int RailSegments) GetStats() {
        lock (_lock) {
            int total = _shapes.Count;
            int roadMatched = _shapes.Values.Count(s => s.MapMatched);
            int rail = _shapes.Values.Count(s => s.Mode == "rail");
            return (total, roadMatched, rail);
        }
    }

    public List<object> GetAllForAdmin() {
        lock (_lock) {
            return _shapes.Values
                .OrderByDescending(s => s.Samples)
                .ThenBy(s => s.Key, StringComparer.Ordinal)
                .Select(s => (object)new {
                    key = s.Key,
                    mode = s.Mode,
                    mapMatched = s.MapMatched,
                    samples = s.Samples,
                    pointCount = s.Points.Count
                })
                .ToList();
        }
    }

    public bool DeleteAdmin(string key) {
        lock (_lock) {
            if (_shapes.Remove(key)) {
                SaveUnsafe();
                return true;
            }
            return false;
        }
    }

    public List<RouteShapeSegmentDto> BuildSegmentShapes(
        string country,
        int routeType,
        IReadOnlyList<(int Index, double Lat, double Lon)> stops
    ) {
        List<RouteShapeSegmentDto> result = [];
        if (stops.Count < 2) return result;
        string mode = NormalizeMode(routeType);
        lock (_lock) {
            for (int i = 0; i < stops.Count - 1; i++) {
                var a = stops[i];
                var b = stops[i + 1];
                if ((a.Lat == 0 && a.Lon == 0) || (b.Lat == 0 && b.Lon == 0)) continue;
                string key = MakeKey(country, mode, a.Lat, a.Lon, b.Lat, b.Lon);
                if (_shapes.TryGetValue(key, out var rec) && rec.Points.Count >= 2) {
                    result.Add(new RouteShapeSegmentDto(a.Index, b.Index, rec.Points, rec.MapMatched, rec.Samples));
                }
            }
        }
        return result;
    }

    public async Task<RouteShapeSubmitResult> SubmitSegmentAsync(
        string          country,
        int             routeType,
        double          fromLat,
        double          fromLon,
        double          toLat,
        double          toLon,
        List<double[]>  rawPoints,
        CancellationToken ct
    ) {
        if (rawPoints.Count < 3 || rawPoints.Count > 350) {
            return new(false, "point_count_out_of_range", false, 0, 0);
        }
        if (!IsValidCoord(fromLat, fromLon) || !IsValidCoord(toLat, toLon)) {
            return new(false, "invalid_endpoints", false, 0, 0);
        }

        double directDist = SharedMobilityService.FastMeters(fromLat, fromLon, toLat, toLon);
        if (directDist < 80 || directDist > 120_000) {
            return new(false, "segment_distance_out_of_range", false, 0, 0);
        }

        // Filter invalid points and de-spike jumps > 600m between adjacent samples
        List<double[]> cleaned = new(rawPoints.Count + 2);
        foreach (var pt in rawPoints) {
            if (pt is null || pt.Length < 2 || !IsValidCoord(pt[0], pt[1])) continue;
            if (cleaned.Count > 0) {
                double step = SharedMobilityService.FastMeters(cleaned[^1][0], cleaned[^1][1], pt[0], pt[1]);
                if (step < 8) continue;
                if (step > 2500) continue; // GPS glitch spike
            }
            cleaned.Add([Math.Round(pt[0], 5), Math.Round(pt[1], 5)]);
        }

        if (cleaned.Count < 3) {
            return new(false, "insufficient_clean_points", false, 0, 0);
        }

        double startErr = SharedMobilityService.FastMeters(fromLat, fromLon, cleaned[0][0], cleaned[0][1]);
        double endErr = SharedMobilityService.FastMeters(toLat, toLon, cleaned[^1][0], cleaned[^1][1]);
        if (startErr > 350 || endErr > 350) {
            return new(false, "endpoints_too_far_from_stops", false, 0, 0);
        }

        double trackLen = ComputePathLength(cleaned);
        if (trackLen < directDist * 0.75 || trackLen > Math.Max(directDist * 4.0, directDist + 5000)) {
            return new(false, "track_length_anomalous", false, 0, 0);
        }

        string mode = NormalizeMode(routeType);
        List<double[]> finalPoints;
        bool mapMatched = false;

        if (mode == "road") {
            var matched = await TryOsrmMapMatchAsync(cleaned, ct);
            if (matched is not null && matched.Count >= 2) {
                finalPoints = matched;
                mapMatched = true;
            } else {
                finalPoints = cleaned;
            }
        } else {
            // Rail / tram / subway: preserve real track geometry directly
            finalPoints = cleaned;
        }

        // Anchor endpoints cleanly to the exact stop coordinates and simplify with Douglas-Peucker
        List<double[]> anchored = new(finalPoints.Count + 2);
        anchored.Add([Math.Round(fromLat, 5), Math.Round(fromLon, 5)]);
        anchored.AddRange(finalPoints);
        anchored.Add([Math.Round(toLat, 5), Math.Round(toLon, 5)]);

        List<double[]> simplified = SimplifyDouglasPeucker(anchored, mapMatched ? 5.0 : 8.0)
            .Select(p => new[] { Math.Round(p[0], 5), Math.Round(p[1], 5) })
            .ToList();

        if (simplified.Count < 2) {
            return new(false, "simplification_empty", false, 0, 0);
        }

        string key = MakeKey(country, mode, fromLat, fromLon, toLat, toLon);
        int samples;
        lock (_lock) {
            if (_shapes.TryGetValue(key, out var existing)) {
                existing.Samples++;
                // Prefer road-matched geometry over raw GPS, or higher-detail geometry of same quality
                bool upgrade = (mapMatched && !existing.MapMatched)
                    || (mapMatched == existing.MapMatched && simplified.Count >= existing.Points.Count && existing.Samples <= 5);
                if (upgrade) {
                    existing.Points = simplified;
                    existing.MapMatched = mapMatched;
                }
                samples = existing.Samples;
            } else {
                _shapes[key] = new RouteShapeRecord {
                    Key = key,
                    Mode = mode,
                    MapMatched = mapMatched,
                    Samples = 1,
                    Points = simplified
                };
                samples = 1;
            }
            SaveUnsafe();
        }

        return new(true, null, mapMatched, simplified.Count, samples);
    }

    private static async Task<List<double[]>?> TryOsrmMapMatchAsync(List<double[]> pts, CancellationToken ct) {
        try {
            // OSRM public server handles up to ~60 coordinates cleanly in GET URLs
            List<double[]> sample = DownsampleEvenly(pts, 55);
            string coords = string.Join(";", sample.Select(p =>
                string.Create(CultureInfo.InvariantCulture, $"{p[1]:F5},{p[0]:F5}")));
            string radiuses = string.Join(";", Enumerable.Repeat("35", sample.Count));
            string url = $"https://router.project-osrm.org/match/v1/driving/{coords}?overview=full&geometries=geojson&gaps=ignore&tidy=true&radiuses={radiuses}";

            using var resp = await Http.GetAsync(url, ct);
            if (!resp.IsSuccessStatusCode) return null;
            using var doc = await JsonDocument.ParseAsync(await resp.Content.ReadAsStreamAsync(ct), cancellationToken: ct);
            if (!doc.RootElement.TryGetProperty("code", out var codeEl) || codeEl.GetString() != "Ok") return null;
            if (!doc.RootElement.TryGetProperty("matchings", out var matchings) || matchings.ValueKind != JsonValueKind.Array) return null;

            List<double[]> merged = [];
            foreach (var m in matchings.EnumerateArray()) {
                if (!m.TryGetProperty("geometry", out var geom)) continue;
                if (!geom.TryGetProperty("coordinates", out var arr) || arr.ValueKind != JsonValueKind.Array) continue;
                foreach (var c in arr.EnumerateArray()) {
                    if (c.GetArrayLength() >= 2) {
                        double lon = c[0].GetDouble();
                        double lat = c[1].GetDouble();
                        if (IsValidCoord(lat, lon)) {
                            merged.Add([lat, lon]);
                        }
                    }
                }
            }
            return merged.Count >= 2 ? merged : null;
        } catch {
            return null;
        }
    }

    private static List<double[]> DownsampleEvenly(List<double[]> pts, int maxCount) {
        if (pts.Count <= maxCount) return pts;
        List<double[]> outPts = new(maxCount);
        double step = (double)(pts.Count - 1) / (maxCount - 1);
        for (int i = 0; i < maxCount; i++) {
            int idx = (int)Math.Round(i * step);
            outPts.Add(pts[Math.Clamp(idx, 0, pts.Count - 1)]);
        }
        return outPts;
    }

    private static List<double[]> SimplifyDouglasPeucker(List<double[]> pts, double epsilonMeters) {
        if (pts.Count <= 2) return pts;
        double maxDist = 0;
        int maxIdx = 0;
        var a = pts[0];
        var b = pts[^1];
        for (int i = 1; i < pts.Count - 1; i++) {
            double d = PerpDistanceMeters(pts[i], a, b);
            if (d > maxDist) {
                maxDist = d;
                maxIdx = i;
            }
        }
        if (maxDist > epsilonMeters) {
            var left = SimplifyDouglasPeucker(pts.GetRange(0, maxIdx + 1), epsilonMeters);
            var right = SimplifyDouglasPeucker(pts.GetRange(maxIdx, pts.Count - maxIdx), epsilonMeters);
            List<double[]> merged = new(left.Count + right.Count - 1);
            merged.AddRange(left);
            for (int i = 1; i < right.Count; i++) merged.Add(right[i]);
            return merged;
        }
        return [a, b];
    }

    private static double PerpDistanceMeters(double[] p, double[] a, double[] b) {
        double latScale = 111_320.0;
        double lonScale = 111_320.0 * Math.Cos(a[0] * Math.PI / 180.0);
        double px = (p[1] - a[1]) * lonScale;
        double py = (p[0] - a[0]) * latScale;
        double bx = (b[1] - a[1]) * lonScale;
        double by = (b[0] - a[0]) * latScale;
        double lenSq = bx * bx + by * by;
        if (lenSq < 1e-6) return Math.Sqrt(px * px + py * py);
        double t = Math.Clamp((px * bx + py * by) / lenSq, 0.0, 1.0);
        double dx = px - t * bx;
        double dy = py - t * by;
        return Math.Sqrt(dx * dx + dy * dy);
    }

    private static double ComputePathLength(List<double[]> pts) {
        double total = 0;
        for (int i = 1; i < pts.Count; i++) {
            total += SharedMobilityService.FastMeters(pts[i - 1][0], pts[i - 1][1], pts[i][0], pts[i][1]);
        }
        return total;
    }

    private static bool IsValidCoord(double lat, double lon) =>
        !double.IsNaN(lat) && !double.IsNaN(lon)
        && lat is >= -90 and <= 90
        && lon is >= -180 and <= 180
        && !(lat == 0 && lon == 0);

    private void Load() {
        try {
            if (!File.Exists(_filePath)) return;
            string json = File.ReadAllText(_filePath);
            var loaded = JsonSerializer.Deserialize<List<RouteShapeRecord>>(json);
            if (loaded is null) return;
            foreach (var r in loaded) {
                if (!string.IsNullOrWhiteSpace(r.Key) && r.Points.Count >= 2) {
                    _shapes[r.Key] = r;
                }
            }
        } catch { /* ignore corrupted file */ }
    }

    private void SaveUnsafe() {
        try {
            string tmp = _filePath + ".tmp";
            File.WriteAllText(tmp, JsonSerializer.Serialize(_shapes.Values.ToList(), JsonOpts));
            File.Move(tmp, _filePath, overwrite: true);
        } catch { /* non-fatal */ }
    }
}
