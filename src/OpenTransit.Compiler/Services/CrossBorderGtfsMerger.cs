using System.Globalization;
using System.IO.Compression;
using System.Text;
using CsvHelper;
using CsvHelper.Configuration;
using OpenTransit.Compiler.Parsers;
using OpenTransit.Core;

namespace OpenTransit.Compiler.Services;

/// <summary>
/// Merges international cross-border rail and coach trips from open European GTFS feeds
/// whenever at least one stop of the trip connects to an existing Czech station AND at least
/// one stop lies outside Czechia (e.g., Praha -> Bratislava, Wien, Budapest, Berlin, Kraków, München).
/// </summary>
public static class CrossBorderGtfsMerger {
    private sealed record FeedSpec(
        string Key,
        string Label,
        string Url,
        string ZipFileName,
        int    DefaultRouteType, // 2 = Rail, 3 = Bus
        bool   RailOnly
    );

    private static readonly FeedSpec[] CzFeeds = [
        new("hu_mav", "MÁV / EC-RJ Central Europe", "https://jbb.ghsq.de/gtfs/hu-m%C3%A1v_szem%C3%A9lysz%C3%A1ll%C3%ADt%C3%A1si_zrt..gtfs.zip", "intl-hu-mav-gtfs.zip", 2, true),
        new("de_fv",  "DB Fernverkehr / DELFI",     "https://download.gtfs.de/germany/fv_free/latest.zip",                                  "intl-de-fv-gtfs.zip",  2, true),
        new("pl_rail","PKP Intercity / Polish Rail","https://mkuran.pl/gtfs/polish_trains.zip",                                              "intl-pl-rail-gtfs.zip",2, true),
        new("eu_flix","FlixBus / FlixTrain EU",     "https://gtfs.gis.flix.tech/gtfs_generic_eu.zip",                                        "intl-eu-flix-gtfs.zip",3, false)
    ];

    private static readonly FeedSpec[] NlFeeds = [
        new("de_fv",  "DB Fernverkehr / ICE-IC-ES", "https://download.gtfs.de/germany/fv_free/latest.zip",                                  "intl-de-fv-gtfs.zip",  2, true),
        new("eu_es",  "Eurostar EU",                "https://jbb.ghsq.de/gtfs/eu-es.gtfs.zip",                                               "intl-eu-es-gtfs.zip",  2, true),
        new("eu_flix","FlixBus / FlixTrain EU",     "https://gtfs.gis.flix.tech/gtfs_generic_eu.zip",                                        "intl-eu-flix-gtfs.zip",3, false)
    ];

