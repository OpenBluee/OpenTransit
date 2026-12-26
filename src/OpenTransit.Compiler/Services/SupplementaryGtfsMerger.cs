using System.Globalization;
using System.IO.Compression;
using CsvHelper;
using CsvHelper.Configuration;
using OpenTransit.Compiler.Parsers;
using OpenTransit.Core;

namespace OpenTransit.Compiler.Services;

public static class SupplementaryGtfsMerger {
    const string JdfFeedUrl = "https://motis.obehy.cz/get-feeds/cz-jdf-filtered-gtfs.zip";

    public static async Task MergeMhdTrutnovAsync(
        string                     cacheDir,
        DateTime                   baseDate,
        CsvConfiguration           csvConfig,
        List<Stop>                 stops,
        List<StopMetadata>         stopMetadata,
        Dictionary<string, uint>   stopIdMap,
        Dictionary<string, string> childToParentMap,
        Dictionary<string, uint>   tripIdMap,
        Dictionary<uint, ulong>    tripServiceMasks,
        List<TripMetadata>         tripMetadata,
        List<Connection>           connections
    ) {
        Console.WriteLine("Checking supplementary CIS JDF feed for MHD Trutnov...");
        using ZipArchive jdfArchive = await GtfsFeedDownloader.EnsureFeedDownloadedAsync(
            JdfFeedUrl, cacheDir, zipFileName: "cz-jdf-gtfs.zip");

        // 1. Find MHD Trutnov routes (jdf:route:695211..695217)
        Dictionary<string, (string ShortName, string LongName, string AgencyName)> targetRoutes = new();
        Dictionary<string, string> agencies = new();

        if (jdfArchive.GetEntry("agency.txt") is { } agEntry) {
            using StreamReader sr = new(agEntry.Open());
            using CsvReader csv = new(sr, csvConfig);
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string id = csv.GetField("agency_id") ?? "";
                string name = csv.GetField("agency_name") ?? "";
                if (!string.IsNullOrEmpty(id)) agencies[id] = name;
            }
        }

