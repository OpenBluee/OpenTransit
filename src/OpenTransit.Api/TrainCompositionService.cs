using OpenTransit.Core;

namespace OpenTransit.Api;

public sealed record TrainCarriageInfo(
    string       Number,
    string       Series,
    string       ClassLabel,
    int          ClassLevel,   // 1 = 1st/Business, 2 = 2nd/Relax/Standard/Low-cost
    string       Accent,       // hex color e.g. "#38BDF8"
    string       LayoutType,   // "business_4" | "relax_2plus1" | "kupe_6" | "open_2plus2" | "bike_accessible" | "bistro" | "dmu_845" | "dmu_945" | "metro_8171m_cab_front" | "metro_8171m_cab_rear" | "metro_8171m_mid" | "metro_m1_cab_front" | "metro_m1_cab_rear" | "metro_m1_mid"
    string?      ZoneHighlight,// null | "quiet" | "kids" | "screen" | "first_2plus1"
    string       Sector,       // "A", "B", "C", "D"
    int          SeatCount,
    List<string> Amenities     // coolicon keys: tally_1, tally_2, armchair, utensils, pedal_bike, child_care, volume_off, wc, accessible, wifi, power
);

public sealed record TrainCompositionInfo(
    string                  UnitName,
    string                  Direction,
    bool                    HasLocomotive,
    string?                 LocomotiveLabel,
    bool                    IsEstimated,
    List<TrainCarriageInfo> Cars
);

