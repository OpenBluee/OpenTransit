using System.Globalization;
using System.Text.Json;
using OpenTransit.Core;

namespace OpenTransit.Compiler.Services;

/// <summary>
/// Stitches foreign extensions (Břeclav -> Wien -> Győr -> Budapest and Břeclav -> Bratislava -> Žilina,
/// plus inbound legs before Břeclav) directly onto existing Czech RegioJet train trips (RJ 1030..1053)
/// using RegioJet's official public timetable API so every Praha-Brno RegioJet is a single unbroken train.
/// </summary>
public static class RegioJetTrainStitcher {
    const string LocationsUrl = "https://brn-ybus-pubapi.sa.cz/restapi/consts/locations";
    const string BrnoLineUrl  = "https://brn-ybus-pubapi.sa.cz/restapi/consts/timetables/VLAK_BRNO/260";

    private sealed record RjStationInfo(long Id, string Name, float Lat, float Lon);
    private sealed record RjStopTime(long StationId, ushort ArrMin, ushort DepMin);

    public static async Task StitchAsync(
        string                   cacheDir,
        DateTime                 baseDate,
        List<Stop>               stops,
        List<StopMetadata>       stopMetadata,
        Dictionary<string, uint> stopIdMap,
        List<TripMetadata>       tripMetadata,
        List<Connection>         connections
    ) {
        try {
            Console.WriteLine("=== Stitching full cross-border RegioJet trains (Praha-Brno-Wien-Budapest / Bratislava) ===");
            Directory.CreateDirectory(cacheDir);

            string locJson = await FetchCachedJsonAsync(LocationsUrl, Path.Combine(cacheDir, "regiojet-locations.json"));
            string ttJson  = await FetchCachedJsonAsync(BrnoLineUrl,  Path.Combine(cacheDir, "regiojet-vlak-brno.json"));
            if (string.IsNullOrWhiteSpace(locJson) || string.IsNullOrWhiteSpace(ttJson)) return;

            Dictionary<long, RjStationInfo> stationMap = ParseLocations(locJson);
            Dictionary<string, List<RjStopTime>> rjTimetables = ParseBestTimetables(ttJson, baseDate);
            if (rjTimetables.Count == 0) return;

            // Index existing connections by TripId for RegioJet rail trips
            Dictionary<uint, List<Connection>> connsByTrip = new();
            HashSet<uint> rjTripIds = new();
            for (int i = 0; i < tripMetadata.Count; i++) {
                TripMetadata tm = tripMetadata[i];
                if (tm.RouteType != 2 && tm.RouteType is not (>= 100 and <= 199)) continue;
                if (!tm.AgencyName.Contains("RegioJet", StringComparison.OrdinalIgnoreCase)) continue;
                string num = ExtractTrainNum(tm.ShortName, tm.RouteShortName);
                if (!string.IsNullOrEmpty(num) && rjTimetables.ContainsKey(num)) {
                    rjTripIds.Add((uint)i);
                }
            }
            if (rjTripIds.Count == 0) {
                Console.WriteLine("[RegioJet] No matching CZ RegioJet trips found to stitch.");
                return;
            }

            foreach (Connection c in connections) {
                if (!rjTripIds.Contains(c.TripId)) continue;
                if (!connsByTrip.TryGetValue(c.TripId, out var list)) {
                    list = [ ];
                    connsByTrip[c.TripId] = list;
                }
                list.Add(c);
            }

            int stitchedTrips = 0;
            int addedConns = 0;
            int addedStops = 0;

            uint ResolveOrCreateStop(RjStationInfo st) {
                // Reuse any existing stop within 1.2 km (e.g. Wien Hbf, Bratislava hl.st., Budapest-Kelenföld from MÁV/CZ)
                int bestIdx = -1;
                double bestDist = 1200.0;
                for (int i = 0; i < stopMetadata.Count; i++) {
                    StopMetadata sm = stopMetadata[i];
                    if (sm.Latitude == 0f && sm.Longitude == 0f) continue;
                    double d = QuickDistM(st.Lat, st.Lon, sm.Latitude, sm.Longitude);
                    if (d < bestDist) {
                        bestDist = d;
                        bestIdx = i;
                    }
                }
                if (bestIdx >= 0) return (uint)bestIdx;

                uint newIdx = (uint)stops.Count;
                string gtfsId = $"rj:{st.Id}";
                stops.Add(new Stop(newIdx, st.Lat, st.Lon, TransferOffset: 0, TransferCount: 0));
                stopMetadata.Add(new StopMetadata(newIdx, gtfsId, st.Name, st.Lat, st.Lon, false, "", "", ""));
                stopIdMap[gtfsId] = newIdx;
                addedStops++;
                return newIdx;
            }

            foreach (uint tid in rjTripIds) {
                if (!connsByTrip.TryGetValue(tid, out var tripConns) || tripConns.Count == 0) continue;
                tripConns.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));

                TripMetadata tm = tripMetadata[(int)tid];
                string num = ExtractTrainNum(tm.ShortName, tm.RouteShortName);
                if (!rjTimetables.TryGetValue(num, out List<RjStopTime>? fullStops) || fullStops.Count < 2) continue;

                // Find Břeclav in RegioJet's full stop list
                int rjBreclavIdx = fullStops.FindIndex(s =>
                    stationMap.TryGetValue(s.StationId, out var info) &&
                    info.Name.Contains("Břeclav", StringComparison.OrdinalIgnoreCase));
                if (rjBreclavIdx < 0) continue;

                Connection firstConn = tripConns[0];
                Connection lastConn  = tripConns[^1];
                string firstName = stopMetadata[(int)firstConn.DepartureStopId].Name;
                string lastName  = stopMetadata[(int)lastConn.ArrivalStopId].Name;

                bool endsAtBreclav   = lastName.Contains("Břeclav", StringComparison.OrdinalIgnoreCase);
                bool startsAtBreclav = firstName.Contains("Břeclav", StringComparison.OrdinalIgnoreCase);

                if (endsAtBreclav && rjBreclavIdx < fullStops.Count - 1) {
                    // Outbound: append foreign stops after Břeclav onto this exact TripId
                    uint prevStopId = lastConn.ArrivalStopId;
                    ushort prevDep  = Math.Max(lastConn.ArrivalTime, fullStops[rjBreclavIdx].DepMin);

                    for (int k = rjBreclavIdx + 1; k < fullStops.Count; k++) {
                        if (!stationMap.TryGetValue(fullStops[k].StationId, out var stInfo)) continue;
                        uint nextStopId = ResolveOrCreateStop(stInfo);
                        ushort arr = fullStops[k].ArrMin;
                        if (arr < prevDep) arr = (ushort)(arr + 1440);
                        connections.Add(new Connection(prevStopId, nextStopId, prevDep, arr, tid));
                        addedConns++;
                        prevStopId = nextStopId;
                        ushort nextDep = fullStops[k].DepMin;
                        if (nextDep < arr) nextDep = (ushort)(nextDep + 1440);
                        prevDep = nextDep;
                    }

                    // Update headsign to real final destination
                    if (stationMap.TryGetValue(fullStops[^1].StationId, out var destInfo)) {
                        tripMetadata[(int)tid] = tm with { Headsign = CleanStationDisplayName(destInfo.Name) };
                    }
                    stitchedTrips++;
                } else if (startsAtBreclav && rjBreclavIdx > 0) {
                    // Inbound: prepend foreign stops before Břeclav onto this exact TripId
                    uint[] resolvedIds = new uint[rjBreclavIdx + 1];
                    for (int k = 0; k < rjBreclavIdx; k++) {
                        if (!stationMap.TryGetValue(fullStops[k].StationId, out var stInfo)) continue;
                        resolvedIds[k] = ResolveOrCreateStop(stInfo);
                    }
                    resolvedIds[rjBreclavIdx] = firstConn.DepartureStopId;

                    for (int k = 0; k < rjBreclavIdx; k++) {
                        ushort dep = fullStops[k].DepMin;
                        ushort arr = k + 1 == rjBreclavIdx
                            ? Math.Min(firstConn.DepartureTime, fullStops[k + 1].ArrMin)
                            : fullStops[k + 1].ArrMin;
                        if (arr < dep) arr = (ushort)(arr + 1440);
                        connections.Add(new Connection(resolvedIds[k], resolvedIds[k + 1], dep, arr, tid));
                        addedConns++;
                    }
                    stitchedTrips++;
                }
            }

