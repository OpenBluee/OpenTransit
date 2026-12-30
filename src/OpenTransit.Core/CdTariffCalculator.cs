namespace OpenTransit.Core;

public sealed record CdTariffResult(
    string  FromStation,
    string  ToStation,
    int     DistanceKm,
    string  TariffName,
    string  Validity,
    decimal FlexiPriceCzk,
    decimal In25PriceCzk,
    decimal HalfPriceCzk);

public static class CdTariffCalculator {
    public static CdTariffResult? CalculateForJourney(
        IReadOnlyList<JourneyLeg>                tripLegs,
        IReadOnlyList<(StopMetadata Stop, ushort Time)> expandedStops,
        MetadataContext                          meta
    ) {
        string? firstStation = null;
        string? lastStation  = null;
        double  totalMeters  = 0;

        foreach (JourneyLeg leg in tripLegs) {
            TripMetadata tr = meta.GetTrip(leg.TripId);
            if (tr.RouteType != 2 ||
                !tr.AgencyName.Contains("České dráhy", StringComparison.OrdinalIgnoreCase)) {
                continue;
            }

            StopMetadata dep = meta.GetStop(leg.DepartureStopId);
            StopMetadata arr = meta.GetStop(leg.ArrivalStopId);

            // Skip legs fully within a single supported regional IDS
            if (SharesSameIds(dep, arr)) continue;

            firstStation ??= dep.Name;
            lastStation    = arr.Name;

            // Sum stop-to-stop distance along expandedStops for this leg
            int startIdx = -1;
            int endIdx   = -1;
            for (int i = 0; i < expandedStops.Count; i++) {
                if (startIdx == -1 && expandedStops[i].Stop.Index == dep.Index && expandedStops[i].Time == leg.DepartureTime) {
                    startIdx = i;
                } else if (startIdx != -1 && expandedStops[i].Stop.Index == arr.Index && expandedStops[i].Time == leg.ArrivalTime) {
                    endIdx = i;
                    break;
                }
            }

            if (startIdx != -1 && endIdx > startIdx) {
                for (int i = startIdx; i < endIdx; i++) {
                    double segM = DistanceMeters(expandedStops[i].Stop, expandedStops[i + 1].Stop);
                    // Longer express segments skip intermediate curves along rivers/valleys on Czech railways
                    double curveFactor = segM >= 25_000.0 ? 1.24 : segM >= 8_000.0 ? 1.16 : 1.10;
                    totalMeters += segM * curveFactor;
                }
            } else {
                double segM = DistanceMeters(dep, arr);
                double curveFactor = segM >= 25_000.0 ? 1.24 : segM >= 8_000.0 ? 1.16 : 1.10;
                totalMeters += segM * curveFactor;
            }
        }

        if (firstStation is null || lastStation is null || totalMeters <= 0) return null;

        int     km    = Math.Max(1, (int)Math.Round(totalMeters / 1000.0));
        decimal flexi = Math.Round(17m + km * 2.04m, 0);
        decimal in25  = Math.Round(flexi * 0.75m, 0);
        decimal half  = Math.Round(flexi * 0.50m, 0);

        return new(
            firstStation,
            lastStation,
            km,
            "Flexi základní (2. třída)",
            "do 24:00 následujícího dne",
            flexi,
            in25,
            half);
    }

    static bool SharesSameIds(StopMetadata a, StopMetadata b) {
        if (IredoTariffClient.ExtractIredoZoneCode(a) is not null &&
            IredoTariffClient.ExtractIredoZoneCode(b) is not null) return true;
        if (IdsJmkTariffCalculator.ExtractIdsJmkZones(a).Count > 0 &&
            IdsJmkTariffCalculator.ExtractIdsJmkZones(b).Count > 0) return true;
        if (IdolTariffClient.ExtractIdolZoneCode(a) is not null &&
            IdolTariffClient.ExtractIdolZoneCode(b) is not null) return true;
        if (PidTariffCalculator.ExtractPidZones(a).Count > 0 &&
            PidTariffCalculator.ExtractPidZones(b).Count > 0) return true;
        return false;
    }

    static double DistanceMeters(StopMetadata a, StopMetadata b) {
        double avgLat = (a.Latitude + b.Latitude) * 0.5 * (Math.PI / 180.0);
        double dLat   = (b.Latitude  - a.Latitude)  * 111320.0;
        double dLon   = (b.Longitude - a.Longitude) * 111320.0 * Math.Cos(avgLat);
        return Math.Sqrt(dLat * dLat + dLon * dLon);
    }
}

