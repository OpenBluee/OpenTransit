namespace OpenTransit.Core;

public readonly record struct PidFare(
    string  TariffName,
    string  Validity,
    decimal AppPriceCzk,
    decimal PaperPriceCzk);

public sealed record PidTariffResult(
    IReadOnlyList<string> Zones,
    int                   ZoneCount,
    bool                  IsPragueOnly,
    IReadOnlyList<PidFare> Fares);

public sealed record PidZonePolygon(
    string                        Zone,
    IReadOnlyList<IredoZonePoint> Polygon,
    IReadOnlyList<IredoZonePoint>? Hole     = null,
    bool                          IsActive = false);

public sealed record MetroStation(
    string Name,
    double Lat,
    double Lon);

public sealed record MetroLineGeometry(
    string                      Line,
    string                      Color,
    IReadOnlyList<MetroStation> Stations);

public static class PidTariffCalculator {
    static readonly string[] ZoneOrder = ["P", "0", "B", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13"];

    static readonly Dictionary<string, int> ZoneRank = ZoneOrder
        .Select((z, idx) => (z, idx))
        .ToDictionary(x => x.z, x => x.idx, StringComparer.OrdinalIgnoreCase);

    static readonly object                          CacheLock = new();
    static IReadOnlyList<PidZonePolygon>?           _cachedPidZones;
    static IReadOnlyList<MetroLineGeometry>?        _cachedMetroLines;

    static bool IsInPidRegion(StopMetadata s, string zone) {
        if (zone is "P" or "0" or "B") {
            return s.Latitude is >= 49.90f and <= 50.22f && s.Longitude is >= 14.20f and <= 14.75f;
        }
        return s.Latitude is >= 49.45f and <= 50.68f && s.Longitude is >= 13.40f and <= 15.65f;
    }

    public static IReadOnlyList<string> ExtractPidZones(StopMetadata stop) {
        if (string.IsNullOrWhiteSpace(stop.ZoneId)) return [ ];

        List<string> zones = [ ];
        foreach (string raw in stop.ZoneId.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)) {
            if (ZoneRank.ContainsKey(raw)) {
                string upper = raw.ToUpperInvariant();
                if (IsInPidRegion(stop, upper)) {
                    zones.Add(upper);
                }
            }
        }
        return zones;
    }

    public static PidTariffResult? CalculateForJourney(
        IReadOnlyList<JourneyLeg> tripLegs,
        MetadataContext           meta,
        int                       journeyDurationMinutes
    ) {
        int minRank = int.MaxValue;
        int maxRank = int.MinValue;
        bool hasAnyPid = false;

        foreach (JourneyLeg leg in tripLegs) {
            IReadOnlyList<string> depZones = ExtractPidZones(meta.GetStop(leg.DepartureStopId));
            IReadOnlyList<string> arrZones = ExtractPidZones(meta.GetStop(leg.ArrivalStopId));

            if (depZones.Count == 0 || arrZones.Count == 0) continue;
            hasAnyPid = true;

            foreach (string z in depZones.Concat(arrZones)) {
                int r = ZoneRank[z];
                if (r < minRank) minRank = r;
                if (r > maxRank) maxRank = r;
            }
        }

        if (!hasAnyPid || minRank > maxRank) return null;

        // If a stop has both P and 0/B (e.g. boundary stop 0,1,B,P), normalize Prague inner span:
        // P counts as 2 zones; 0 and B are Prague suburban overlap (1 each, or covered by P).
        bool touchesPrague = minRank <= ZoneRank["B"];
        int  outerMax      = maxRank >= ZoneRank["1"] ? (maxRank - ZoneRank["1"] + 1) : 0;
        int  outerMin      = minRank >= ZoneRank["1"] ? (minRank - ZoneRank["1"] + 1) : 0;

        bool isPragueOnly = maxRank <= ZoneRank["B"];
        int  zoneCount;
        List<string> traversedZones = [ ];

        if (isPragueOnly) {
            zoneCount = 2; // P = 2 zones
            traversedZones.Add("P");
        }
        else if (touchesPrague) {
            // P (2 zones) + outer zones 1..outerMax
            zoneCount = Math.Clamp(2 + outerMax, 2, 16);
            traversedZones.Add("P");
            for (int z = 1; z <= outerMax; z++) traversedZones.Add(z.ToString());
        }
        else {
            zoneCount = Math.Clamp(outerMax - outerMin + 1, 2, 16);
            for (int z = outerMin; z <= outerMax; z++) traversedZones.Add(z.ToString());
        }

        List<PidFare> fares = BuildFares(zoneCount, isPragueOnly, journeyDurationMinutes);
        return new(traversedZones, zoneCount, isPragueOnly, fares);
    }

