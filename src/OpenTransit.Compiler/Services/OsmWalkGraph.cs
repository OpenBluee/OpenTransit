using System.Collections.Concurrent;
using System.Diagnostics;
using OsmSharp;
using OsmSharp.Streams;
using OpenTransit.Core;

namespace OpenTransit.Compiler.Services;

public sealed class OsmWalkGraph {
    private static readonly HashSet<string> WalkableHighways = new(StringComparer.OrdinalIgnoreCase) {
        "footway", "path", "pedestrian", "steps", "living_street", "residential",
        "unclassified", "tertiary", "tertiary_link", "secondary", "secondary_link",
        "primary", "primary_link", "service", "track", "cycleway", "bridleway",
        "corridor", "road", "platform", "crossing"
    };

    private const double MetersPerDegLat = 111320.0;
    private const double MaxSnapMeters   = 150.0;

    private readonly float[]  _lat;
    private readonly float[]  _lon;
    private readonly int[]    _adjOffset;
    private readonly int[]    _adjTo;
    private readonly ushort[] _adjDist;
    private readonly Dictionary<(int, int), List<int>> _nodeGrid;
    private readonly double _snapCellLat;
    private readonly double _snapCellLon;

    private OsmWalkGraph(
        float[] lat, float[] lon,
        int[] adjOffset, int[] adjTo, ushort[] adjDist
    ) {
        _lat = lat;
        _lon = lon;
        _adjOffset = adjOffset;
        _adjTo = adjTo;
        _adjDist = adjDist;

        _snapCellLat = MaxSnapMeters / MetersPerDegLat;
        _snapCellLon = MaxSnapMeters / (MetersPerDegLat * 0.6428);
        _nodeGrid = new Dictionary<(int, int), List<int>>(lat.Length / 4);

        for (int i = 0; i < lat.Length; i++) {
            if (lat[i] == 0 && lon[i] == 0) continue;
            // Only index nodes that have at least one walkable edge
            if (adjOffset[i] == adjOffset[i + 1]) continue;
            int gx = (int)Math.Floor(lat[i] / _snapCellLat);
            int gy = (int)Math.Floor(lon[i] / _snapCellLon);
            if (!_nodeGrid.TryGetValue((gx, gy), out List<int>? cell)) {
                cell = [];
                _nodeGrid[(gx, gy)] = cell;
            }
            cell.Add(i);
        }
    }