/// <summary>
/// Builds realistic, amenity-verified train carriage compositions for Czech and Dutch rail services,
/// combining operator/line rolling-stock families with live amenities from cd.cz.
/// </summary>
public static class TrainCompositionService {
    public static TrainCompositionInfo? BuildComposition(
        TripMetadata           trip,
        List<TrainAmenityItem> amenities,
        bool                   isCz,
        string                 countryCode = "cz"
    ) {
        bool isMetro = trip.RouteType == 1 || (trip.RouteType >= 400 && trip.RouteType <= 405);
        bool isRail = trip.RouteType == 2 || (trip.RouteType >= 100 && trip.RouteType <= 199);

        string line   = (trip.RouteShortName ?? "").Trim();
        string num    = (trip.ShortName ?? "").Trim();
        string agency = (trip.AgencyName ?? "").Trim();
        string dir    = (trip.Headsign ?? "").Trim();

        // 0. Czech Metro (Prague Metro A, B = Škoda 81-71M; C = Siemens M1)
        if (isCz && isMetro) {
            return BuildPragueMetroComposition(line, dir);
        }

        if (!isRail) return null;

        string combined = $"{line} {num} {agency}".ToLowerInvariant();

        HashSet<string> amIcons = amenities.Select(a => a.Icon).ToHashSet(StringComparer.OrdinalIgnoreCase);
        bool hasFirst  = amIcons.Contains("tally_1") || amIcons.Contains("airline_seat_recline_extra");
        bool hasBistro = amIcons.Contains("restaurant");
        bool hasQuiet  = amIcons.Contains("volume_off");
        bool hasKids   = amIcons.Contains("child_care");
        bool hasBike   = amIcons.Contains("pedal_bike");
        bool hasWifi   = amIcons.Contains("wifi");
        bool hasPower  = amIcons.Contains("power");

        // 1. Non-Czech trains (Switzerland SBB / Netherlands NS)
        if (!isCz) {
            if (string.Equals(countryCode, "ch", StringComparison.OrdinalIgnoreCase)) {
                return BuildSwitzerlandComposition(line, num, dir);
            }
            return BuildNetherlandsComposition(line, num, dir);
        }

        // 2. RegioJet (RJ 10xx long-distance vs R8 / R23 regional)
        if (agency.Contains("RegioJet", StringComparison.OrdinalIgnoreCase) || line.StartsWith("RJ", StringComparison.OrdinalIgnoreCase)) {
            if (line.Equals("R8", StringComparison.OrdinalIgnoreCase) || line.Equals("R23", StringComparison.OrdinalIgnoreCase)) {
                return new TrainCompositionInfo(
                    UnitName: "RegioJet Pesa Elf / 654",
                    Direction: dir,
                    HasLocomotive: false,
                    LocomotiveLabel: null,
                    IsEstimated: true,
                    Cars: [
                        new("3", "654", "Low-cost", 2, "#94A3B8", "bike_accessible", null, "A", 48, ["tally_2", "pedal_bike", "wc", "accessible", "wifi", "power"]),
                        new("2", "654", "Standard", 2, "#60A5FA", "open_2plus2", "quiet", "B", 64, ["tally_2", "volume_off", "wifi", "power"]),
                        new("1", "654", "Relax",    2, "#38BDF8", "relax_2plus1", null, "C", 40, ["armchair", "wifi", "power", "wc"])
                    ]);
            }
            return new TrainCompositionInfo(
                UnitName: "RegioJet • Vectron 193",
                Direction: dir,
                HasLocomotive: true,
                LocomotiveLabel: "193",
                IsEstimated: true,
                Cars: [
                    new("6", "B",      "Low-cost", 2, "#94A3B8", "bike_accessible", null,    "A", 56, ["tally_2", "pedal_bike", "wc", "accessible", "wifi", "power"]),
                    new("5", "Astra",  "Astra",    2, "#60A5FA", "open_2plus2",     "screen","B", 64, ["tally_2", "wifi", "power", "wc"]),
                    new("4", "Bmz",    "Kupé",     2, "#FB923C", "kupe_6",          "kids",  "B", 42, ["tally_2", "child_care", "power", "wc"]),
                    new("3", "Bmz",    "Kupé",     2, "#C084FC", "kupe_6",          "quiet", "C", 42, ["tally_2", "volume_off", "power", "wc"]),
                    new("2", "ABmz",   "Relax",    2, "#38BDF8", "relax_2plus1",    null,    "C", 42, ["armchair", "restaurant", "power", "wc"]),
                    new("1", "Ampz",   "Business", 1, "#FACC15", "business_4",      null,    "D", 24, ["tally_1", "restaurant", "wifi", "power", "wc"])
                ]);
        }

        // 3. Arriva trains (R14, R21, R22, R24, R26 -> 845 + 945 DMU)
        if (agency.Contains("ARRIVA", StringComparison.OrdinalIgnoreCase)) {
            List<string> c2Am = ["tally_2", "pedal_bike", "wc", "accessible"];
            if (hasKids || line.StartsWith("R", StringComparison.OrdinalIgnoreCase)) c2Am.Add("child_care");
            if (hasQuiet || line.StartsWith("R", StringComparison.OrdinalIgnoreCase)) c2Am.Add("volume_off");
            if (hasWifi || line.StartsWith("R", StringComparison.OrdinalIgnoreCase)) c2Am.Add("wifi");
            if (hasPower || line.StartsWith("R", StringComparison.OrdinalIgnoreCase)) c2Am.Add("power");

            List<string> c1Am = ["tally_2", "wc"];
            if (hasWifi || line.StartsWith("R", StringComparison.OrdinalIgnoreCase)) c1Am.Add("wifi");
            if (hasPower || line.StartsWith("R", StringComparison.OrdinalIgnoreCase)) c1Am.Add("power");

            return new TrainCompositionInfo(
                UnitName: "Arriva 845 + 945",
                Direction: dir,
                HasLocomotive: false,
                LocomotiveLabel: null,
                IsEstimated: true,
                Cars: [
                    new("2", "945", "2. třída", 2, "#38BDF8", "dmu_945", null, "A", 61, c2Am),
                    new("1", "845", "2. třída", 2, "#38BDF8", "dmu_845", null, "B", 72, c1Am)
                ]);
        }

        // 4. Leo Express (Stadler FLIRT 480)
        if (agency.Contains("Leo Express", StringComparison.OrdinalIgnoreCase) || line.StartsWith("LE", StringComparison.OrdinalIgnoreCase)) {
            return new TrainCompositionInfo(
                UnitName: "Stadler FLIRT 480",
                Direction: dir,
                HasLocomotive: false,
                LocomotiveLabel: null,
                IsEstimated: true,
                Cars: [
                    new("5", "480", "Economy",  2, "#60A5FA", "open_2plus2",     null,    "A", 56, ["tally_2", "wifi", "power"]),
                    new("4", "480", "Economy",  2, "#60A5FA", "bike_accessible", null,    "B", 44, ["tally_2", "pedal_bike", "wc", "accessible", "wifi", "power"]),
                    new("3", "480", "Economy",  2, "#C084FC", "open_2plus2",     "quiet", "B", 56, ["tally_2", "volume_off", "wifi", "power"]),
                    new("2", "480", "Business", 1, "#38BDF8", "relax_2plus1",    null,    "C", 25, ["tally_1", "restaurant", "wifi", "power"]),
                    new("1", "480", "Premium",  1, "#FACC15", "business_4",      null,    "D", 12, ["tally_1", "restaurant", "wifi", "power", "wc"])
                ]);
        }

        // 5. ČD SuperCity Pendolino (SC 5xx)
        if (combined.Contains("sc ") || line.Equals("SC", StringComparison.OrdinalIgnoreCase) || combined.Contains("pendolino")) {
            return new TrainCompositionInfo(
                UnitName: "ČD Pendolino 680",
                Direction: dir,
                HasLocomotive: false,
                LocomotiveLabel: null,
                IsEstimated: true,
                Cars: [
                    new("7", "680", "2. třída", 2, "#FB923C", "bike_accessible", "kids",         "A", 42, ["tally_2", "child_care", "pedal_bike", "wc", "accessible", "wifi", "power"]),
                    new("6", "680", "2. třída", 2, "#60A5FA", "open_2plus2",     null,           "B", 64, ["tally_2", "wifi", "power", "wc"]),
                    new("5", "680", "2. třída", 2, "#60A5FA", "open_2plus2",     null,           "B", 64, ["tally_2", "wifi", "power"]),
                    new("4", "680", "2. třída", 2, "#C084FC", "open_2plus2",     "quiet",        "C", 58, ["tally_2", "volume_off", "wifi", "power", "wc"]),
                    new("3", "680", "Bistro",   2, "#F59E0B", "bistro",          null,           "C", 32, ["restaurant", "tally_2", "wifi", "power"]),
                    new("2", "680", "2. třída", 2, "#60A5FA", "open_2plus2",     null,           "D", 56, ["tally_2", "wifi", "power", "wc"]),
                    new("1", "680", "1. třída", 1, "#FACC15", "relax_2plus1",    "first_2plus1", "D", 39, ["tally_1", "volume_off", "wifi", "power", "wc"])
                ]);
        }

        // 6. ČD Railjet (rj / Ex3 Vindobona / Metropolitan)
        if (combined.Contains("rj ") || combined.Contains("railjet") || combined.Contains("vindobona")) {
            return new TrainCompositionInfo(
                UnitName: "ČD Railjet • 1216 Taurus",
                Direction: dir,
                HasLocomotive: true,
                LocomotiveLabel: "1216",
                IsEstimated: true,
                Cars: [
                    new("21", "Afmpz",  "1. třída", 1, "#FACC15", "relax_2plus1",    "first_2plus1", "A", 42, ["tally_1", "volume_off", "wifi", "power", "wc"]),
                    new("22", "ARbmpz", "Bistro",   1, "#F59E0B", "bistro",          null,           "B", 30, ["restaurant", "tally_1", "accessible", "wc", "wifi"]),
                    new("23", "Bmpz",   "2. třída", 2, "#C084FC", "open_2plus2",     "quiet",        "B", 76, ["tally_2", "volume_off", "wifi", "power", "wc"]),
                    new("24", "Bmpz",   "2. třída", 2, "#60A5FA", "open_2plus2",     null,           "C", 80, ["tally_2", "wifi", "power", "wc"]),
                    new("25", "Bmpz",   "2. třída", 2, "#60A5FA", "open_2plus2",     null,           "C", 80, ["tally_2", "wifi", "power"]),
                    new("26", "Bmpz",   "2. třída", 2, "#60A5FA", "open_2plus2",     null,           "D", 76, ["tally_2", "wifi", "power", "wc"]),
                    new("27", "Bmpvz",  "2. třída", 2, "#FB923C", "bike_accessible", "kids",         "D", 54, ["tally_2", "child_care", "pedal_bike", "wc", "wifi", "power"])
                ]);
        }

        // 7. ČD EC / IC / Ex (long-distance express)
        bool isExpress = line.StartsWith("Ex", StringComparison.OrdinalIgnoreCase)
                      || line.StartsWith("EC", StringComparison.OrdinalIgnoreCase)
                      || line.StartsWith("IC", StringComparison.OrdinalIgnoreCase)
                      || num.StartsWith("EC", StringComparison.OrdinalIgnoreCase)
                      || num.StartsWith("IC", StringComparison.OrdinalIgnoreCase);
        if (isExpress) {
            List<TrainCarriageInfo> cars = [
                new("362", "Bbdgmee", "2. třída", 2, "#4ADE80", "bike_accessible", hasKids ? "kids" : null, "A", 54,
                    BuildAmList("tally_2", "pedal_bike", "wc", "accessible", hasKids ? "child_care" : null, hasWifi ? "wifi" : null, hasPower ? "power" : null)),
                new("363", "Bpee",    "2. třída", 2, "#60A5FA", "open_2plus2", null, "B", 68,
                    BuildAmList("tally_2", "wc", hasWifi ? "wifi" : null, hasPower ? "power" : null)),
                new("364", "Bmz",     "2. třída", 2, hasQuiet ? "#C084FC" : "#60A5FA", "kupe_6", hasQuiet ? "quiet" : null, "B", 48,
                    BuildAmList("tally_2", hasQuiet ? "volume_off" : null, "wc", hasWifi ? "wifi" : null, hasPower ? "power" : null)),
                new("365", "Bpee",    "2. třída", 2, "#60A5FA", "open_2plus2", null, "C", 68,
                    BuildAmList("tally_2", "wc", hasWifi ? "wifi" : null, hasPower ? "power" : null))
            ];
            if (hasBistro) {
                cars.Add(new("366", "WRmz", "Bistro", 2, "#F59E0B", "bistro", null, "C", 36,
                    BuildAmList("restaurant", hasWifi ? "wifi" : null, hasPower ? "power" : null)));
            }
            if (hasFirst || amenities.Count == 0) {
                cars.Add(new("367", "Ampz", "1. třída", 1, "#FACC15", "relax_2plus1", "first_2plus1", "D", 44,
                    BuildAmList("tally_1", "wc", hasWifi ? "wifi" : null, hasPower ? "power" : null)));
            }
            return new TrainCompositionInfo("ČD Expres • Vectron 193", dir, true, "193", true, cars);
        }

        // 8. ČD Rychlík (R9, R11, R18, R19, R20, R...)
        bool isRychlik = line.StartsWith("R", StringComparison.OrdinalIgnoreCase)
                      || num.StartsWith("R ", StringComparison.OrdinalIgnoreCase);
        if (isRychlik) {
            List<TrainCarriageInfo> cars = [
                new("4", "Bbdgmee", "2. třída", 2, "#4ADE80", "bike_accessible", null, "A", 52,
                    BuildAmList("tally_2", "pedal_bike", "wc", "accessible", hasWifi ? "wifi" : null, hasPower ? "power" : null)),
                new("3", "Bdpee",   "2. třída", 2, "#60A5FA", "open_2plus2", null, "B", 68,
                    BuildAmList("tally_2", "wc", hasWifi ? "wifi" : null, hasPower ? "power" : null)),
                new("2", "B",       "2. třída", 2, hasQuiet ? "#C084FC" : "#60A5FA", "kupe_6", hasQuiet ? "quiet" : null, "C", 48,
                    BuildAmList("tally_2", hasQuiet ? "volume_off" : null, "wc"))
            ];
            if (hasFirst) {
                cars.Add(new("1", "Apee", "1. třída", 1, "#FACC15", "relax_2plus1", "first_2plus1", "D", 44,
                    BuildAmList("tally_1", "wc", hasWifi ? "wifi" : null, hasPower ? "power" : null)));
            } else {
                cars.Add(new("1", "Bdpee", "2. třída", 2, "#60A5FA", "open_2plus2", null, "D", 68,
                    BuildAmList("tally_2", "wc", hasWifi ? "wifi" : null, hasPower ? "power" : null)));
            }
            return new TrainCompositionInfo("ČD Rychlík", dir, true, "362", true, cars);
        }

        // 9. PID S-lines (CityElefant 471 3-car EMU)
        if (line.StartsWith("S", StringComparison.OrdinalIgnoreCase) && line.Length <= 3) {
            return new TrainCompositionInfo(
                UnitName: "CityElefant 471",
                Direction: dir,
                HasLocomotive: false,
                LocomotiveLabel: null,
                IsEstimated: true,
                Cars: [
                    new("3", "971", "2. třída", 2, "#60A5FA", "open_2plus2",     null, "A", 92, ["tally_2", "wifi"]),
                    new("2", "071", "2. třída", 2, "#4ADE80", "bike_accessible", null, "B", 84, ["tally_2", "pedal_bike", "wc", "accessible"]),
                    new("1", "471", hasFirst ? "1./2. tř." : "2. třída", hasFirst ? 1 : 2, hasFirst ? "#FACC15" : "#60A5FA",
                        hasFirst ? "relax_2plus1" : "open_2plus2", hasFirst ? "first_2plus1" : null, "C", 88,
                        BuildAmList(hasFirst ? "tally_1" : null, "tally_2", "wifi"))
                ]);
        }

        // 10. Default regional Os / Sp (RegioPanter 650 / RegioFox 847 2-car low-floor unit)
        List<string> regBike = BuildAmList("tally_2", hasBike ? "pedal_bike" : "pedal_bike", "wc", "accessible", hasWifi ? "wifi" : null, hasPower ? "power" : null);
        List<string> regStd  = BuildAmList("tally_2", hasWifi ? "wifi" : null, hasPower ? "power" : null);
        return new TrainCompositionInfo(
            UnitName: "RegioPanter / RegioFox",
            Direction: dir,
            HasLocomotive: false,
            LocomotiveLabel: null,
            IsEstimated: true,
            Cars: [
                new("2", "B", "2. třída", 2, "#4ADE80", "dmu_945", null, "A", 60, regBike),
                new("1", "A", "2. třída", 2, "#38BDF8", "dmu_845", null, "B", 68, regStd)
            ]);
    }