        if (jdfArchive.GetEntry("routes.txt") is { } rtEntry) {
            using StreamReader sr = new(rtEntry.Open());
            using CsvReader csv = new(sr, csvConfig);
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string rid = csv.GetField("route_id") ?? "";
                if (!rid.StartsWith("jdf:route:69521", StringComparison.OrdinalIgnoreCase)) continue;
                string sn = (csv.GetField("route_short_name") ?? "").Trim();
                string ln = (csv.GetField("route_long_name") ?? "").Trim();
                string agId = csv.GetField("agency_id") ?? "";
                string agName = agencies.TryGetValue(agId, out string? an) && !string.IsNullOrWhiteSpace(an)
                    ? $"{an} (MHD Trutnov)"
                    : "MHD Trutnov";
                targetRoutes[rid] = (sn, ln, agName);
            }
        }

        if (targetRoutes.Count == 0) {
            Console.WriteLine("No MHD Trutnov routes found in supplementary JDF feed.");
            return;
        }

        // 2. Parse JDF service calendars
        Dictionary<string, ulong> jdfServices = CalendarParser.Parse(jdfArchive, baseDate, csvConfig);

        // 3. Parse MHD Trutnov trips
        Dictionary<string, uint> jdfTripMap = new();
        if (jdfArchive.GetEntry("trips.txt") is { } trEntry) {
            using StreamReader sr = new(trEntry.Open());
            using CsvReader csv = new(sr, csvConfig);
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string rid = csv.GetField("route_id") ?? "";
                if (!targetRoutes.TryGetValue(rid, out var rInfo)) continue;

                string tid = csv.GetField("trip_id") ?? "";
                string sid = csv.GetField("service_id") ?? "";
                if (string.IsNullOrEmpty(tid) || !jdfServices.TryGetValue(sid, out ulong mask) || mask == 0) continue;

                string headsign = NormalizeStopName(csv.GetField("trip_headsign") ?? "");
                if (string.IsNullOrWhiteSpace(headsign)) headsign = rInfo.LongName;
                string shortName = (csv.GetField("trip_short_name") ?? "").Trim();
                bool wheelchair = (csv.GetField("wheelchair_accessible") ?? "") == "1";

                uint newTripIdx = (uint)tripMetadata.Count;
                string uniqueTripKey = $"jdf|{tid}";
                tripIdMap[uniqueTripKey] = newTripIdx;
                jdfTripMap[tid] = newTripIdx;
                tripServiceMasks[newTripIdx] = mask;
                tripMetadata.Add(new TripMetadata(
                    Index:                newTripIdx,
                    GtfsTripId:           tid,
                    RouteId:              rid,
                    Headsign:             headsign,
                    ShortName:            shortName,
                    RouteShortName:       $"MHD {rInfo.ShortName}".Trim(),
                    RouteType:            3,
                    AgencyName:           rInfo.AgencyName,
                    WheelchairAccessible: wheelchair
                ));
            }
        }

        if (jdfTripMap.Count == 0) {
            Console.WriteLine("No active MHD Trutnov trips found.");
            return;
        }

        // 4. Collect stop_times for MHD Trutnov trips
        Dictionary<uint, List<(int Seq, string StopId, ushort ArrMin, ushort DepMin)>> tripStopTimes = new();
        HashSet<string> neededJdfStops = new();

        if (jdfArchive.GetEntry("stop_times.txt") is { } stEntry) {
            using StreamReader sr = new(stEntry.Open());
            using CsvReader csv = new(sr, csvConfig);
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string tid = csv.GetField("trip_id") ?? "";
                if (!jdfTripMap.TryGetValue(tid, out uint tripIdx)) continue;

                string jdfStopId = csv.GetField("stop_id") ?? "";
                if (string.IsNullOrEmpty(jdfStopId)) continue;
                if (!TryParseGtfsMinutes(csv.GetField("arrival_time"), out ushort arrMin)) continue;
                if (!TryParseGtfsMinutes(csv.GetField("departure_time"), out ushort depMin)) depMin = arrMin;
                int seq = int.TryParse(csv.GetField("stop_sequence"), out int sq) ? sq : 0;

                neededJdfStops.Add(jdfStopId);
                if (!tripStopTimes.TryGetValue(tripIdx, out var list)) {
                    list = [ ];
                    tripStopTimes[tripIdx] = list;
                }
                list.Add((seq, jdfStopId, arrMin, depMin));
            }
        }

        // 5. Build lookup of existing Spojenka stops in Trutnov area to reuse matching stops (no duplicates!)
        List<(uint Index, string NormName, float Lat, float Lon, string GtfsId)> trutnovExisting = [ ];
        for (int i = 0; i < stopMetadata.Count; i++) {
            StopMetadata s = stopMetadata[i];
            if (s.Latitude is >= 50.48f and <= 50.66f && s.Longitude is >= 15.80f and <= 16.05f) {
                trutnovExisting.Add((s.Index, CanonicalKey(s.Name), s.Latitude, s.Longitude, s.GtfsId));
            }
        }

        // Map JDF stop_id -> compiled stop index (grouping est:1/est:2 under one clean station stop per name)
        Dictionary<string, uint> jdfStopToIdx = new();
        Dictionary<string, uint> createdStationByNorm = new();
        int reusedStops = 0, addedStops = 0;

        if (jdfArchive.GetEntry("stops.txt") is { } stopsEntry) {
            using StreamReader sr = new(stopsEntry.Open());
            using CsvReader csv = new(sr, csvConfig);
            csv.Read(); csv.ReadHeader();
            while (csv.Read()) {
                string jdfStopId = csv.GetField("stop_id") ?? "";
                if (!neededJdfStops.Contains(jdfStopId)) continue;

                string rawName = csv.GetField("stop_name") ?? "";
                string cleanName = NormalizeStopName(rawName);
                string key = CanonicalKey(cleanName);
                float lat = float.TryParse(csv.GetField("stop_lat"), NumberStyles.Float, CultureInfo.InvariantCulture, out float la) ? la : 0f;
                float lon = float.TryParse(csv.GetField("stop_lon"), NumberStyles.Float, CultureInfo.InvariantCulture, out float lo) ? lo : 0f;

                // Try to match an existing Spojenka stop by canonical name or very close proximity + similar name
                uint? matchedIdx = null;
                double bestDist = double.MaxValue;
                foreach (var ex in trutnovExisting) {
                    if (ex.NormName == key) {
                        double d = QuickDistM(lat, lon, ex.Lat, ex.Lon);
                        if (d < 400.0 && d < bestDist) {
                            bestDist = d;
                            matchedIdx = ex.Index;
                        }
                    }
                }

                if (matchedIdx.HasValue) {
                    jdfStopToIdx[jdfStopId] = matchedIdx.Value;
                    reusedStops++;
                    continue;
                }

                // Otherwise reuse/create one clean station stop for this name
                if (createdStationByNorm.TryGetValue(key, out uint existingCreated)) {
                    jdfStopToIdx[jdfStopId] = existingCreated;
                    continue;
                }

                uint newIdx = (uint)stops.Count;
                string uniqueGtfsId = $"JDF_{jdfStopId}";
                stops.Add(new Stop(newIdx, lat, lon, 0, 0));
                stopMetadata.Add(new StopMetadata(
                    Index:           newIdx,
                    Latitude:        lat,
                    Longitude:       lon,
                    IsParentStation: true,
                    GtfsId:          uniqueGtfsId,
                    Name:            cleanName,
                    ParentGtfsId:    "",
                    ZoneId:          "I400",
                    PlatformCode:    ""
                ));
                stopIdMap[uniqueGtfsId] = newIdx;
                jdfStopToIdx[jdfStopId] = newIdx;
                createdStationByNorm[key] = newIdx;
                addedStops++;
            }
        }

        // 6. Synthesize Connections for MHD Trutnov trips and re-sort connections by DepartureTime
        int addedConns = 0;
        foreach ((uint tripIdx, var stList) in tripStopTimes) {
            if (stList.Count < 2) continue;
            stList.Sort((a, b) => a.Seq.CompareTo(b.Seq));

            // Set Headsign to actual last stop name if missing
            for (int i = 0; i < stList.Count - 1; i++) {
                var cur = stList[i];
                var nxt = stList[i + 1];
                if (!jdfStopToIdx.TryGetValue(cur.StopId, out uint depStopIdx)) continue;
                if (!jdfStopToIdx.TryGetValue(nxt.StopId, out uint arrStopIdx)) continue;
                if (depStopIdx == arrStopIdx) continue;
                if (nxt.ArrMin < cur.DepMin) continue;

                connections.Add(new Connection(
                    DepartureStopId: depStopIdx,
                    ArrivalStopId:   arrStopIdx,
                    DepartureTime:   cur.DepMin,
                    ArrivalTime:     nxt.ArrMin,
                    TripId:          tripIdx
                ));
                addedConns++;
            }
        }

        connections.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));

        Console.WriteLine(
            $"Merged MHD Trutnov: {targetRoutes.Count} routes, {jdfTripMap.Count} trips, " +
            $"{addedConns} connections (reused {reusedStops} stops, added {addedStops} new stops).");
    }

    static string NormalizeStopName(string s) {
        if (string.IsNullOrWhiteSpace(s)) return "";
        // Add space after comma when missing ("Trutnov,Hřbitov" -> "Trutnov, Hřbitov")
        string cleaned = System.Text.RegularExpressions.Regex.Replace(s.Trim(), @",(?!\s)", ", ");
        cleaned = System.Text.RegularExpressions.Regex.Replace(cleaned, @"\s+", " ");
        return cleaned;
    }

    static string CanonicalKey(string s) =>
        s.ToLowerInvariant()
         .Replace("aut.st.", "autobusová stanice")
         .Replace("aut. st.", "autobusová stanice")
         .Replace("žel.st.", "železniční stanice")
         .Replace("žel. st.", "železniční stanice")
         .Replace("hor.", "horní ")
         .Replace("dol.", "dolní ")
         .Replace(",", " ")
         .Replace(".", " ")
         .Replace("  ", " ")
         .Trim();

    static bool TryParseGtfsMinutes(string? timeStr, out ushort minutes) {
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

    static double QuickDistM(float lat1, float lon1, float lat2, float lon2) {
        if (lat1 == 0 || lat2 == 0) return 999999.0;
        double dLat = (lat2 - lat1) * 111320.0;
        double dLon = (lon2 - lon1) * 71500.0;
        return Math.Sqrt(dLat * dLat + dLon * dLon);
    }

    public static async Task MergeFullFeedAsync(
        string                     feedUrl,
        string                     zipFileName,
        string                     idPrefix,
        string                     label,
        string                     cacheDir,
        DateTime                   baseDate,
        CsvConfiguration           csvConfig,
        List<Stop>                 stops,
        List<StopMetadata>         stopMetadata,
        Dictionary<string, uint>   stopIdMap,
        Dictionary<string, string> childToParentMap,
        Dictionary<string, uint>   tripIdMap,
        Dictionary<uint, ulong>    tripServiceMasks,
        List<TripMetadata>         tripMetadata,
        List<Connection>           connections,
        Dictionary<(uint TripId, uint StopId), byte> stopFlags
    ) {
        try {
            Console.WriteLine($"[{label}] Merging supplementary GTFS feed...");
            using ZipArchive archive = await GtfsFeedDownloader.EnsureFeedDownloadedAsync(feedUrl, cacheDir, zipFileName);

            var (subStops, subStopMeta, subStopMap, subChildToParent) = StopParser.Parse(archive, csvConfig);
            Dictionary<string, ulong> subCalMasks = CalendarParser.Parse(archive, baseDate, csvConfig);
            var (subTripMap, subTripMasks, subTripMeta) = TripParser.Parse(archive, subCalMasks, csvConfig);
            Dictionary<(uint TripId, uint StopId), byte> subFlags = new();
            List<Connection> subConns = ConnectionParser.Parse(archive, subStopMap, subTripMap, csvConfig, subTripMeta, subFlags);

            uint stopOffset = (uint)stops.Count;
            uint tripOffset = (uint)tripMetadata.Count;

            for (int i = 0; i < subStops.Count; i++) {
                uint newIdx = stopOffset + (uint)i;
                stops.Add(subStops[i] with { Id = newIdx });
                StopMetadata sm = subStopMeta[i];
                string newGtfsId = idPrefix + sm.GtfsId;
                string newParent = string.IsNullOrEmpty(sm.ParentGtfsId) ? "" : idPrefix + sm.ParentGtfsId;
                stopMetadata.Add(sm with { Index = newIdx, GtfsId = newGtfsId, ParentGtfsId = newParent });
                stopIdMap[newGtfsId] = newIdx;
            }
            foreach ((string childId, string parentId) in subChildToParent) {
                childToParentMap[idPrefix + childId] = idPrefix + parentId;
            }

            for (int i = 0; i < subTripMeta.Count; i++) {
                uint oldTid = (uint)i;
                uint newTid = tripOffset + oldTid;
                TripMetadata tm = subTripMeta[i];
                string newTripGtfs = idPrefix + tm.GtfsTripId;
                tripMetadata.Add(tm with { Index = newTid, GtfsTripId = newTripGtfs, RouteId = idPrefix + tm.RouteId });
                tripIdMap[newTripGtfs] = newTid;
                if (subTripMasks.TryGetValue(oldTid, out ulong mask)) {
                    tripServiceMasks[newTid] = mask;
                }
            }

            foreach (Connection c in subConns) {
                connections.Add(c with {
                    DepartureStopId = c.DepartureStopId + stopOffset,
                    ArrivalStopId   = c.ArrivalStopId   + stopOffset,
                    TripId          = c.TripId          + tripOffset
                });
            }

            foreach (var ((tid, sid), fl) in subFlags) {
                stopFlags[(tid + tripOffset, sid + stopOffset)] = fl;
            }

            connections.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));
            Console.WriteLine($"[{label}] Merged +{subStops.Count:N0} stops, +{subTripMeta.Count:N0} trips, +{subConns.Count:N0} connections.");
        } catch (Exception ex) {
            Console.WriteLine($"[{label}] WARNING: supplementary merge failed: {ex.Message}");
        }
    }
}
