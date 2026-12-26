using System.IO.Compression;
using CsvHelper;
using CsvHelper.Configuration;
using OpenTransit.Compiler.Services;
using OpenTransit.Core;

namespace OpenTransit.Compiler.Parsers;

public static class TransferParser {
    public static List<Transfer> ParseAndAssignToStops(
        ZipArchive                 archive,
        List<Stop>                 stops,
        Dictionary<string, uint>   stopIdMap,
        Dictionary<string, string> childToParentMap,
        CsvConfiguration           conf,
        string?                    osmPbfPath = null,
        Dictionary<string, uint>?  tripIdMap = null,
        List<TripMetadata>?        tripMetadata = null
    ) {
        ZipArchiveEntry?                 file    = archive.GetEntry("transfers.txt");
        Dictionary<uint, List<Transfer>> buckets = new();
        HashSet<(uint, uint)>            seen    = new();

        void AddTransfer(uint fromStop, uint toStop, ushort duration) {
            if (fromStop == toStop || fromStop >= stops.Count || toStop >= stops.Count) return;
            if (seen.Add((fromStop, toStop))) {
                if (!buckets.TryGetValue(fromStop, out List<Transfer>? bucket)) {
                    bucket = [ ];
                    buckets[fromStop] = bucket;
                }
                bucket.Add(new(toStop, duration));
            }
        }

        if (file is not null) {
            Console.WriteLine("Parsing transfers.txt");

            using Stream       stream = file.Open();
            using StreamReader reader = new(stream);
            using CsvReader    csv    = new(reader, conf);

            csv.Read();
            csv.ReadHeader();

            while (csv.Read()) {
                string? strFrom       = csv.GetField("from_stop_id");
                string? strTo         = csv.GetField("to_stop_id");
                string? strMinTime    = csv.GetField("min_transfer_time");
                string? strType       = csv.GetField("transfer_type");
                string? fromTripGtfs  = csv.GetField("from_trip_id");
                string? toTripGtfs    = csv.GetField("to_trip_id");

                if (tripIdMap is not null && tripMetadata is not null && (strType == "1" || strType == "4")) {
                    ushort flag = strType == "4"
                        ? (ushort)TripAttributes.HasInSeatTransfer
                        : (ushort)TripAttributes.HasGuaranteedTransfer;
                    if (!string.IsNullOrEmpty(fromTripGtfs) && tripIdMap.TryGetValue(fromTripGtfs, out uint fromTripIdx) && fromTripIdx < tripMetadata.Count) {
                        var tm = tripMetadata[(int)fromTripIdx];
                        if ((tm.Attributes & flag) == 0) tripMetadata[(int)fromTripIdx] = tm with { Attributes = (ushort)(tm.Attributes | flag) };
                    }
                    if (!string.IsNullOrEmpty(toTripGtfs) && tripIdMap.TryGetValue(toTripGtfs, out uint toTripIdx) && toTripIdx < tripMetadata.Count) {
                        var tm = tripMetadata[(int)toTripIdx];
                        if ((tm.Attributes & flag) == 0) tripMetadata[(int)toTripIdx] = tm with { Attributes = (ushort)(tm.Attributes | flag) };
                    }
                }

                if (string.IsNullOrEmpty(strFrom) || string.IsNullOrEmpty(strTo)) continue;
                if (!stopIdMap.TryGetValue(strFrom, out uint fromIndex) ||
                    !stopIdMap.TryGetValue(strTo, out uint toIndex)) continue;

                if (fromIndex == toIndex) continue;

                ushort duration = 2;
                if (int.TryParse(strMinTime, out int sec) && sec > 0)
                    duration = (ushort)Math.Clamp(Math.Ceiling(sec / 60.0), 1, ushort.MaxValue);

                AddTransfer(fromIndex, toIndex, duration);
            }
        }

        Console.WriteLine("Synthesizing parent-station and platform footpaths...");
        Dictionary<uint, List<uint>> parentToChildren = new();
        foreach ((string childId, string parentId) in childToParentMap) {
            if (stopIdMap.TryGetValue(childId, out uint childIdx) &&
                stopIdMap.TryGetValue(parentId, out uint parentIdx)) {
                if (!parentToChildren.TryGetValue(parentIdx, out List<uint>? children)) {
                    children = [ ];
                    parentToChildren[parentIdx] = children;
                }
                children.Add(childIdx);
            }
        }

        const ushort StationTransferMinutes = 2;

        foreach ((uint parentIdx, List<uint> children) in parentToChildren) {
            foreach (uint childIdx in children) {
                // Bidirectional: Parent <-> Platform
                AddTransfer(parentIdx, childIdx, StationTransferMinutes);
                AddTransfer(childIdx, parentIdx, StationTransferMinutes);
            }

            // Sibling transfers between platforms of the same parent station (capped at 30 to prevent N^2 explosion on giant hubs)
            if (children.Count is > 1 and <= 30) {
                for (int i = 0; i < children.Count; i++) {
                    for (int j = 0; j < children.Count; j++) {
                        if (i != j) {
                            AddTransfer(children[i], children[j], StationTransferMinutes);
                        }
                    }
                }
            }
        }

        const double MaxWalkMeters       = 1000.0;
        const double WalkSpeedMetersMin  = 75.0; // ~4.5 km/h
        const double MetersPerDegLat     = 111320.0;
        const double CellSizeLat         = MaxWalkMeters / MetersPerDegLat;
        const double CellSizeLon         = MaxWalkMeters / (MetersPerDegLat * 0.6428); // cos(50 deg)

        OsmWalkGraph? osmGraph = !string.IsNullOrWhiteSpace(osmPbfPath)
            ? OsmWalkGraph.TryLoadFromPbf(osmPbfPath)
            : null;

        HashSet<int>? unsnappedOnly = null;
        if (osmGraph is not null) {
            var (osmTransfers, unsnapped) = osmGraph.ComputeWalkingTransfers(stops, maxWalkMeters: 1200.0, walkSpeedMetersMin: WalkSpeedMetersMin);
            foreach (var (fromId, toId, dur) in osmTransfers) {
                AddTransfer(fromId, toId, dur);
            }
            unsnappedOnly = unsnapped;
            Console.WriteLine($"Applying straight-line fallback only for {unsnapped.Count:N0} unsnapped stops...");
        } else {
            Console.WriteLine("Synthesizing spatial walking footpaths (up to 1000 m, straight-line)...");
        }

        Dictionary<(int, int), List<int>> grid = new();
        for (int i = 0; i < stops.Count; i++) {
            Stop s = stops[i];
            if ((Math.Abs(s.Latitude) < 0.01f && Math.Abs(s.Longitude) < 0.01f) ||
                (Math.Abs(s.Latitude + 1f) < 0.01f && Math.Abs(s.Longitude + 1f) < 0.01f)) continue;

            int gx = (int)Math.Floor(s.Latitude  / CellSizeLat);
            int gy = (int)Math.Floor(s.Longitude / CellSizeLon);

            if (!grid.TryGetValue((gx, gy), out List<int>? cell)) {
                cell = [ ];
                grid[(gx, gy)] = cell;
            }
            cell.Add(i);
        }

        for (int i = 0; i < stops.Count; i++) {
            if (unsnappedOnly is not null && !unsnappedOnly.Contains(i)) continue;
            Stop a = stops[i];
            if (a.Latitude == 0 && a.Longitude == 0) continue;

            int gx = (int)Math.Floor(a.Latitude  / CellSizeLat);
            int gy = (int)Math.Floor(a.Longitude / CellSizeLon);

            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (!grid.TryGetValue((gx + dx, gy + dy), out List<int>? neighbors)) continue;

                    foreach (int j in neighbors) {
                        if (j == i) continue;
                        if (unsnappedOnly is null && j <= i) continue;

                        Stop b = stops[j];
                        double avgLatRad = (a.Latitude + b.Latitude) * 0.5 * (Math.PI / 180.0);
                        double dLat      = (b.Latitude  - a.Latitude)  * MetersPerDegLat;
                        double dLon      = (b.Longitude - a.Longitude) * MetersPerDegLat * Math.Cos(avgLatRad);
                        double dist      = Math.Sqrt(dLat * dLat + dLon * dLon);

                        if (dist <= MaxWalkMeters) {
                            var duration = (ushort)Math.Max(2, (int)Math.Ceiling(dist / WalkSpeedMetersMin) + 1);
                            AddTransfer(a.Id, b.Id, duration);
                            AddTransfer(b.Id, a.Id, duration);
                        }
                    }
                }
            }
        }

        List<Transfer> flatTransfers = new(buckets.Values.Sum(b => b.Count));

        for (int i = 0; i < stops.Count; i++) {
            Stop stop = stops[i];
            if (buckets.TryGetValue(stop.Id, out List<Transfer>? bucket) && bucket.Count > 0) {
                uint   offset = (uint)flatTransfers.Count;
                ushort count  = (ushort)Math.Min(bucket.Count, ushort.MaxValue);
                flatTransfers.AddRange(bucket);

                stops[i] = stop with { TransferOffset = offset, TransferCount = count };
            }
        }

        Console.WriteLine($"Mapped {flatTransfers.Count:N0} footpaths");
        return flatTransfers;
    }
}