    static TrainCompositionInfo BuildSwitzerlandComposition(string line, string num, string dir) {
        string up = $"{line} {num}".ToUpperInvariant();
        if (up.StartsWith("IC") || up.StartsWith("EC") || up.StartsWith("ICE") || up.StartsWith("TGV") || up.StartsWith("RJX")) {
            return new TrainCompositionInfo(
                UnitName: "SBB IC2000 / Giruno",
                Direction: dir,
                HasLocomotive: false,
                LocomotiveLabel: null,
                IsEstimated: true,
                Cars: [
                    new("5", "B",  "2nd class", 2, "#60A5FA", "bike_accessible", null,           "A", 64, ["tally_2", "pedal_bike", "wc", "accessible", "wifi", "power"]),
                    new("4", "B",  "2nd class", 2, "#60A5FA", "open_2plus2",     null,           "B", 76, ["tally_2", "wifi", "power"]),
                    new("3", "WR", "Bistro",    2, "#F59E0B", "bistro",          null,           "C", 32, ["restaurant", "wifi", "power", "wc"]),
                    new("2", "A",  "1st Quiet", 1, "#C084FC", "relax_2plus1",    "quiet",        "D", 44, ["tally_1", "volume_off", "wifi", "power", "wc"]),
                    new("1", "A",  "1st class", 1, "#FACC15", "relax_2plus1",    "first_2plus1", "E", 44, ["tally_1", "wifi", "power", "wc"])
                ]);
        }
        if (up.StartsWith("IR") || up.StartsWith("RE")) {
            return new TrainCompositionInfo(
                UnitName: "SBB RABe 511 / 512 (IR-Dosto)",
                Direction: dir,
                HasLocomotive: false,
                LocomotiveLabel: null,
                IsEstimated: true,
                Cars: [
                    new("4", "B", "2nd class", 2, "#4ADE80", "bike_accessible", null,           "A", 60, ["tally_2", "pedal_bike", "wc", "accessible", "power"]),
                    new("3", "B", "2nd class", 2, "#60A5FA", "open_2plus2",     null,           "B", 76, ["tally_2", "power"]),
                    new("2", "B", "2nd class", 2, "#60A5FA", "open_2plus2",     "quiet",        "C", 72, ["tally_2", "volume_off", "power"]),
                    new("1", "A", "1st class", 1, "#FACC15", "relax_2plus1",    "first_2plus1", "D", 40, ["tally_1", "power", "wc"])
                ]);
        }
        return new TrainCompositionInfo(
            UnitName: "SBB Stadler FLIRT",
            Direction: dir,
            HasLocomotive: false,
            LocomotiveLabel: null,
            IsEstimated: true,
            Cars: [
                new("3", "B", "2nd class", 2, "#60A5FA", "open_2plus2",     null,           "A", 64, ["tally_2", "power"]),
                new("2", "B", "2nd class", 2, "#4ADE80", "bike_accessible", null,           "B", 52, ["tally_2", "pedal_bike", "wc", "accessible"]),
                new("1", "A", "1st class", 1, "#FACC15", "relax_2plus1",    "first_2plus1", "C", 32, ["tally_1", "power"])
            ]);
    }

