using System.Buffers.Binary;
using System.Text;

namespace OpenTransit.Api;

public sealed record RtStopTimeUpdate(
    uint  StopSequence,
    string? StopId,
    int?  ArrivalDelay,
    long? ArrivalTime,
    int?  DepartureDelay,
    long? DepartureTime
);

public sealed record RtTripUpdate(
    string? TripId,
    string? RouteId,
    string? StartTime,
    string? StartDate,
    string? VehicleId,
    string? VehicleLabel,
    int?    Delay,
    List<RtStopTimeUpdate> StopTimeUpdates
);

public sealed record RtVehiclePosition(
    string? TripId,
    string? RouteId,
    string? StartTime,
    string? StartDate,
    string? VehicleId,
    string? VehicleLabel,
    float   Latitude,
    float   Longitude
);

public sealed record RtAlert(
    string       Id,
    List<string> RouteIds,
    List<string> StopIds,
    string       Header,
    string       Description,
    string?      Url,
    long?        ActiveStart,
    long?        ActiveEnd,
    int          Effect
);

public sealed record RtFeedResult(
    List<RtTripUpdate>      TripUpdates,
    List<RtVehiclePosition> VehiclePositions
);

/// <summary>
/// Lightweight, zero-dependency GTFS-RT (Protobuf) wire-format reader.
/// </summary>
public static class GtfsRtReader {
    public static RtFeedResult Parse(ReadOnlySpan<byte> data) {
        List<RtTripUpdate> tripUpdates = [ ];
        List<RtVehiclePosition> vehiclePositions = [ ];

        int pos = 0;
        while (pos < data.Length) {
            if (!TryReadVarint(data, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (field == 2 && wire == 2) {
                if (!TryReadBytes(data, ref pos, out ReadOnlySpan<byte> entitySpan)) break;
                ParseFeedEntity(entitySpan, tripUpdates, vehiclePositions);
            } else {
                if (!SkipField(data, ref pos, wire)) break;
            }
        }

        return new(tripUpdates, vehiclePositions);
    }

    public static List<RtAlert> ParseAlerts(ReadOnlySpan<byte> data) {
        List<RtAlert> alerts = [ ];
        int pos = 0;
        while (pos < data.Length) {
            if (!TryReadVarint(data, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (field == 2 && wire == 2) {
                if (!TryReadBytes(data, ref pos, out ReadOnlySpan<byte> entitySpan)) break;
                RtAlert? alert = ParseAlertEntity(entitySpan);
                if (alert is not null) alerts.Add(alert);
            } else {
                if (!SkipField(data, ref pos, wire)) break;
            }
        }
        return alerts;
    }

    static RtAlert? ParseAlertEntity(ReadOnlySpan<byte> span) {
        string id = "";
        int alertStart = -1, alertLen = 0;

        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);
            if (field == 1 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> s)) break;
                id = Encoding.UTF8.GetString(s);
            } else if (field == 5 && wire == 2) {
                if (!TryReadVarint(span, ref pos, out ulong len)) break;
                int n = (int)len;
                if (n < 0 || pos + n > span.Length) break;
                alertStart = pos;
                alertLen   = n;
                pos       += n;
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }
        if (alertStart < 0) return null;
        ReadOnlySpan<byte> alertSpan = span.Slice(alertStart, alertLen);

        List<string> routeIds = [ ];
        List<string> stopIds  = [ ];
        string header = "", desc = "";
        string? url = null;
        long? activeStart = null, activeEnd = null;
        int effect = 0;

        int apos = 0;
        while (apos < alertSpan.Length) {
            if (!TryReadVarint(alertSpan, ref apos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);
            if (field == 1 && wire == 2) { // active_period
                if (!TryReadBytes(alertSpan, ref apos, out ReadOnlySpan<byte> tr)) break;
                int tpos = 0;
                while (tpos < tr.Length) {
                    if (!TryReadVarint(tr, ref tpos, out ulong tt)) break;
                    int tf = (int)(tt >> 3), tw = (int)(tt & 7);
                    if (tw == 0 && tf is 1 or 2) {
                        if (!TryReadVarint(tr, ref tpos, out ulong v)) break;
                        if (tf == 1 && activeStart is null) activeStart = (long)v;
                        else if (tf == 2) activeEnd = (long)v;
                    } else if (!SkipField(tr, ref tpos, tw)) break;
                }
            } else if (field == 5 && wire == 2) { // informed_entity
                if (!TryReadBytes(alertSpan, ref apos, out ReadOnlySpan<byte> ie)) break;
                int ipos = 0;
                while (ipos < ie.Length) {
                    if (!TryReadVarint(ie, ref ipos, out ulong it)) break;
                    int ifd = (int)(it >> 3), iw = (int)(it & 7);
                    if (iw == 2 && ifd is 2 or 5) {
                        if (!TryReadBytes(ie, ref ipos, out ReadOnlySpan<byte> s)) break;
                        string str = Encoding.UTF8.GetString(s);
                        if (ifd == 2) routeIds.Add(str);
                        else if (ifd == 5) stopIds.Add(str);
                    } else if (!SkipField(ie, ref ipos, iw)) break;
                }
            } else if (field == 7 && wire == 0) { // effect
                if (!TryReadVarint(alertSpan, ref apos, out ulong v)) break;
                effect = (int)v;
            } else if (field == 8 && wire == 2) { // url
                if (!TryReadBytes(alertSpan, ref apos, out ReadOnlySpan<byte> ts)) break;
                url = ParseTranslatedString(ts);
            } else if (field == 10 && wire == 2) { // header_text
                if (!TryReadBytes(alertSpan, ref apos, out ReadOnlySpan<byte> ts)) break;
                header = ParseTranslatedString(ts) ?? "";
            } else if (field == 11 && wire == 2) { // description_text
                if (!TryReadBytes(alertSpan, ref apos, out ReadOnlySpan<byte> ts)) break;
                desc = ParseTranslatedString(ts) ?? "";
            } else {
                if (!SkipField(alertSpan, ref apos, wire)) break;
            }
        }

        if (string.IsNullOrWhiteSpace(header) && string.IsNullOrWhiteSpace(desc)) return null;
        return new(id, routeIds, stopIds, header.Trim(), desc.Trim(), url, activeStart, activeEnd, effect);
    }

    static string? ParseTranslatedString(ReadOnlySpan<byte> span) {
        string? best = null;
        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);
            if (field == 1 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> tr)) break;
                string? text = null, lang = null;
                int tpos = 0;
                while (tpos < tr.Length) {
                    if (!TryReadVarint(tr, ref tpos, out ulong tt)) break;
                    int tf = (int)(tt >> 3), tw = (int)(tt & 7);
                    if (tw == 2 && tf is 1 or 2) {
                        if (!TryReadBytes(tr, ref tpos, out ReadOnlySpan<byte> s)) break;
                        if (tf == 1) text = Encoding.UTF8.GetString(s);
                        else lang = Encoding.UTF8.GetString(s);
                    } else if (!SkipField(tr, ref tpos, tw)) break;
                }
                if (!string.IsNullOrWhiteSpace(text)) {
                    if (best is null || string.Equals(lang, "cs", StringComparison.OrdinalIgnoreCase))
                        best = text;
                }
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }
        return best;
    }

    static void ParseFeedEntity(
        ReadOnlySpan<byte>      span,
        List<RtTripUpdate>      tripUpdates,
        List<RtVehiclePosition> vehiclePositions
    ) {
        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (field == 3 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> tuSpan)) break;
                tripUpdates.Add(ParseTripUpdate(tuSpan));
            } else if (field == 4 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> vpSpan)) break;
                RtVehiclePosition? vp = ParseVehiclePosition(vpSpan);
                if (vp is not null) vehiclePositions.Add(vp);
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }
    }

    static RtTripUpdate ParseTripUpdate(ReadOnlySpan<byte> span) {
        string? tripId = null, routeId = null, startTime = null, startDate = null;
        string? vehId = null, vehLabel = null;
        int? delay = null;
        List<RtStopTimeUpdate> stus = [ ];

        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (field == 1 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> td)) break;
                ParseTripDescriptor(td, ref tripId, ref routeId, ref startTime, ref startDate);
            } else if (field == 2 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> stu)) break;
                stus.Add(ParseStopTimeUpdate(stu));
            } else if (field == 3 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> vd)) break;
                ParseVehicleDescriptor(vd, ref vehId, ref vehLabel);
            } else if (field == 5 && wire == 0) {
                if (!TryReadVarint(span, ref pos, out ulong v)) break;
                delay = unchecked((int)(long)v);
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }

        return new(tripId, routeId, startTime, startDate, vehId, vehLabel, delay, stus);
    }

    static RtVehiclePosition? ParseVehiclePosition(ReadOnlySpan<byte> span) {
        string? tripId = null, routeId = null, startTime = null, startDate = null;
        string? vehId = null, vehLabel = null;
        float lat = 0f, lon = 0f;
        bool hasPos = false;

        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (field == 1 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> td)) break;
                ParseTripDescriptor(td, ref tripId, ref routeId, ref startTime, ref startDate);
            } else if (field == 2 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> ps)) break;
                hasPos = ParsePosition(ps, out lat, out lon);
            } else if (field == 8 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> vd)) break;
                ParseVehicleDescriptor(vd, ref vehId, ref vehLabel);
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }

        return hasPos ? new(tripId, routeId, startTime, startDate, vehId, vehLabel, lat, lon) : null;
    }

    static void ParseTripDescriptor(
        ReadOnlySpan<byte> span,
        ref string? tripId,
        ref string? routeId,
        ref string? startTime,
        ref string? startDate
    ) {
        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (wire == 2 && field is 1 or 2 or 3 or 5) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> s)) break;
                string str = Encoding.UTF8.GetString(s);
                switch (field) {
                    case 1: tripId    = str; break;
                    case 2: startTime = str; break;
                    case 3: startDate = str; break;
                    case 5: routeId   = str; break;
                }
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }
    }

    static void ParseVehicleDescriptor(
        ReadOnlySpan<byte> span,
        ref string? vehId,
        ref string? vehLabel
    ) {
        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (wire == 2 && field is 1 or 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> s)) break;
                string str = Encoding.UTF8.GetString(s);
                if (field == 1) vehId = str;
                else vehLabel = str;
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }
    }

    static RtStopTimeUpdate ParseStopTimeUpdate(ReadOnlySpan<byte> span) {
        uint seq = 0;
        string? stopId = null;
        int? arrDelay = null, depDelay = null;
        long? arrTime = null, depTime = null;

        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (field == 1 && wire == 0) {
                if (!TryReadVarint(span, ref pos, out ulong v)) break;
                seq = (uint)v;
            } else if (field == 2 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> ev)) break;
                ParseStopTimeEvent(ev, out arrDelay, out arrTime);
            } else if (field == 3 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> ev)) break;
                ParseStopTimeEvent(ev, out depDelay, out depTime);
            } else if (field == 4 && wire == 2) {
                if (!TryReadBytes(span, ref pos, out ReadOnlySpan<byte> s)) break;
                stopId = Encoding.UTF8.GetString(s);
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }

        return new(seq, stopId, arrDelay, arrTime, depDelay, depTime);
    }

    static void ParseStopTimeEvent(ReadOnlySpan<byte> span, out int? delay, out long? time) {
        delay = null;
        time = null;
        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (field == 1 && wire == 0) {
                if (!TryReadVarint(span, ref pos, out ulong v)) break;
                delay = unchecked((int)(long)v);
            } else if (field == 2 && wire == 0) {
                if (!TryReadVarint(span, ref pos, out ulong v)) break;
                time = unchecked((long)v);
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }
    }

    static bool ParsePosition(ReadOnlySpan<byte> span, out float lat, out float lon) {
        lat = 0f;
        lon = 0f;
        bool hasLat = false, hasLon = false;
        int pos = 0;
        while (pos < span.Length) {
            if (!TryReadVarint(span, ref pos, out ulong tag)) break;
            int field = (int)(tag >> 3);
            int wire  = (int)(tag & 7);

            if (field == 1 && wire == 5 && pos + 4 <= span.Length) {
                lat = BinaryPrimitives.ReadSingleLittleEndian(span.Slice(pos, 4));
                pos += 4;
                hasLat = true;
            } else if (field == 2 && wire == 5 && pos + 4 <= span.Length) {
                lon = BinaryPrimitives.ReadSingleLittleEndian(span.Slice(pos, 4));
                pos += 4;
                hasLon = true;
            } else {
                if (!SkipField(span, ref pos, wire)) break;
            }
        }
        return hasLat && hasLon && (lat != 0f || lon != 0f);
    }

    static bool TryReadVarint(ReadOnlySpan<byte> span, ref int pos, out ulong value) {
        value = 0;
        int shift = 0;
        while (pos < span.Length && shift < 64) {
            byte b = span[pos++];
            value |= (ulong)(b & 0x7F) << shift;
            if ((b & 0x80) == 0) return true;
            shift += 7;
        }
        return false;
    }

    static bool TryReadBytes(ReadOnlySpan<byte> span, ref int pos, out ReadOnlySpan<byte> slice) {
        slice = default;
        if (!TryReadVarint(span, ref pos, out ulong len)) return false;
        if (len > (ulong)(span.Length - pos)) return false;
        slice = span.Slice(pos, (int)len);
        pos += (int)len;
        return true;
    }

    static bool SkipField(ReadOnlySpan<byte> span, ref int pos, int wire) {
        switch (wire) {
            case 0: return TryReadVarint(span, ref pos, out _);
            case 1:
                if (pos + 8 > span.Length) return false;
                pos += 8;
                return true;
            case 2: return TryReadBytes(span, ref pos, out _);
            case 5:
                if (pos + 4 > span.Length) return false;
                pos += 4;
                return true;
            default:
                return false;
        }
    }
}

