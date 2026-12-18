using System.IO.Compression;
using CsvHelper;
using CsvHelper.Configuration;
using OpenTransit.Core;

namespace OpenTransit.Compiler.Parsers;

public static class TripParser {
    public static (Dictionary<string, uint> IdMap, Dictionary<uint, ulong> ServiceMasks,
        List<TripMetadata> Metadata) Parse(
            ZipArchive                archive,
            Dictionary<string, ulong> activeCalendarMasks,
            CsvConfiguration          conf
        ) {
        Dictionary<string, string>                                                          agencies = ParseAgencies(archive, conf);
        Dictionary<string, (string ShortName, int RouteType, string Agency, ushort Attrs)> routes   = ParseRoutes(archive, agencies, conf);

        ZipArchiveEntry file = archive.GetEntry("trips.txt")
                               ?? throw new FileNotFoundException("trips.txt missing");

        Console.WriteLine("Parsing trips.txt");

        Dictionary<string, uint> tripIdMap = new();
        Dictionary<uint, ulong>  tripMasks = new();
        List<TripMetadata>       metadata  = new();

        using Stream       stream = file.Open();
        using StreamReader reader = new(stream);
        using CsvReader    csv    = new(reader, conf);

        uint nextIndex = 0;
        csv.Read();
        csv.ReadHeader();

        while (csv.Read()) {
            string? tripId    = csv.GetField("trip_id");
            string? routeId   = csv.GetField("route_id");
            string? serviceId = csv.GetField("service_id");
            string? headsign    = csv.GetField("trip_headsign");
            string? shortName   = csv.GetField("trip_short_name");
            string? wheelchair  = csv.GetField("wheelchair_accessible");
            string? exceptional = csv.GetField("exceptional");

            if (string.IsNullOrEmpty(tripId) || string.IsNullOrEmpty(serviceId)) continue;
            if (!activeCalendarMasks.TryGetValue(serviceId, out ulong mask) || mask == 0) continue;

            if (tripIdMap.TryAdd(tripId, nextIndex))
            {
                bool hasRoute = routes.TryGetValue(routeId ?? "", out var routeInfo);
                bool isWc     = wheelchair == "1";
                ushort attrs  = hasRoute ? routeInfo.Attrs : (ushort)0;
                if (isWc)               attrs |= (ushort)TripAttributes.WheelchairAccessible;
                if (exceptional == "1") attrs |= (ushort)TripAttributes.IsExceptional;

                tripMasks[nextIndex] = mask;
                metadata.Add(new(
                    nextIndex,
                    tripId,
                    routeId   ?? "",
                    headsign  ?? "",
                    shortName ?? "",
                    hasRoute ? routeInfo.ShortName : "",
                    hasRoute ? routeInfo.RouteType : -1,
                    hasRoute ? routeInfo.Agency    : "",
                    isWc,
                    attrs));
                nextIndex++;
            }
        }

        Console.WriteLine($"Retained {tripIdMap.Count:N0} active trips");
        return (tripIdMap, tripMasks, metadata);
    }

    static Dictionary<string, string> ParseAgencies(ZipArchive archive, CsvConfiguration conf) {
        Dictionary<string, string> agencies = new();
        ZipArchiveEntry? file = archive.GetEntry("agency.txt");
        if (file is null) return agencies;

        using Stream       stream = file.Open();
        using StreamReader reader = new(stream);
        using CsvReader    csv    = new(reader, conf);

        csv.Read();
        csv.ReadHeader();

        while (csv.Read()) {
            string? id   = csv.GetField("agency_id");
            string? name = csv.GetField("agency_name");
            if (!string.IsNullOrEmpty(id) && !string.IsNullOrEmpty(name)) {
                agencies[id] = name;
            }
        }

        return agencies;
    }

    static Dictionary<string, (string ShortName, int RouteType, string Agency, ushort Attrs)> ParseRoutes(
        ZipArchive                 archive,
        Dictionary<string, string> agencies,
        CsvConfiguration           conf
    ) {
        Dictionary<string, (string ShortName, int RouteType, string Agency, ushort Attrs)> routes = new();
        ZipArchiveEntry? file = archive.GetEntry("routes.txt");
        if (file is null) return routes;

        using Stream       stream = file.Open();
        using StreamReader reader = new(stream);
        using CsvReader    csv    = new(reader, conf);

        csv.Read();
        csv.ReadHeader();

        while (csv.Read()) {
            string? routeId   = csv.GetField("route_id");
            string? agencyId  = csv.GetField("agency_id");
            string? shortName = csv.GetField("route_short_name");
            string? strType   = csv.GetField("route_type");
            string? isNight   = csv.GetField("is_night");
            string? isReg     = csv.GetField("is_regional");
            string? isSub     = csv.GetField("is_substitute_transport");

            if (string.IsNullOrEmpty(routeId)) continue;
            int    routeType  = int.TryParse(strType, out int rt) ? rt : -1;
            string agencyName = !string.IsNullOrEmpty(agencyId) && agencies.TryGetValue(agencyId, out string? ag) ? ag : "";
            ushort attrs      = 0;
            if (isNight == "1") attrs |= (ushort)TripAttributes.IsNight;
            if (isReg   == "1") attrs |= (ushort)TripAttributes.IsRegional;
            if (isSub   == "1") attrs |= (ushort)TripAttributes.IsSubstituteTransport;
            routes[routeId] = (shortName ?? "", routeType, agencyName, attrs);
        }

        return routes;
    }
}