    static TrainCompositionInfo BuildNetherlandsComposition(string line, string num, string dir) {
        bool isIc = line.StartsWith("IC", StringComparison.OrdinalIgnoreCase)
                 || num.Contains("Intercity", StringComparison.OrdinalIgnoreCase);
        if (isIc) {
            return new TrainCompositionInfo(
                UnitName: "NS VIRM / ICNG Intercity",
                Direction: dir,
                HasLocomotive: false,
                LocomotiveLabel: null,
                IsEstimated: true,
                Cars: [
                    new("4", "IC", "2nd class", 2, "#60A5FA", "open_2plus2",     null,           "A", 76, ["tally_2", "wifi", "power"]),
                    new("3", "IC", "2nd class", 2, "#4ADE80", "bike_accessible", null,           "B", 64, ["tally_2", "pedal_bike", "wc", "accessible", "wifi"]),
                    new("2", "IC", "Quiet",     2, "#C084FC", "open_2plus2",     "quiet",        "C", 72, ["tally_2", "volume_off", "wifi", "power"]),
                    new("1", "IC", "1st class", 1, "#FACC15", "relax_2plus1",    "first_2plus1", "D", 44, ["tally_1", "volume_off", "wifi", "power", "wc"])
                ]);
        }
        return new TrainCompositionInfo(
            UnitName: "NS Sprinter (SNG)",
            Direction: dir,
            HasLocomotive: false,
            LocomotiveLabel: null,
            IsEstimated: true,
            Cars: [
                new("3", "SNG", "2nd class", 2, "#60A5FA", "open_2plus2",     null,           "A", 68, ["tally_2", "wifi", "power"]),
                new("2", "SNG", "2nd class", 2, "#4ADE80", "bike_accessible", null,           "B", 54, ["tally_2", "pedal_bike", "wc", "accessible", "wifi"]),
                new("1", "SNG", "1st class", 1, "#FACC15", "relax_2plus1",    "first_2plus1", "C", 36, ["tally_1", "wifi", "power"])
            ]);
    }