    static List<PidFare> BuildFares(int zoneCount, bool isPragueOnly, int durationMinutes) {
        if (isPragueOnly) {
            // Official 2026 Prague PID fares
            return durationMinutes <= 30
                ? [
                    new("Plná (Praha 30 min)", "30 min", 36m, 39m),
                    new("Plná (Praha 90 min)", "90 min", 46m, 50m),
                    new("Zvýhodněná 6–18 / 60–65 (30 min)", "30 min", 18m, 19m),
                    new("Zvýhodněná 6–18 / 60–65 (90 min)", "90 min", 23m, 25m)
                ]
                : [
                    new("Plná (Praha 90 min)", "90 min", 46m, 50m),
                    new("Plná (Praha 30 min)", "30 min", 36m, 39m),
                    new("Zvýhodněná 6–18 / 60–65 (90 min)", "90 min", 23m, 25m),
                    new("Zvýhodněná 6–18 / 60–65 (30 min)", "30 min", 18m, 19m)
                ];
        }

        string validity = zoneCount switch {
            2 => "15 min",
            3 => "30 min",
            4 => "60 min",
            5 => "90 min",
            6 => "120 min",
            7 => "150 min",
            _ => "180 min"
        };

        decimal appFull   = zoneCount * 12m;
        decimal paperFull = zoneCount * 13m;
        decimal appHalf   = Math.Floor(appFull   / 2m);
        decimal paperHalf = Math.Floor(paperFull / 2m);

        List<PidFare> fares = [
            new($"Plná ({zoneCount} pásem)", validity, appFull, paperFull),
            new($"Zvýhodněná 50 % (student / 65+)", validity, appHalf, paperHalf)
        ];

        if (zoneCount <= 13) {
            decimal appQuarter   = Math.Floor(appFull   / 4m);
            decimal paperQuarter = Math.Floor(paperFull / 4m);
            fares.Add(new("Zvláštní 25 % (ZTP / 65+)", validity, appQuarter, paperQuarter));
        }

        return fares;
    }

    public static IReadOnlyList<PidZonePolygon> GetPidZonePolygons(
        MetadataContext       meta,
        IReadOnlySet<string>? activeZones = null
    ) {
        if (_cachedPidZones is null) {
            lock (CacheLock) {
                _cachedPidZones ??= BuildPidZonePolygons(meta);
            }
        }

        if (activeZones is null || activeZones.Count == 0) {
            return _cachedPidZones;
        }

        return _cachedPidZones
            .Select(z => z with { IsActive = activeZones.Contains(z.Zone) })
            .ToList();
    }

    static List<PidZonePolygon> BuildPidZonePolygons(MetadataContext meta) {
        Dictionary<string, List<IredoZonePoint>> byZone = new(StringComparer.OrdinalIgnoreCase);

        foreach (StopMetadata s in meta.Stops) {
            if (s.Latitude is < 49.45f or > 50.68f || s.Longitude is < 13.40f or > 15.65f) continue;

            foreach (string z in ExtractPidZones(s)) {
                string key = z is "0" or "B" ? "P" : z;
                if (!byZone.TryGetValue(key, out List<IredoZonePoint>? list)) {
                    list = [ ];
                    byZone[key] = list;
                }
                list.Add(new(s.Latitude, s.Longitude));
            }
        }

        List<PidZonePolygon> result = [ ];
        IReadOnlyList<IredoZonePoint>? prevHull = null;
        foreach (string z in ZoneOrder) {
            if (z is "0" or "B") continue;
            if (!byZone.TryGetValue(z, out List<IredoZonePoint>? pts) || pts.Count < 3) continue;

            List<IredoZonePoint> hull = ComputeConvexHull(pts);
            if (hull.Count >= 3) {
                result.Add(new(z, hull, prevHull));
                prevHull = hull;
            }
        }

        return result;
    }