            if (addedConns > 0) {
                connections.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));
            }
            Console.WriteLine($"[RegioJet] Stitched {stitchedTrips:N0} full international trains (+{addedConns:N0} foreign segments, +{addedStops:N0} new stations).");
        } catch (Exception ex) {
            Console.WriteLine($"[RegioJet] WARNING: stitch skipped ({ex.Message})");
        }
    }

    static async Task<string> FetchCachedJsonAsync(string url, string cachePath) {
        if (File.Exists(cachePath) && File.GetLastWriteTimeUtc(cachePath) > DateTime.UtcNow.AddHours(-24)) {
            return await File.ReadAllTextAsync(cachePath);
        }
        using HttpClient http = new() { Timeout = TimeSpan.FromSeconds(20) };
        http.DefaultRequestHeaders.UserAgent.ParseAdd("Mozilla/5.0");
        http.DefaultRequestHeaders.Add("X-Lang", "cs");
        http.DefaultRequestHeaders.Add("X-Application-Origin", "WEB");
        string body = await http.GetStringAsync(url);
        await File.WriteAllTextAsync(cachePath, body);
        return body;
    }

    static Dictionary<long, RjStationInfo> ParseLocations(string json) {
        Dictionary<long, RjStationInfo> map = new();
        using JsonDocument doc = JsonDocument.Parse(json);
        if (doc.RootElement.ValueKind != JsonValueKind.Array) return map;
        foreach (JsonElement country in doc.RootElement.EnumerateArray()) {
            if (!country.TryGetProperty("cities", out var cities) || cities.ValueKind != JsonValueKind.Array) continue;
            foreach (JsonElement city in cities.EnumerateArray()) {
                string cityName = city.TryGetProperty("name", out var cn) ? (cn.GetString() ?? "") : "";
                if (!city.TryGetProperty("stations", out var stArr) || stArr.ValueKind != JsonValueKind.Array) continue;
                foreach (JsonElement s in stArr.EnumerateArray()) {
                    if (!s.TryGetProperty("id", out var idEl) || !idEl.TryGetInt64(out long id)) continue;
                    string full = s.TryGetProperty("fullname", out var fn) && fn.ValueKind == JsonValueKind.String
                        ? (fn.GetString() ?? "")
                        : "";
                    string shortN = s.TryGetProperty("name", out var sn) && sn.ValueKind == JsonValueKind.String
                        ? (sn.GetString() ?? "")
                        : "";
                    string name = !string.IsNullOrWhiteSpace(full) ? full : $"{cityName} - {shortN}".Trim(' ', '-');
                    float lat = s.TryGetProperty("latitude", out var la) && la.ValueKind == JsonValueKind.Number ? la.GetSingle() : 0f;
                    float lon = s.TryGetProperty("longitude", out var lo) && lo.ValueKind == JsonValueKind.Number ? lo.GetSingle() : 0f;
                    map[id] = new RjStationInfo(id, CleanStationDisplayName(name), lat, lon);
                }
            }
        }
        return map;
    }

    static Dictionary<string, List<RjStopTime>> ParseBestTimetables(string json, DateTime baseDate) {
        Dictionary<string, (List<RjStopTime> Stops, int Score)> bestByNum = new(StringComparer.Ordinal);
        using JsonDocument doc = JsonDocument.Parse(json);
        if (doc.RootElement.ValueKind != JsonValueKind.Array) return new();

        foreach (JsonElement item in doc.RootElement.EnumerateArray()) {
            string code = item.TryGetProperty("connectionCode", out var cc) && cc.ValueKind == JsonValueKind.String
                ? (cc.GetString() ?? "").Trim()
                : "";
            string num = ExtractTrainNum(code, "");
            if (string.IsNullOrEmpty(num)) continue;

            bool validNow = false;
            if (item.TryGetProperty("validFrom", out var vf) && item.TryGetProperty("validTo", out var vt) &&
                DateTime.TryParseExact(vf.GetString(), "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out DateTime dFrom) &&
                DateTime.TryParseExact(vt.GetString(), "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out DateTime dTo)) {
                validNow = baseDate.Date >= dFrom.Date && baseDate.Date <= dTo.Date;
            }

            if (!item.TryGetProperty("stations", out var stArr) || stArr.ValueKind != JsonValueKind.Array) continue;
            List<RjStopTime> active = [ ];
            foreach (JsonElement st in stArr.EnumerateArray()) {
                string arrStr = st.TryGetProperty("arrival", out var a) && a.ValueKind == JsonValueKind.String ? (a.GetString() ?? "") : "";
                string depStr = st.TryGetProperty("departure", out var d) && d.ValueKind == JsonValueKind.String ? (d.GetString() ?? "") : "";
                if (string.IsNullOrWhiteSpace(arrStr) && string.IsNullOrWhiteSpace(depStr)) continue;
                if (!st.TryGetProperty("stationId", out var sidEl) || !sidEl.TryGetInt64(out long sid)) continue;

                ushort arr = TryParseTimeMin(arrStr, out ushort am) ? am : (TryParseTimeMin(depStr, out ushort dm1) ? dm1 : (ushort)0);
                ushort dep = TryParseTimeMin(depStr, out ushort dm) ? dm : arr;
                active.Add(new RjStopTime(sid, arr, dep));
            }
            if (active.Count < 2) continue;

            int score = (validNow ? 1000 : 0) + active.Count * 10;
            if (!bestByNum.TryGetValue(num, out var cur) || score > cur.Score) {
                bestByNum[num] = (active, score);
            }
        }

        return bestByNum.ToDictionary(kv => kv.Key, kv => kv.Value.Stops, StringComparer.Ordinal);
    }

    static string ExtractTrainNum(string? shortName, string? routeShortName) {
        foreach (string? src in new[] { shortName, routeShortName }) {
            if (string.IsNullOrWhiteSpace(src)) continue;
            string digits = new(src.Where(char.IsDigit).ToArray());
            if (digits.Length == 4 && digits.StartsWith("10", StringComparison.Ordinal)) return digits;
        }
        return "";
    }

    static bool TryParseTimeMin(string s, out ushort mins) {
        mins = 0;
        if (string.IsNullOrWhiteSpace(s) || s.Length < 5) return false;
        if (!int.TryParse(s[0..2], out int h) || !int.TryParse(s[3..5], out int m)) return false;
        mins = (ushort)(h * 60 + m);
        return true;
    }

    static string CleanStationDisplayName(string s) =>
        s.Replace(" - hl.n.", " hl.n.")
         .Replace(" - hl.st.", " hl.st.")
         .Replace(" - Hbf", " Hbf")
         .Replace(" - žst.", "")
         .Replace(" - nádraží", "")
         .Trim();

    static double QuickDistM(float lat1, float lon1, float lat2, float lon2) {
        double dLat = (lat2 - lat1) * 111320.0;
        double dLon = (lon2 - lon1) * 73500.0;
        return Math.Sqrt(dLat * dLat + dLon * dLon);
    }
}

