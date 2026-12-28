namespace OpenTransit.Core;

public sealed record MhdTrutnovTariffResult(
    string  FromStop,
    string  ToStop,
    int     StopsCount,
    int     Zone,
    string  ZoneLabel,
    int     TicketCount,
    string  Validity,
    decimal CardPriceCzk,
    decimal CashPriceCzk,
    decimal ChildCardPriceCzk,
    decimal ChildCashPriceCzk
);

/// <summary>
/// Official MHD Trutnov tariff calculator (ARRIVA autobusy a.s. / Město Trutnov).
/// Single non-transferable ride:
/// - Zone I (up to 5 stops): 8 Kč card/IREDO (child 6-15: 4 Kč)
/// - Zone II (more than 5 stops): 10 Kč card/IREDO (child 6-15: 5 Kč)
/// - Cash at driver (Zone II only): 12 Kč (child 6-15: 6 Kč)
/// - Children under 6 and seniors 70+: free.
/// </summary>
public static class MhdTrutnovTariffCalculator {
    public static bool IsMhdTrutnovLeg(JourneyLeg leg, MetadataContext meta) {
        if (leg.IsTransfer) return false;
        TripMetadata tr = meta.GetTrip(leg.TripId);
        return tr.AgencyName.Contains("MHD Trutnov", StringComparison.OrdinalIgnoreCase)
            || tr.RouteId.StartsWith("jdf:route:6952", StringComparison.OrdinalIgnoreCase);
    }

    public static MhdTrutnovTariffResult? Calculate(
        IReadOnlyList<JourneyLeg> tripLegs,
        TimetableContext          ctx,
        MetadataContext           meta
    ) {
        List<JourneyLeg> mhdLegs = [ ];
        for (int i = 0; i < tripLegs.Count; i++) {
            if (IsMhdTrutnovLeg(tripLegs[i], meta)) {
                mhdLegs.Add(tripLegs[i]);
            }
        }
        if (mhdLegs.Count == 0) return null;

        HashSet<uint> neededTrips = mhdLegs.Select(l => l.TripId).ToHashSet();
        Dictionary<uint, List<Connection>> byTrip = new();
        ReadOnlySpan<Connection> connections = ctx.Connections.Span;
        for (int i = 0; i < connections.Length; i++) {
            uint tid = connections[i].TripId;
            if (!neededTrips.Contains(tid)) continue;
            if (!byTrip.TryGetValue(tid, out List<Connection>? list)) {
                list = [ ];
                byTrip[tid] = list;
            }
            list.Add(connections[i]);
        }
        foreach (List<Connection> list in byTrip.Values) {
            list.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));
        }

        int totalStops = 0;
        int maxZone = 1;
        decimal totalCard = 0m;
        decimal totalCash = 0m;
        decimal totalChildCard = 0m;
        decimal totalChildCash = 0m;
        List<string> zoneParts = [ ];

        foreach (JourneyLeg leg in mhdLegs) {
            int legStops = 1;
            if (byTrip.TryGetValue(leg.TripId, out List<Connection>? conns)) {
                int sIdx = conns.FindIndex(c => c.DepartureStopId == leg.DepartureStopId && c.DepartureTime == leg.DepartureTime);
                int eIdx = sIdx >= 0
                    ? conns.FindIndex(sIdx, c => c.ArrivalStopId == leg.ArrivalStopId && c.ArrivalTime == leg.ArrivalTime)
                    : -1;
                if (sIdx >= 0 && eIdx >= sIdx) {
                    legStops = eIdx - sIdx + 1;
                }
            }

            totalStops += legStops;
            bool isZone1 = legStops <= 5;
            if (!isZone1) maxZone = 2;

            totalCard      += isZone1 ? 8m  : 10m;
            totalCash      += 12m;
            totalChildCard += isZone1 ? 4m  : 5m;
            totalChildCash += 6m;
            zoneParts.Add(isZone1 ? "I. pásmo" : "II. pásmo");
        }

        string fromStop = meta.GetStop(mhdLegs[0].DepartureStopId).Name;
        string toStop   = meta.GetStop(mhdLegs[^1].ArrivalStopId).Name;
        string zoneLabel = mhdLegs.Count == 1
            ? (maxZone == 1 ? "I. pásmo (do 5 zastávek)" : "II. pásmo (nad 5 zastávek)")
            : $"{mhdLegs.Count}× nepřestupní ({string.Join(" + ", zoneParts)})";
        string validity = mhdLegs.Count == 1 ? "1 jízda (nepřestupní)" : $"{mhdLegs.Count}× 1 jízda (nepřestupní)";

        return new MhdTrutnovTariffResult(
            FromStop:          fromStop,
            ToStop:            toStop,
            StopsCount:        totalStops,
            Zone:              maxZone,
            ZoneLabel:         zoneLabel,
            TicketCount:       mhdLegs.Count,
            Validity:          validity,
            CardPriceCzk:      totalCard,
            CashPriceCzk:      totalCash,
            ChildCardPriceCzk: totalChildCard,
            ChildCashPriceCzk: totalChildCash
        );
    }
}