    static List<IredoZonePoint> ComputeConvexHull(List<IredoZonePoint> points) {
        List<IredoZonePoint> sorted = points
            .Distinct()
            .OrderBy(p => p.Lon)
            .ThenBy(p => p.Lat)
            .ToList();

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

    static readonly System.Collections.Concurrent.ConcurrentDictionary<string, IReadOnlyList<MetroLineGeometry>> _metroByCountry = new(StringComparer.OrdinalIgnoreCase);

    public static IReadOnlyList<MetroLineGeometry> GetMetroLines(TimetableContext ctx) =>
        GetMetroLinesForCountry(ctx, "cz");

    public static IReadOnlyList<MetroLineGeometry> GetDutchMetroLines(TimetableContext ctx) =>
        GetMetroLinesForCountry(ctx, "nl");

    public static IReadOnlyList<MetroLineGeometry> GetMetroLinesForCountry(TimetableContext ctx, string countryCode) {
        string key = string.IsNullOrWhiteSpace(countryCode) ? "cz" : countryCode.Trim().ToLowerInvariant();
        return _metroByCountry.GetOrAdd(key, code => code switch {
            "nl" => BuildMetroLines(ctx, [
                ("50", "#00ff66"),
                ("51", "#ff5514"),
                ("52", "#008cff"),
                ("53", "#ff002b"),
                ("54", "#ffd000"),
                ("A",  "#00ff66"),
                ("B",  "#ffd000"),
                ("C",  "#ff002b"),
                ("D",  "#008cff"),
                ("E",  "#0044ff")
            ], [1, 401]),
            "ch" => BuildMetroLines(ctx, [
                ("M1", "#008cff"),
                ("M2", "#ff002b")
            ], [1, 401]),
            "dk" => BuildMetroLines(ctx, [
                ("M1", "#00ff66"),
                ("M2", "#ffd000"),
                ("M3", "#ff002b"),
                ("M4", "#008cff")
            ], [1, 401]),
            "lu" => BuildMetroLines(ctx, [
                ("T1", "#ff002b")
            ], [0, 1, 401]),
            "ee" => BuildMetroLines(ctx, [
                ("T1", "#008cff"),
                ("T2", "#00ff66"),
                ("T3", "#ff002b"),
                ("T4", "#ff5514"),
                ("T5", "#ffd000"),
                ("T6", "#0044ff")
            ], [0, 1, 401]),
            "ie" => BuildMetroLines(ctx, [
                ("Red",   "#ff002b"),
                ("Green", "#00ff66")
            ], [0, 1, 401]),
            _ => BuildMetroLines(ctx, [
                ("A", "#00ff66"),
                ("B", "#ffd000"),
                ("C", "#ff002b")
            ], [1, 401])
        });
    }

    static List<MetroLineGeometry> BuildMetroLines(TimetableContext ctx, (string Line, string Color)[] defs, int[] allowedRouteTypes) {
        MetadataContext? meta = ctx.Metadata;
        if (meta is null) return [ ];

        HashSet<string> wantedLines = new(defs.Select(d => d.Line), StringComparer.OrdinalIgnoreCase);
        HashSet<int> allowedTypes = new(allowedRouteTypes);
        Dictionary<string, (uint TripId, int Count)> bestTripByLine = new(StringComparer.OrdinalIgnoreCase);
        ReadOnlySpan<Connection> connections = ctx.Connections.Span;

        // Count connections per metro trip to pick a full-length representative trip for each line
        Dictionary<uint, int> tripConnCounts = new();
        for (int i = 0; i < connections.Length; i++) {
            uint tid = connections[i].TripId;
            TripMetadata tr = meta.GetTrip(tid);
            if (!allowedTypes.Contains(tr.RouteType)) continue;
            if (!wantedLines.Contains(tr.RouteShortName)) continue;

            tripConnCounts[tid] = tripConnCounts.GetValueOrDefault(tid) + 1;
        }

        foreach ((uint tid, int count) in tripConnCounts) {
            string line = meta.GetTrip(tid).RouteShortName;
            if (!bestTripByLine.TryGetValue(line, out var cur) || count > cur.Count) {
                bestTripByLine[line] = (tid, count);
            }
        }

        List<MetroLineGeometry> lines = [ ];

        foreach ((string line, string color) in defs) {
            if (!bestTripByLine.TryGetValue(line, out var best)) continue;

            List<Connection> conns = [ ];
            for (int i = 0; i < connections.Length; i++) {
                if (connections[i].TripId == best.TripId) {
                    conns.Add(connections[i]);
                }
            }
            conns.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));
            if (conns.Count == 0) continue;

            List<MetroStation> stations = new(conns.Count + 1);
            StopMetadata first = meta.GetStop(conns[0].DepartureStopId);
            stations.Add(new(first.Name, first.Latitude, first.Longitude));

            foreach (Connection c in conns) {
                StopMetadata s = meta.GetStop(c.ArrivalStopId);
                stations.Add(new(s.Name, s.Latitude, s.Longitude));
            }

            lines.Add(new(line, color, stations));
        }

        return lines;
    }
}

