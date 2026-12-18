using System.Text.RegularExpressions;

namespace OpenTransit.Core;

public readonly record struct IdsJmkFare(
    string  TariffName,
    string  Validity,
    decimal PriceCzk);

public sealed record IdsJmkTariffResult(
    IReadOnlyList<string>     Zones,
    int                       ZoneCount,
    bool                      IsBrnoOnly,
    IReadOnlyList<IdsJmkFare> Fares);

public sealed record IdsJmkZonePolygon(
    string                        Zone,
    IReadOnlyList<IredoZonePoint> Polygon,
    bool                          IsActive = false);

public static partial class IdsJmkTariffCalculator {
    static readonly object                            CacheLock = new();
    static IReadOnlyList<IdsJmkZonePolygon>?          _cachedZones;

    public static IReadOnlyList<string> ExtractIdsJmkZones(StopMetadata stop) {
        List<string> zones = [ ];

        if (!string.IsNullOrWhiteSpace(stop.ZoneId)) {
            foreach (string raw in stop.ZoneId.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)) {
                if (raw.StartsWith('B') &&
                    raw.Length > 1 &&
                    raw.AsSpan(1).IndexOfAnyExceptInRange('0', '9') < 0) {
                    zones.Add(raw[1..]);
                }
            }
        }

        if (zones.Count == 0 && !string.IsNullOrEmpty(stop.GtfsId)) {
            Match m = GtfsZoneRegex().Match(stop.GtfsId);
            if (m.Success) zones.Add(m.Groups[1].Value);
        }

        return zones;
    }

    public static IdsJmkTariffResult? CalculateForStops(
        IReadOnlyList<(StopMetadata Stop, ushort Time)> stops
    ) {
        if (stops.Count < 2) return null;

        HashSet<string> traversed = [ ];
        int firstIdx = -1;
        int lastIdx  = -1;

        for (int i = 0; i < stops.Count; i++) {
            IReadOnlyList<string> z = ExtractIdsJmkZones(stops[i].Stop);
            if (z.Count == 0) continue;

            if (firstIdx == -1) firstIdx = i;
            lastIdx = i;
            traversed.Add(z[0]);
        }

        if (firstIdx < 0 || lastIdx <= firstIdx || traversed.Count == 0) return null;

        int  duration   = Math.Max(1, stops[lastIdx].Time - stops[firstIdx].Time);
        bool isBrnoOnly = traversed.All(z => z is "100" or "101");

        if (isBrnoOnly && traversed.Count == 1) {
            // Brno 100+101 is always a 2-zone minimum ticket
            traversed.Add(traversed.Contains("100") ? "101" : "100");
        }

        int zoneCount = Math.Max(2, traversed.Count);
        List<string> orderedZones = traversed.OrderBy(z => int.TryParse(z, out int n) ? n : int.MaxValue).ToList();

        List<IdsJmkFare> fares = BuildFares(zoneCount, isBrnoOnly, duration);
        return new(orderedZones, zoneCount, isBrnoOnly, fares);
    }

    static List<IdsJmkFare> BuildFares(int zoneCount, bool isBrnoOnly, int durationMinutes) {
        if (zoneCount == 2) {
            if (isBrnoOnly && durationMinutes <= 15) {
                return [
                    new("Plná (2 zóny, 15 min)", "15 min", 20m),
                    new("Plná (2 zóny, 60 min)", "60 min", 25m)
                ];
            }

            return [
                new("Plná (2 zóny, 60 min)", "60 min", 25m),
                new("Plná (2 zóny, 15 min)", "15 min", 20m)
            ];
        }

        string validity = zoneCount switch {
            <= 4 => "90 min",
            <= 6 => "120 min",
            <= 8 => "150 min",
            _    => "180 min"
        };

        decimal price = 25m + (zoneCount - 2) * 8m;
        return [new($"Plná ({zoneCount} zón)", validity, price)];
    }

    public static IReadOnlyList<IdsJmkZonePolygon> GetZonePolygons(
        MetadataContext       meta,
        IReadOnlySet<string>? activeZones = null
    ) {
        if (_cachedZones is null) {
            lock (CacheLock) {
                _cachedZones ??= BuildZonePolygons(meta);
            }
        }

        if (activeZones is null || activeZones.Count == 0) {
            return _cachedZones;
        }

        return _cachedZones
            .Select(z => z with { IsActive = activeZones.Contains(z.Zone) })
            .ToList();
    }

    static List<IdsJmkZonePolygon> BuildZonePolygons(MetadataContext meta) {
        Dictionary<string, List<IredoZonePoint>> byZone = new();

        foreach (StopMetadata s in meta.Stops) {
            if (s.Latitude is < 48.5f or > 49.7f || s.Longitude is < 15.5f or > 17.7f) continue;

            foreach (string z in ExtractIdsJmkZones(s)) {
                if (!byZone.TryGetValue(z, out List<IredoZonePoint>? list)) {
                    list = [ ];
                    byZone[z] = list;
                }
                list.Add(new(s.Latitude, s.Longitude));
            }
        }

        List<IdsJmkZonePolygon> result = [ ];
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

    [GeneratedRegex(@"\.ZB(\d+)", RegexOptions.CultureInvariant)]
    private static partial Regex GtfsZoneRegex();
}