    public static OsmWalkGraph? TryLoadFromPbf(string pbfPath) {
        if (!File.Exists(pbfPath)) {
            Console.WriteLine($"[OSM] PBF not found at '{pbfPath}' — falling back to straight-line walking.");
            return null;
        }

        Stopwatch sw = Stopwatch.StartNew();
        Console.WriteLine($"[OSM] Pass 1/2: Scanning walkable ways from {pbfPath}...");

        Dictionary<long, int> osmToCompact = new(4_000_000);
        List<int[]> ways = new(600_000);
        int nextCompactId = 0;

        using (FileStream fs = File.OpenRead(pbfPath)) {
            PBFOsmStreamSource source = new(fs);
            foreach (OsmGeo geo in source) {
                if (geo.Type != OsmGeoType.Way) continue;
                Way way = (Way)geo;
                if (way.Nodes is null || way.Nodes.Length < 2 || way.Tags is null) continue;

                if (!way.Tags.TryGetValue("highway", out string? hw) || string.IsNullOrEmpty(hw)) continue;
                if (!WalkableHighways.Contains(hw)) continue;

                if (way.Tags.TryGetValue("foot", out string? foot) &&
                    (foot.Equals("no", StringComparison.OrdinalIgnoreCase) ||
                     foot.Equals("private", StringComparison.OrdinalIgnoreCase))) {
                    continue;
                }
                if (way.Tags.TryGetValue("access", out string? access) &&
                    (access.Equals("no", StringComparison.OrdinalIgnoreCase) ||
                     access.Equals("private", StringComparison.OrdinalIgnoreCase)) &&
                    !(foot is not null && (foot.Equals("yes", StringComparison.OrdinalIgnoreCase) ||
                                           foot.Equals("designated", StringComparison.OrdinalIgnoreCase) ||
                                           foot.Equals("permissive", StringComparison.OrdinalIgnoreCase)))) {
                    continue;
                }

                int[] compactNodes = new int[way.Nodes.Length];
                for (int i = 0; i < way.Nodes.Length; i++) {
                    long osmId = way.Nodes[i];
                    if (!osmToCompact.TryGetValue(osmId, out int cid)) {
                        cid = nextCompactId++;
                        osmToCompact[osmId] = cid;
                    }
                    compactNodes[i] = cid;
                }
                ways.Add(compactNodes);
            }
        }

        Console.WriteLine($"[OSM] Pass 1 done in {sw.Elapsed.TotalSeconds:F1}s: {ways.Count:N0} walkable ways, {nextCompactId:N0} nodes.");
        Console.WriteLine("[OSM] Pass 2/2: Loading node coordinates...");

        float[] lat = new float[nextCompactId];
        float[] lon = new float[nextCompactId];
        int loadedNodes = 0;

        using (FileStream fs = File.OpenRead(pbfPath)) {
            PBFOsmStreamSource source = new(fs);
            foreach (OsmGeo geo in source) {
                if (geo.Type != OsmGeoType.Node) continue;
                Node node = (Node)geo;
                if (node.Id is null || node.Latitude is null || node.Longitude is null) continue;
                if (osmToCompact.TryGetValue(node.Id.Value, out int cid)) {
                    lat[cid] = (float)node.Latitude.Value;
                    lon[cid] = (float)node.Longitude.Value;
                    loadedNodes++;
                }
            }
        }

        osmToCompact.Clear();
        osmToCompact.TrimExcess();

        Console.WriteLine($"[OSM] Pass 2 done in {sw.Elapsed.TotalSeconds:F1}s ({loadedNodes:N0} coords loaded). Building CSR graph...");

        int[] degree = new int[nextCompactId];
        long totalDirectedEdges = 0;
        foreach (int[] w in ways) {
            for (int i = 0; i < w.Length - 1; i++) {
                int u = w[i];
                int v = w[i + 1];
                if (u == v) continue;
                if ((lat[u] == 0 && lon[u] == 0) || (lat[v] == 0 && lon[v] == 0)) continue;
                degree[u]++;
                degree[v]++;
                totalDirectedEdges += 2;
            }
        }

        int[] adjOffset = new int[nextCompactId + 1];
        for (int i = 0; i < nextCompactId; i++) {
            adjOffset[i + 1] = adjOffset[i] + degree[i];
        }

        int[]    adjTo   = new int[totalDirectedEdges];
        ushort[] adjDist = new ushort[totalDirectedEdges];
        int[]    cursor  = new int[nextCompactId];
        Array.Copy(adjOffset, cursor, nextCompactId);

        foreach (int[] w in ways) {
            for (int i = 0; i < w.Length - 1; i++) {
                int u = w[i];
                int v = w[i + 1];
                if (u == v) continue;
                if ((lat[u] == 0 && lon[u] == 0) || (lat[v] == 0 && lon[v] == 0)) continue;

                double meters = FastDistanceMeters(lat[u], lon[u], lat[v], lon[v]);
                ushort d = (ushort)Math.Clamp((int)Math.Round(meters), 1, ushort.MaxValue);

                int pu = cursor[u]++;
                adjTo[pu]   = v;
                adjDist[pu] = d;

                int pv = cursor[v]++;
                adjTo[pv]   = u;
                adjDist[pv] = d;
            }
        }

        ways.Clear();
        Console.WriteLine($"[OSM] Graph ready in {sw.Elapsed.TotalSeconds:F1}s ({nextCompactId:N0} nodes, {totalDirectedEdges:N0} directed edges).");
        return new OsmWalkGraph(lat, lon, adjOffset, adjTo, adjDist);
    }