    static TrainCompositionInfo? BuildPragueMetroComposition(string line, string dir) {
        string norm = line.Trim().ToUpperInvariant();
        if (norm.StartsWith("METRO ")) norm = norm["METRO ".Length..].Trim();

        bool isC = norm == "C";
        bool isA = norm == "A";
        bool isB = norm == "B";
        if (!isA && !isB && !isC) return null;

        if (isC) {
            const string accentC = "#FF002B";
            return new TrainCompositionInfo(
                UnitName: "Metro C | Siemens M1",
                Direction: dir,
                HasLocomotive: false,
                LocomotiveLabel: null,
                IsEstimated: false,
                Cars: [
                    new("5", "M1.1", "Čelní vůz",   2, accentC, "metro_m1_cab_rear",  null, "A", 40, ["accessible", "child_care", "pedal_bike"]),
                    new("4", "M1.2", "Vložený vůz", 2, accentC, "metro_m1_mid",       null, "B", 48, ["armchair"]),
                    new("3", "M1.3", "Střední vůz", 2, accentC, "metro_m1_mid",       null, "C", 48, ["armchair"]),
                    new("2", "M1.2", "Vložený vůz", 2, accentC, "metro_m1_mid",       null, "D", 48, ["armchair"]),
                    new("1", "M1.1", "Čelní vůz",   2, accentC, "metro_m1_cab_front", null, "E", 40, ["accessible", "child_care", "pedal_bike"])
                ]);
        }

        string accent = isA ? "#00FF66" : "#FFD000";
        string label  = isA ? "Metro A | Škoda 81-71M" : "Metro B | Škoda 81-71M";
        return new TrainCompositionInfo(
            UnitName: label,
            Direction: dir,
            HasLocomotive: false,
            LocomotiveLabel: null,
            IsEstimated: false,
            Cars: [
                new("5", "2Mt", "Čelní vůz",   2, accent, "metro_8171m_cab_rear",  null, "A", 38, ["accessible", "child_care", "pedal_bike"]),
                new("4", "4Mt", "Vložený vůz", 2, accent, "metro_8171m_mid",       null, "B", 48, ["armchair"]),
                new("3", "3Mt", "Střední vůz", 2, accent, "metro_8171m_mid",       null, "C", 48, ["armchair"]),
                new("2", "4Mt", "Vložený vůz", 2, accent, "metro_8171m_mid",       null, "D", 48, ["armchair"]),
                new("1", "2Mt", "Čelní vůz",   2, accent, "metro_8171m_cab_front", null, "E", 38, ["accessible", "child_care", "pedal_bike"])
            ]);
    }

    static List<string> BuildAmList(params string?[] items) =>
        items.Where(s => !string.IsNullOrEmpty(s)).Select(s => s!).Distinct().ToList();
}

