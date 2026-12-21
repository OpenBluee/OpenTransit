using System.IO.Compression;
using CsvHelper;
using CsvHelper.Configuration;
using OpenTransit.Core;

namespace OpenTransit.Compiler.Parsers;

public static class ConnectionParser {
    public static List<Connection> Parse(
        ZipArchive               archive,
        Dictionary<string, uint> stopIdMap,
        Dictionary<string, uint> tripIdMap,
        CsvConfiguration         conf,
        List<TripMetadata>?      tripMetadata = null,
        Dictionary<(uint TripId, uint StopId), byte>? stopFlags = null
    ) {
        ZipArchiveEntry file = archive.GetEntry("stop_times.txt")
                               ?? throw new FileNotFoundException("stop_times.txt missing");

        Console.WriteLine("Streaming stop_times.txt");

        List<Connection> connections = new(capacity: 5_200_000);

        using Stream       stream = file.Open();
        using StreamReader reader = new(stream);
        using CsvReader    csv    = new(reader, conf);

        csv.Read();
        csv.ReadHeader();

        string? currentTripId    = null;
        uint    currentTripIndex = 0;
        bool    isTripValid      = false;

        int      tripCap               = Math.Max(tripIdMap.Count, 1);
        uint[]   previousStopByTrip    = new uint[tripCap];
        ushort[] previousDepByTrip     = new ushort[tripCap];
        bool[]   hasPreviousByTrip     = new bool[tripCap];
        long     rowsProcessed         = 0;

        while (csv.Read()) {
            if (++rowsProcessed % 1_500_000 == 0)
                Console.WriteLine($"  ...processed {rowsProcessed:N0} rows ({connections.Count:N0} connections)");

            string? tripId       = csv.GetField("trip_id");
            string? stopId       = csv.GetField("stop_id");
            string? strArrival   = csv.GetField("arrival_time");
            string? strDeparture = csv.GetField("departure_time");
            string? pickupType   = csv.GetField("pickup_type");
            string? dropOffType  = csv.GetField("drop_off_type");

            if (string.IsNullOrEmpty(tripId) || string.IsNullOrEmpty(stopId)) continue;

            if (tripId != currentTripId) {
                currentTripId = tripId;
                isTripValid   = tripIdMap.TryGetValue(tripId, out currentTripIndex);
                if (!isTripValid) continue;
            }
            else if (!isTripValid) continue;

            if (tripMetadata is not null && currentTripIndex < tripMetadata.Count) {
                ushort addFlags = 0;
                if (pickupType == "3" || dropOffType == "3") addFlags |= (ushort)TripAttributes.HasRequestStops;
                if (pickupType == "2" || dropOffType == "2") addFlags |= (ushort)TripAttributes.HasCallAheadStops;
                if (dropOffType == "1")                      addFlags |= (ushort)TripAttributes.HasBoardingOnlyStops;
                if (pickupType  == "1")                      addFlags |= (ushort)TripAttributes.HasAlightingOnlyStops;
                if (addFlags != 0) {
                    TripMetadata tm = tripMetadata[(int)currentTripIndex];
                    if ((tm.Attributes & addFlags) != addFlags) {
                        tripMetadata[(int)currentTripIndex] = tm with { Attributes = (ushort)(tm.Attributes | addFlags) };
                    }
                }
            }

            if (!stopIdMap.TryGetValue(stopId, out uint currentStopIndex)) {
                if (currentTripIndex < hasPreviousByTrip.Length)
                    hasPreviousByTrip[currentTripIndex] = false;
                continue;
            }

            if (stopFlags is not null) {
                byte sf = 0;
                if (pickupType == "3" || dropOffType == "3") sf |= 1 << 0; // Request stop (na znamení)
                if (pickupType == "2" || dropOffType == "2") sf |= 1 << 1; // Call ahead (na zavolání)
                if (dropOffType == "1")                      sf |= 1 << 2; // Boarding only (jen nástup)
                if (pickupType  == "1")                      sf |= 1 << 3; // Alighting only (jen výstup)
                if (sf != 0) {
                    var key = (currentTripIndex, currentStopIndex);
                    stopFlags[key] = stopFlags.TryGetValue(key, out byte prev) ? (byte)(prev | sf) : sf;
                }
            }

            if (!HelperFunctions.TryParseTimeToMinutes(strArrival,   out ushort arrivalTime) ||
                !HelperFunctions.TryParseTimeToMinutes(strDeparture, out ushort departureTime)) {
                continue;
            }

            if (currentTripIndex >= previousStopByTrip.Length) {
                int newLen = Math.Max((int)currentTripIndex + 1, previousStopByTrip.Length * 2);
                Array.Resize(ref previousStopByTrip, newLen);
                Array.Resize(ref previousDepByTrip,  newLen);
                Array.Resize(ref hasPreviousByTrip,  newLen);
            }

            if (hasPreviousByTrip[currentTripIndex] && arrivalTime >= previousDepByTrip[currentTripIndex]) {
                connections.Add(new(
                                    DepartureStopId: previousStopByTrip[currentTripIndex],
                                    ArrivalStopId: currentStopIndex,
                                    DepartureTime: previousDepByTrip[currentTripIndex],
                                    ArrivalTime: arrivalTime,
                                    TripId: currentTripIndex));
            }

            previousStopByTrip[currentTripIndex] = currentStopIndex;
            previousDepByTrip[currentTripIndex]  = departureTime;
            hasPreviousByTrip[currentTripIndex]  = true;
        }

        Console.WriteLine($"Extracted {connections.Count:N0} connections. Sorting by departure time...");
        connections.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));
        Console.WriteLine("Sort completed.");

        return connections;
    }
}