    private (int NodeId, double DistMeters) SnapStop(float stopLat, float stopLon) {
        if (stopLat == 0 && stopLon == 0) return (-1, double.MaxValue);
        int gx = (int)Math.Floor(stopLat / _snapCellLat);
        int gy = (int)Math.Floor(stopLon / _snapCellLon);

        int    bestNode = -1;
        double bestDist = MaxSnapMeters;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (!_nodeGrid.TryGetValue((gx + dx, gy + dy), out List<int>? cell)) continue;
                foreach (int nid in cell) {
                    double d = FastDistanceMeters(stopLat, stopLon, _lat[nid], _lon[nid]);
                    if (d < bestDist) {
                        bestDist = d;
                        bestNode = nid;
                    }
                }
            }
        }

        return (bestNode, bestDist);
    }

    /// <summary>
    /// Computes real road/footpath walking transfers up to maxWalkMeters for all stops using parallel bounded Dijkstra.
    /// Returns (fromStopId, toStopId, durationMinutes) pairs and the set of stop indices that failed to snap to OSM.
    /// </summary>
    public (List<(uint From, uint To, ushort Duration)> Transfers, HashSet<int> UnsnappedStops) ComputeWalkingTransfers(
        List<Stop> stops,
        double     maxWalkMeters      = 1200.0,
        double     walkSpeedMetersMin = 75.0
    ) {
        Stopwatch sw = Stopwatch.StartNew();
        int[]    stopSnapNode = new int[stops.Count];
        double[] stopSnapDist = new double[stops.Count];
        Array.Fill(stopSnapNode, -1);

        HashSet<int> unsnapped = [];
        Dictionary<int, List<int>> stopsAtNode = new();

        for (int i = 0; i < stops.Count; i++) {
            Stop s = stops[i];
            var (nid, dist) = SnapStop(s.Latitude, s.Longitude);
            if (nid == -1) {
                unsnapped.Add(i);
            } else {
                stopSnapNode[i] = nid;
                stopSnapDist[i] = dist;
                if (!stopsAtNode.TryGetValue(nid, out List<int>? list)) {
                    list = [];
                    stopsAtNode[nid] = list;
                }
                list.Add(i);
            }
        }

        int[] uniqueNodes = [.. stopsAtNode.Keys];
        Console.WriteLine($"[OSM] Snapped {stops.Count - unsnapped.Count:N0}/{stops.Count:N0} stops to {uniqueNodes.Length:N0} unique OSM nodes ({unsnapped.Count:N0} unsnapped). Running parallel Dijkstra (max {maxWalkMeters:F0} m)...");

        ConcurrentBag<List<(uint From, uint To, ushort Duration)>> bags = [];
        int maxDistInt = (int)Math.Ceiling(maxWalkMeters);

        Parallel.For(0, uniqueNodes.Length,
            () => (
                dist: new Dictionary<int, int>(512),
                pq: new PriorityQueue<int, int>(512),
                local: new List<(uint From, uint To, ushort Duration)>(4096)
            ),
            (idx, _, tls) => {
                int startNode = uniqueNodes[idx];
                List<int> originStops = stopsAtNode[startNode];
                var dist = tls.dist;
                var pq   = tls.pq;
                dist.Clear();
                pq.Clear();

                dist[startNode] = 0;
                pq.Enqueue(startNode, 0);

                while (pq.TryDequeue(out int u, out int du)) {
                    if (du > maxDistInt) break;
                    if (dist.TryGetValue(u, out int bestU) && du > bestU) continue;

                    if (stopsAtNode.TryGetValue(u, out List<int>? targetStops)) {
                        foreach (int oi in originStops) {
                            uint   fromId = stops[oi].Id;
                            double snapO  = stopSnapDist[oi];
                            foreach (int ti in targetStops) {
                                if (ti == oi) continue;
                                double totalMeters = snapO + du + stopSnapDist[ti];
                                if (totalMeters <= maxWalkMeters) {
                                    ushort dur = (ushort)Math.Max(2, (int)Math.Ceiling(totalMeters / walkSpeedMetersMin) + 1);
                                    tls.local.Add((fromId, stops[ti].Id, dur));
                                }
                            }
                        }
                    }

                    int startEdge = _adjOffset[u];
                    int endEdge   = _adjOffset[u + 1];
                    for (int e = startEdge; e < endEdge; e++) {
                        int v  = _adjTo[e];
                        int nd = du + _adjDist[e];
                        if (nd > maxDistInt) continue;
                        if (!dist.TryGetValue(v, out int curV) || nd < curV) {
                            dist[v] = nd;
                            pq.Enqueue(v, nd);
                        }
                    }
                }

                return tls;
            },
            tls => {
                if (tls.local.Count > 0) bags.Add(tls.local);
            });

        int totalCount = bags.Sum(b => b.Count);
        List<(uint From, uint To, ushort Duration)> result = new(totalCount);
        foreach (var b in bags) result.AddRange(b);

        Console.WriteLine($"[OSM] Computed {result.Count:N0} map-routed walking transfers in {sw.Elapsed.TotalSeconds:F1}s.");
        return (result, unsnapped);
    }

    private static double FastDistanceMeters(float lat1, float lon1, float lat2, float lon2) {
        double avgLatRad = (lat1 + lat2) * 0.5 * (Math.PI / 180.0);
        double dLat      = (lat2 - lat1) * MetersPerDegLat;
        double dLon      = (lon2 - lon1) * MetersPerDegLat * Math.Cos(avgLatRad);
        return Math.Sqrt(dLat * dLat + dLon * dLon);
    }
}

