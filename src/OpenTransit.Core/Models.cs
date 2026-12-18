using System.Runtime.InteropServices;

namespace OpenTransit.Core;

[StructLayout(LayoutKind.Sequential, Pack = 1)]
public readonly record struct Connection(
    uint   DepartureStopId,
    uint   ArrivalStopId,
    ushort DepartureTime,
    ushort ArrivalTime,
    uint   TripId);

[StructLayout(LayoutKind.Sequential, Pack = 1)]
public readonly record struct Stop(
    uint   Id,
    float  Latitude,
    float  Longitude,
    uint   TransferOffset,
    ushort TransferCount);

[StructLayout(LayoutKind.Sequential, Pack = 1)]
public readonly record struct Transfer(
    uint   TargetStopId,
    ushort DurationMinutes);

public readonly record struct StopMetadata(
    uint   Index,
    string GtfsId,
    string Name,
    float  Latitude,
    float  Longitude,
    bool   IsParentStation = false,
    string ParentGtfsId    = "",
    string ZoneId          = "",
    string PlatformCode    = "");

[Flags]
public enum TripAttributes : ushort {
    None                  = 0,
    WheelchairAccessible  = 1 << 0,
    IsNight               = 1 << 1,
    IsRegional            = 1 << 2,
    IsSubstituteTransport = 1 << 3,
    IsExceptional         = 1 << 4,
    HasRequestStops       = 1 << 5,
    HasCallAheadStops     = 1 << 6,
    HasBoardingOnlyStops  = 1 << 7,
    HasAlightingOnlyStops = 1 << 8,
    HasGuaranteedTransfer = 1 << 9,
    HasInSeatTransfer     = 1 << 10,
}

public readonly record struct TripMetadata(
    uint   Index,
    string GtfsTripId,
    string RouteId,
    string Headsign,
    string ShortName,
    string RouteShortName       = "",
    int    RouteType            = -1,
    string AgencyName           = "",
    bool   WheelchairAccessible = false,
    ushort Attributes           = 0);

public readonly record struct TimetableHeader(
    uint Magic,
    uint Version,
    long BaseDateUtcTicks,
    uint StopCount,
    uint TransferCount,
    uint TripCount,
    uint ConnectionCount
);