    public static async Task MergeAsync(
        string                     country,
        string                     cacheDir,
        DateTime                   baseDate,
        CsvConfiguration           csvConfig,
        List<Stop>                 stops,
        List<StopMetadata>         stopMetadata,
        Dictionary<string, uint>   stopIdMap,
        Dictionary<string, uint>   tripIdMap,
        Dictionary<uint, ulong>    tripServiceMasks,
        List<TripMetadata>         tripMetadata,
        List<Connection>           connections
    ) {
        FeedSpec[] feeds = country.Equals("nl", StringComparison.OrdinalIgnoreCase) ? NlFeeds : CzFeeds;
        string tzId = country.Equals("nl", StringComparison.OrdinalIgnoreCase) ? "Europe/Amsterdam" : "Europe/Prague";
        Console.WriteLine($"\n=== Merging Cross-Border International Feeds [{country.ToUpperInvariant()}] ===");

        // Build spatial grid index (0.05 deg cells ~ 3.5-5.5 km) over existing Czech stops
        // Prefer parent stations (or first clean stop) when matching international stations.
        int initialCzStopCount = stopMetadata.Count;
        Dictionary<(int gx, int gy), List<int>> czGrid = new();
        string[] czNormNames = new string[initialCzStopCount];
        for (int i = 0; i < initialCzStopCount; i++) {
            StopMetadata s = stopMetadata[i];
            if (s.Latitude == 0f || s.Longitude == 0f || string.IsNullOrWhiteSpace(s.Name)) continue;
            czNormNames[i] = NormalizeName(s.Name);
            var cell = GridCell(s.Latitude, s.Longitude);
            if (!czGrid.TryGetValue(cell, out var list)) {
                list = [ ];
                czGrid[cell] = list;
            }
            list.Add(i);
        }

        // Spatial grid for newly added foreign stops so multiple feeds share the same foreign station
        // (e.g., "Bratislava hl.st." from MÁV and DB Fernverkehr reuse one Stop index).
        Dictionary<(int gx, int gy), List<int>> foreignGrid = new();
        Dictionary<int, string> foreignNormNames = new();

        // Deduplicate identical cross-border trips across feeds & merge non-overlapping calendar masks
        // (e.g., FlixBus splits the same daily bus into separate Dec / Jan / Feb trip_ids!)
        Dictionary<(int RouteType, uint FirstStop, ushort DepMin, uint LastStop, ushort ArrMin), uint> seenTrips = new();

        int totalTripsAdded = 0;
        int totalConnsAdded = 0;
        int totalForeignStopsAdded = 0;

        foreach (FeedSpec feed in feeds) {
            try {
                Console.WriteLine($"[{feed.Key}] Loading {feed.Label}...");
                using ZipArchive archive = await GtfsFeedDownloader.EnsureFeedDownloadedAsync(
                    feed.Url, cacheDir, feed.ZipFileName, TimeSpan.FromHours(24));

                var (tripsAdded, connsAdded, foreignAdded) = MergeSingleFeed(
                    feed, archive, baseDate, tzId, csvConfig,
                    stops, stopMetadata, stopIdMap,
                    tripIdMap, tripServiceMasks, tripMetadata, connections,
                    czGrid, czNormNames, initialCzStopCount,
                    foreignGrid, foreignNormNames, seenTrips);

                totalTripsAdded += tripsAdded;
                totalConnsAdded += connsAdded;
                totalForeignStopsAdded += foreignAdded;
                Console.WriteLine($"[{feed.Key}] Added {tripsAdded:N0} cross-border trips, {connsAdded:N0} connections, {foreignAdded:N0} new foreign stops.");
            } catch (Exception ex) {
                Console.WriteLine($"[{feed.Key}] Warning: skipped feed ({ex.Message})");
            }
        }

        if (totalConnsAdded > 0) {
            connections.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));
        }

        Console.WriteLine($"=== Cross-Border Merge Total: +{totalTripsAdded:N0} trips, +{totalConnsAdded:N0} connections, +{totalForeignStopsAdded:N0} foreign stops ===\n");
    }

    private static (int TripsAdded, int ConnsAdded, int ForeignStopsAdded) MergeSingleFeed(
        FeedSpec                                                                                    feed,
        ZipArchive                                                                                  archive,
        DateTime                                                                                    baseDate,
        string                                                                                      localTzId,
        CsvConfiguration                                                                            csvConfig,
        List<Stop>                                                                 stops,
        List<StopMetadata>                                                         stopMetadata,
        Dictionary<string, uint>                                                   stopIdMap,
        Dictionary<string, uint>                                                   tripIdMap,
        Dictionary<uint, ulong>                                                    tripServiceMasks,
        List<TripMetadata>                                                         tripMetadata,
        List<Connection>                                                           connections,
        Dictionary<(int gx, int gy), List<int>>                                    czGrid,
        string[]                                                                   czNormNames,
        int                                                                        initialCzStopCount,
        Dictionary<(int gx, int gy), List<int>>                                    foreignGrid,
        Dictionary<int, string>                                                                     foreignNormNames,
        Dictionary<(int RouteType, uint FirstStop, ushort DepMin, uint LastStop, ushort ArrMin), uint> seenTrips
    ) {
        // 1. Parse feed stops & classify each stop as: MatchedCzech (existing CZ stop index) or Foreign
        Dictionary<string, (string Name, float Lat, float Lon, int? CzMatchIdx, bool IsForeign)> feedStops = new();
        if (archive.GetEntry("stops.txt") is not { } stopsEntry) return (0, 0, 0);

        using (StreamReader sr = new(stopsEntry.Open()))
        using (CsvReader csv = new(sr, csvConfig)) {
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string sid = (csv.GetField("stop_id") ?? "").Trim();
                if (string.IsNullOrEmpty(sid)) continue;
                string rawName = (csv.GetField("stop_name") ?? "").Trim();
                if (!float.TryParse(csv.GetField("stop_lat"), NumberStyles.Float, CultureInfo.InvariantCulture, out float lat) ||
                    !float.TryParse(csv.GetField("stop_lon"), NumberStyles.Float, CultureInfo.InvariantCulture, out float lon))
                    continue;
                if (lat == 0f && lon == 0f) continue;

                // Ignore virtual border-point markers like "Breclav(Gr)" or "Bohumin(Gr)"
                if (rawName.EndsWith("(Gr)", StringComparison.OrdinalIgnoreCase) ||
                    rawName.EndsWith(" st.hr.", StringComparison.OrdinalIgnoreCase) ||
                    rawName.EndsWith(" Gr.", StringComparison.OrdinalIgnoreCase))
                    continue;

                var (czIdx, minDistToCz) = FindMatchingCzechStop(rawName, lat, lon, stopMetadata, czGrid, czNormNames, initialCzStopCount);
                // Strictly foreign = at least 4 km away from any Czech stop (so nearby border towns don't look foreign unless truly abroad)
                bool isForeign = czIdx is null && minDistToCz > 4000.0;
                feedStops[sid] = (rawName, lat, lon, czIdx, isForeign);
            }
        }

        // 2. Parse calendars
        Dictionary<string, ulong> serviceMasks = CalendarParser.Parse(archive, baseDate, csvConfig);
        if (serviceMasks.Count == 0) return (0, 0, 0);

        // 3. Parse agencies (including agency_timezone!) & routes
        TimeZoneInfo localTz = TimeZoneInfo.TryFindSystemTimeZoneById(localTzId, out TimeZoneInfo? pTz)
            ? pTz
            : (TimeZoneInfo.TryFindSystemTimeZoneById("Central Europe Standard Time", out TimeZoneInfo? cTz) ? cTz : TimeZoneInfo.Local);
        int pragueUtcOffsetMin = (int)Math.Round(localTz.GetUtcOffset(baseDate.AddHours(12)).TotalMinutes);

        Dictionary<string, (string Name, int OffsetMin)> agencies = new();
        if (archive.GetEntry("agency.txt") is { } agEntry) {
            using StreamReader sr = new(agEntry.Open());
            using CsvReader csv = new(sr, csvConfig);
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string id = (csv.GetField("agency_id") ?? "").Trim();
                string name = (csv.GetField("agency_name") ?? "").Trim();
                string tzStr = (csv.GetField("agency_timezone") ?? "").Trim();
                int offsetMin = 0;
                if (tzStr.Equals("UTC", StringComparison.OrdinalIgnoreCase) ||
                    tzStr.Equals("Etc/UTC", StringComparison.OrdinalIgnoreCase) ||
                    tzStr.Equals("GMT", StringComparison.OrdinalIgnoreCase)) {
                    offsetMin = pragueUtcOffsetMin;
                }
                if (!string.IsNullOrEmpty(id)) agencies[id] = (name, offsetMin);
            }
        }

        Dictionary<string, (string ShortName, string LongName, int RouteType, string AgencyName, int TimeOffsetMin)> routes = new();
        if (archive.GetEntry("routes.txt") is not { } rtEntry) return (0, 0, 0);
        using (StreamReader sr = new(rtEntry.Open()))
        using (CsvReader csv = new(sr, csvConfig)) {
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string rid = (csv.GetField("route_id") ?? "").Trim();
                if (string.IsNullOrEmpty(rid)) continue;
                int rawRt = int.TryParse(csv.GetField("route_type"), out int rt) ? rt : feed.DefaultRouteType;
                int normRt = NormalizeRouteType(rawRt, feed.DefaultRouteType);
                if (feed.RailOnly && normRt != 2) continue;

                string sn = (csv.GetField("route_short_name") ?? "").Trim();
                string ln = (csv.GetField("route_long_name") ?? "").Trim();
                string agId = (csv.GetField("agency_id") ?? "").Trim();
                var agInfo = agencies.TryGetValue(agId, out var a) ? a : (Name: "", OffsetMin: 0);
                string agName = !string.IsNullOrWhiteSpace(agInfo.Name) ? agInfo.Name : feed.Label;
                routes[rid] = (sn, ln, normRt, agName, agInfo.OffsetMin);
            }
        }

        // 4. Parse active trips
        Dictionary<string, (string RouteId, ulong Mask, string Headsign, string ShortName, bool Wheelchair)> activeTrips = new();
        if (archive.GetEntry("trips.txt") is not { } trEntry) return (0, 0, 0);
        using (StreamReader sr = new(trEntry.Open()))
        using (CsvReader csv = new(sr, csvConfig)) {
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string tid = (csv.GetField("trip_id") ?? "").Trim();
                string rid = (csv.GetField("route_id") ?? "").Trim();
                string sid = (csv.GetField("service_id") ?? "").Trim();
                if (string.IsNullOrEmpty(tid) || !routes.ContainsKey(rid)) continue;
                if (!serviceMasks.TryGetValue(sid, out ulong mask) || mask == 0) continue;

                string headsign = (csv.GetField("trip_headsign") ?? "").Trim();
                string shortName = (csv.GetField("trip_short_name") ?? "").Trim();
                bool wheelchair = (csv.GetField("wheelchair_accessible") ?? "") == "1";
                activeTrips[tid] = (rid, mask, headsign, shortName, wheelchair);
            }
        }

        if (activeTrips.Count == 0) return (0, 0, 0);

        // 5. Stream stop_times.txt and group by trip_id, keeping ONLY trips that have >=1 Czech stop AND >=1 Foreign stop
        Dictionary<string, List<(int Seq, string StopId, ushort ArrMin, ushort DepMin)>> tripStops = new();
        HashSet<string> tripsWithCz = new();
        HashSet<string> tripsWithForeign = new();

        if (archive.GetEntry("stop_times.txt") is not { } stEntry) return (0, 0, 0);
        using (StreamReader sr = new(stEntry.Open()))
        using (CsvReader csv = new(sr, csvConfig)) {
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string tid = (csv.GetField("trip_id") ?? "").Trim();
                if (!activeTrips.TryGetValue(tid, out var trInfo)) continue;

                string sid = (csv.GetField("stop_id") ?? "").Trim();
                if (!feedStops.TryGetValue(sid, out var stInfo)) continue;
                if (!TryParseGtfsMinutes(csv.GetField("arrival_time"), out ushort rawArrMin)) continue;
                if (!TryParseGtfsMinutes(csv.GetField("departure_time"), out ushort rawDepMin)) rawDepMin = rawArrMin;
                int tzOff = routes[trInfo.RouteId].TimeOffsetMin;
                int adjArr = rawArrMin + tzOff;
                int adjDep = rawDepMin + tzOff;
                if (adjArr < 0 || adjArr > ushort.MaxValue || adjDep < 0 || adjDep > ushort.MaxValue) continue;
                ushort arrMin = (ushort)adjArr;
                ushort depMin = (ushort)adjDep;
                int seq = int.TryParse(csv.GetField("stop_sequence"), out int sq) ? sq : 0;

                if (stInfo.CzMatchIdx.HasValue) tripsWithCz.Add(tid);
                if (stInfo.IsForeign) tripsWithForeign.Add(tid);

                if (!tripStops.TryGetValue(tid, out var list)) {
                    list = [ ];
                    tripStops[tid] = list;
                }
                list.Add((seq, sid, arrMin, depMin));
            }
        }

        // Intersect: trips that touch BOTH Czechia AND abroad!
        tripsWithCz.IntersectWith(tripsWithForeign);
        if (tripsWithCz.Count == 0) return (0, 0, 0);

        // 6. Resolve stops & emit trips + connections
        Dictionary<string, uint> resolvedFeedStop = new();
        int tripsAdded = 0, connsAdded = 0, foreignStopsAdded = 0;

        foreach (string tid in tripsWithCz) {
            if (!tripStops.TryGetValue(tid, out var stList) || stList.Count < 2) continue;
            stList.Sort((a, b) => a.Seq.CompareTo(b.Seq));

            var tInfo = activeTrips[tid];
            var rInfo = routes[tInfo.RouteId];

            // Resolve every stop in this trip to either an existing Czech stop or a deduplicated foreign stop
            List<(uint StopIdx, ushort ArrMin, ushort DepMin)> resolvedStops = new(stList.Count);
            foreach (var item in stList) {
                if (!resolvedFeedStop.TryGetValue(item.StopId, out uint compiledIdx)) {
                    var fs = feedStops[item.StopId];
                    if (fs.CzMatchIdx.HasValue) {
                        compiledIdx = (uint)fs.CzMatchIdx.Value;
                    } else {
                        var (existingForeign, created) = GetOrCreateForeignStop(
                            feed.Key, item.StopId, fs.Name, fs.Lat, fs.Lon,
                            stops, stopMetadata, stopIdMap, foreignGrid, foreignNormNames);
                        compiledIdx = existingForeign;
                        if (created) foreignStopsAdded++;
                    }
                    resolvedFeedStop[item.StopId] = compiledIdx;
                }

                // Skip consecutive duplicate stops (e.g. two adjacent platforms of same station)
                if (resolvedStops.Count > 0 && resolvedStops[^1].StopIdx == compiledIdx) {
                    var prev = resolvedStops[^1];
                    resolvedStops[^1] = (prev.StopIdx, prev.ArrMin, Math.Max(prev.DepMin, item.DepMin));
                } else {
                    resolvedStops.Add((compiledIdx, item.ArrMin, item.DepMin));
                }
            }

            if (resolvedStops.Count < 2) continue;

            // Deduplicate identical cross-border trips across feeds; OR-merge calendar masks so
            // multi-month splits (e.g. FlixBus Dec + Jan + Feb) keep all active operating days!
            var sig = (rInfo.RouteType, resolvedStops[0].StopIdx, resolvedStops[0].DepMin, resolvedStops[^1].StopIdx, resolvedStops[^1].ArrMin);
            if (seenTrips.TryGetValue(sig, out uint existingTripIdx)) {
                tripServiceMasks[existingTripIdx] |= tInfo.Mask;
                continue;
            }

            // Build clean route short name & headsign
            string lastStopName = stopMetadata[(int)resolvedStops[^1].StopIdx].Name;
            string headsign = !string.IsNullOrWhiteSpace(tInfo.Headsign) ? tInfo.Headsign : lastStopName;
            string routeShort = rInfo.ShortName;
            string tripShort = tInfo.ShortName;
            if (string.IsNullOrWhiteSpace(routeShort) && !string.IsNullOrWhiteSpace(tripShort)) {
                routeShort = tripShort;
                tripShort = "";
            }
            if (string.IsNullOrWhiteSpace(routeShort)) {
                routeShort = rInfo.RouteType == 2 ? "EC" : "FlixBus";
            }

            uint newTripIdx = (uint)tripMetadata.Count;
            seenTrips[sig] = newTripIdx;
            string uniqueTripKey = $"{feed.Key}|{tid}";
            tripIdMap[uniqueTripKey] = newTripIdx;
            tripServiceMasks[newTripIdx] = tInfo.Mask;
            tripMetadata.Add(new TripMetadata(
                Index:                newTripIdx,
                GtfsTripId:           uniqueTripKey,
                RouteId:              $"{feed.Key}:{tInfo.RouteId}",
                Headsign:             headsign,
                ShortName:            tripShort,
                RouteShortName:       routeShort,
                RouteType:            rInfo.RouteType,
                AgencyName:           rInfo.AgencyName,
                WheelchairAccessible: tInfo.Wheelchair
            ));

            int legsForTrip = 0;
            for (int i = 0; i < resolvedStops.Count - 1; i++) {
                var cur = resolvedStops[i];
                var nxt = resolvedStops[i + 1];
                if (cur.StopIdx == nxt.StopIdx) continue;
                if (nxt.ArrMin < cur.DepMin) continue;

                connections.Add(new Connection(
                    DepartureStopId: cur.StopIdx,
                    ArrivalStopId:   nxt.StopIdx,
                    DepartureTime:   cur.DepMin,
                    ArrivalTime:     nxt.ArrMin,
                    TripId:          newTripIdx
                ));
                legsForTrip++;
                connsAdded++;
            }

            if (legsForTrip > 0) tripsAdded++;
        }

        return (tripsAdded, connsAdded, foreignStopsAdded);
    }

    private static (int? MatchedIdx, double MinDistM) FindMatchingCzechStop(
        string                                  rawName,
        float                                   lat,
        float                                   lon,
        List<StopMetadata>                      stopMetadata,
        Dictionary<(int gx, int gy), List<int>> czGrid,
        string[]                                czNormNames,
        int                                     initialCzStopCount
    ) {
        string targetNorm = NormalizeName(rawName);
        var (gx, gy) = GridCell(lat, lon);

        int? bestIdx = null;
        double bestScore = double.MaxValue;
        double minDist = double.MaxValue;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (!czGrid.TryGetValue((gx + dx, gy + dy), out var bucket)) continue;
                foreach (int idx in bucket) {
                    if (idx >= initialCzStopCount) continue;
                    StopMetadata s = stopMetadata[idx];
                    double d = QuickDistM(lat, lon, s.Latitude, s.Longitude);
                    if (d < minDist) minDist = d;
                    if (d > 900.0) continue;

                    // Strongly prefer exact/substring name match + parent stations
                    string czName = czNormNames[idx];
                    bool nameMatch = czName == targetNorm ||
                                     (targetNorm.Length >= 4 && (czName.Contains(targetNorm) || targetNorm.Contains(czName)));

                    // If distance > 350m, require a name match so we don't snap to a random bus stop nearby
                    if (d > 350.0 && !nameMatch) continue;

                    double score = d
                        - (nameMatch ? 300.0 : 0.0)
                        - (s.IsParentStation ? 120.0 : 0.0);

                    if (score < bestScore) {
                        bestScore = score;
                        bestIdx = idx;
                    }
                }
            }
        }

        return (bestIdx, minDist);
    }

    private static (uint StopIdx, bool Created) GetOrCreateForeignStop(
        string                                  feedKey,
        string                                  rawStopId,
        string                                  rawName,
        float                                   lat,
        float                                   lon,
        List<Stop>                              stops,
        List<StopMetadata>                      stopMetadata,
        Dictionary<string, uint>                stopIdMap,
        Dictionary<(int gx, int gy), List<int>> foreignGrid,
        Dictionary<int, string>                 foreignNormNames
    ) {
        string norm = NormalizeName(rawName);
        var (gx, gy) = GridCell(lat, lon);

        // Reuse an already-created foreign station within 400m with matching name (or 120m regardless)
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (!foreignGrid.TryGetValue((gx + dx, gy + dy), out var bucket)) continue;
                foreach (int idx in bucket) {
                    StopMetadata ex = stopMetadata[idx];
                    double d = QuickDistM(lat, lon, ex.Latitude, ex.Longitude);
                    if (d > 400.0) continue;
                    string exNorm = foreignNormNames.GetValueOrDefault(idx, "");
                    if (d <= 120.0 || exNorm == norm ||
                        (norm.Length >= 4 && (exNorm.Contains(norm) || norm.Contains(exNorm)))) {
                        return ((uint)idx, false);
                    }
                }
            }
        }

        uint newIdx = (uint)stops.Count;
        string uniqueGtfsId = $"INTL_{feedKey}_{rawStopId}";
        stops.Add(new Stop(newIdx, lat, lon, 0, 0));
        stopMetadata.Add(new StopMetadata(
            Index:           newIdx,
            GtfsId:          uniqueGtfsId,
            Name:            rawName.Trim(),
            Latitude:        lat,
            Longitude:       lon,
            IsParentStation: true,
            ParentGtfsId:    "",
            ZoneId:          "",
            PlatformCode:    ""
        ));
        stopIdMap[uniqueGtfsId] = newIdx;

        if (!foreignGrid.TryGetValue((gx, gy), out var list)) {
            list = [ ];
            foreignGrid[(gx, gy)] = list;
        }
        list.Add((int)newIdx);
        foreignNormNames[(int)newIdx] = norm;
        return (newIdx, true);
    }

    private static (int gx, int gy) GridCell(float lat, float lon) =>
        ((int)Math.Floor(lat / 0.05), (int)Math.Floor(lon / 0.05));

    private static int NormalizeRouteType(int gtfsRouteType, int fallback) => gtfsRouteType switch {
        2 or (>= 100 and <= 199) => 2, // Rail (EC, IC, ICE, RJ, EN, R, Os)
        3 or (>= 700 and <= 799) or 200 or 201 or 202 or 204 => 3, // Coach / Bus
        0 or (>= 900 and <= 999) => 0,
        1 or 400 or 401 or 402 => 1,
        _ => fallback
    };

    private static string NormalizeName(string s) {
        if (string.IsNullOrWhiteSpace(s)) return "";
        string formD = s.Normalize(NormalizationForm.FormD);
        StringBuilder sb = new(formD.Length);
        foreach (char ch in formD) {
            if (CharUnicodeInfo.GetUnicodeCategory(ch) != UnicodeCategory.NonSpacingMark) {
                sb.Append(char.ToLowerInvariant(ch));
            }
        }
        return sb.ToString()
            .Replace("hl. n.", "hl n")
            .Replace("hl.n.", "hl n")
            .Replace("hl. st.", "hl st")
            .Replace("hl.st.", "hl st")
            .Replace("hauptbahnhof", "hbf")
            .Replace("central station", "hbf")
            .Replace("(", " ")
            .Replace(")", " ")
            .Replace(",", " ")
            .Replace("-", " ")
            .Replace(".", " ")
            .Replace("  ", " ")
            .Trim();
    }

    private static bool TryParseGtfsMinutes(string? timeStr, out ushort minutes) {
        minutes = 0;
        if (string.IsNullOrWhiteSpace(timeStr)) return false;
        string[] parts = timeStr.Split(':');
        if (parts.Length < 2) return false;
        if (!int.TryParse(parts[0], out int h) || !int.TryParse(parts[1], out int m)) return false;
        int total = h * 60 + m;
        if (total < 0 || total > ushort.MaxValue) return false;
        minutes = (ushort)total;
        return true;
    }

    private static double QuickDistM(float lat1, float lon1, float lat2, float lon2) {
        if (lat1 == 0f || lat2 == 0f) return 999999.0;
        double dLat = (lat2 - lat1) * 111320.0;
        double dLon = (lon2 - lon1) * 111320.0 * Math.Cos(lat1 * Math.PI / 180.0);
        return Math.Sqrt(dLat * dLat + dLon * dLon);
    }
}

