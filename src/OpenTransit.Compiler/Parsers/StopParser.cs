using System.Globalization;
using System.IO.Compression;
using CsvHelper;
using CsvHelper.Configuration;
using OpenTransit.Core;

namespace OpenTransit.Compiler.Parsers;

public static class StopParser {
    public static (List<Stop> Stops,
                   List<StopMetadata> Metadata,
                   Dictionary<string, uint> IdMap,
                   Dictionary<string, string> ChildToParentMap) Parse(
            ZipArchive       archive,
            CsvConfiguration conf
        ) {
        ZipArchiveEntry file = archive.GetEntry("stops.txt")
                                ?? throw new FileNotFoundException("stops.txt missing");

        Console.WriteLine("Parsing stops.txt");

        Dictionary<string, uint>   stopIdToIndex    = new();
        List<Stop>                 stops            = new();
        List<StopMetadata>         metadata         = new();
        Dictionary<string, string> childToParentMap = new();

        using Stream       stream = file.Open();
        using StreamReader reader = new(stream);
        using CsvReader    csv    = new(reader, conf);

        uint nextIndex = 0;
        csv.Read();
        csv.ReadHeader();

        while (csv.Read()) {
            string? strId   = csv.GetField("stop_id");
            string? name    = csv.GetField("stop_name");
            string? strLat  = csv.GetField("stop_lat");
            string? strLon  = csv.GetField("stop_lon");
            string? parent  = csv.GetField("parent_station");
            string? locType  = csv.GetField("location_type");
            string? zoneId   = csv.GetField("zone_id");
            string? platform = csv.GetField("platform_code");

            if (string.IsNullOrEmpty(strId)) continue;

            if (!float.TryParse(strLat, NumberStyles.Float, CultureInfo.InvariantCulture, out float lat) ||
                !float.TryParse(strLon, NumberStyles.Float, CultureInfo.InvariantCulture, out float lon))
                continue;

            // Normalize (-1, -1) missing-coordinate sentinel (used by transiq.xhyrom.dev SK feeds) to (0, 0)
            if (Math.Abs(lat + 1f) < 0.01f && Math.Abs(lon + 1f) < 0.01f) {
                lat = 0f;
                lon = 0f;
            }

            if (stopIdToIndex.TryAdd(strId, nextIndex)) {
                bool   isParent   = locType == "1";
                string parentGtfs = parent  ?? "";
                stops.Add(new(nextIndex, lat, lon, TransferOffset: 0, TransferCount: 0));
                metadata.Add(new(nextIndex, strId, name ?? "Unknown", lat, lon, isParent, parentGtfs, zoneId ?? "", platform ?? ""));
                if (!string.IsNullOrEmpty(parent)) {
                    childToParentMap[strId] = parent;
                }
                nextIndex++;
            }
        }

        Console.WriteLine($"Parsed {stops.Count:N0} stops ({childToParentMap.Count:N0} child platforms with parent)");
        return (stops, metadata, stopIdToIndex, childToParentMap);
    }
}