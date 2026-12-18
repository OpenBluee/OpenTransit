using System.Globalization;
using System.Text;
using OpenTransit.Core;

namespace OpenTransit.Api;

public sealed record StopSearchResult(
    uint   Index,
    string Name,
    string GtfsId,
    float  Latitude,
    float  Longitude,
    string ZoneId,
    string StopType,   // "city", "train", "metro", "tram", "bus"
    int    StopCount   // > 0 for cities
);

public sealed class StopSearchIndex {
    public const uint CityIndexOffset = 10_000_000;

    readonly record struct CityEntry(
        uint     VirtualIndex,
        string   Name,
        string   FoldedName,
        string   Acronym,
        string[] Tokens,
        uint[]   StopIndices,
        float    Latitude,
        float    Longitude,
        string   ZoneId
    );

    readonly record struct StationEntry(
        uint     Index,
        string   Name,
        string   FoldedName,
        string   Acronym,
        string   CityAcronym,
        string[] Tokens,
        string   GtfsId,
        float    Latitude,
        float    Longitude,
        string   ZoneId,
        string   StopType
    );

    readonly TimetableContext            _ctx;
    readonly string[]                    _stopTypes;
    readonly List<CityEntry>             _cities   = [ ];
    readonly List<StationEntry>          _stations = [ ];
    readonly Dictionary<uint, CityEntry> _cityByVirtualIndex = new();

    public StopSearchIndex(TimetableContext ctx) {
        _ctx = ctx;
        MetadataContext? meta = ctx.Metadata;
        if (meta is null) {
            _stopTypes = [ ];
            return;
        }

        int stopCount = meta.Stops.Length;
        // Bitmask per stop: 1 = bus, 2 = tram, 4 = train, 8 = metro
        byte[] modeMask = new byte[stopCount];
        ReadOnlySpan<Connection> conns = ctx.Connections.Span;
        for (int i = 0; i < conns.Length; i++) {
            ref readonly Connection c = ref conns[i];
            int rt = meta.GetTrip(c.TripId).RouteType;
            byte bit = rt switch {
                1 => 8,
                2 or 100 or 101 or 102 or 106 or 109 => 4,
                0 => 2,
                _ => 1
            };
            if (c.DepartureStopId < stopCount) modeMask[c.DepartureStopId] |= bit;
            if (c.ArrivalStopId < stopCount)   modeMask[c.ArrivalStopId]   |= bit;
        }

        // Propagate child platform modes up to parent station
        Dictionary<string, uint> gtfsToIndex = new(stopCount, StringComparer.OrdinalIgnoreCase);
        for (int i = 0; i < stopCount; i++) {
            string gid = meta.Stops[i].GtfsId;
            if (!string.IsNullOrEmpty(gid)) gtfsToIndex[gid] = meta.Stops[i].Index;
        }
        for (int i = 0; i < stopCount; i++) {
            string parentId = meta.Stops[i].ParentGtfsId;
            if (!string.IsNullOrEmpty(parentId) && gtfsToIndex.TryGetValue(parentId, out uint pIdx)) {
                modeMask[pIdx] |= modeMask[i];
            }
        }

        _stopTypes = new string[stopCount];
        Dictionary<string, List<StopMetadata>> cityGroups = new(StringComparer.OrdinalIgnoreCase);

        for (int i = 0; i < stopCount; i++) {
            ref readonly StopMetadata s = ref meta.Stops[i];
            byte m = modeMask[i];
            string stType = ResolveStopType(m, s.Name);
            _stopTypes[i] = stType;

            if (!s.IsParentStation && !string.IsNullOrEmpty(s.ParentGtfsId)) continue;
            if (string.IsNullOrWhiteSpace(s.Name)) continue;

            string folded = Fold(s.Name);
            string[] tokens = Tokenize(folded);
            string? city = ExtractCityName(s.Name);
            string cityAcronym = !string.IsNullOrEmpty(city) ? BuildAcronym(Tokenize(Fold(city))) : "";

            _stations.Add(new StationEntry(
                Index:       s.Index,
                Name:        s.Name,
                FoldedName:  folded,
                Acronym:     BuildAcronym(tokens),
                CityAcronym: cityAcronym,
                Tokens:      tokens,
                GtfsId:      s.GtfsId,
                Latitude:    s.Latitude,
                Longitude:   s.Longitude,
                ZoneId:      s.ZoneId,
                StopType:    stType
            ));

            if (!string.IsNullOrEmpty(city)) {
                if (!cityGroups.TryGetValue(city, out var list)) {
                    list = [ ];
                    cityGroups[city] = list;
                }
                list.Add(s);
            }
        }

        uint nextCityId = 0;
        foreach ((string cityName, List<StopMetadata> members) in cityGroups) {
            if (members.Count < 2) continue;

            uint virtualIdx = CityIndexOffset + nextCityId++;
            uint[] indices = members.Select(m => m.Index).Distinct().ToArray();

            double sumLat = 0, sumLon = 0;
            int geoCount = 0;
            string zone = "";
            foreach (StopMetadata m in members) {
                if (m.Latitude != 0 || m.Longitude != 0) {
                    sumLat += m.Latitude;
                    sumLon += m.Longitude;
                    geoCount++;
                }
                if (string.IsNullOrEmpty(zone) && !string.IsNullOrEmpty(m.ZoneId)) {
                    zone = m.ZoneId;
                }
            }

            string foldedCity = Fold(cityName);
            string[] cityTokens = Tokenize(foldedCity);
            CityEntry entry = new(
                VirtualIndex: virtualIdx,
                Name:         cityName,
                FoldedName:   foldedCity,
                Acronym:      BuildAcronym(cityTokens),
                Tokens:       cityTokens,
                StopIndices:  indices,
                Latitude:     geoCount > 0 ? (float)(sumLat / geoCount) : 0f,
                Longitude:    geoCount > 0 ? (float)(sumLon / geoCount) : 0f,
                ZoneId:       zone
            );
            _cities.Add(entry);
            _cityByVirtualIndex[virtualIdx] = entry;
        }
    }

    public string GetStopType(uint stopIndex) =>
        stopIndex >= CityIndexOffset
            ? "city"
            : (stopIndex < _stopTypes.Length ? _stopTypes[stopIndex] : "bus");

    public bool IsCity(uint id) => id >= CityIndexOffset && _cityByVirtualIndex.ContainsKey(id);

    public IReadOnlyList<uint> ResolveStopIds(uint id) {
        if (id >= CityIndexOffset && _cityByVirtualIndex.TryGetValue(id, out CityEntry city)) {
            return city.StopIndices;
        }
        return [ id ];
    }

    public string GetDisplayName(uint id) {
        if (id >= CityIndexOffset && _cityByVirtualIndex.TryGetValue(id, out CityEntry city)) {
            return city.Name;
        }
        return _ctx.Metadata?.GetStop(id).Name ?? "";
    }

    static readonly Dictionary<string, string> CityExonymAliases = new(StringComparer.OrdinalIgnoreCase) {
        ["drazdany"] = "dresden",
        ["viden"]    = "wien",
        ["vienna"]   = "wien",
        ["mnichov"]  = "munchen",
        ["munich"]   = "munchen",
        ["norimberk"] = "nurnberg",
        ["nuremberg"] = "nurnberg",
        ["varsava"]  = "warszawa",
        ["warsaw"]   = "warszawa",
        ["krakov"]   = "krakow",
        ["vratislav"] = "wroclaw",
        ["rezno"]    = "regensburg",
        ["pasov"]    = "passau",
        ["linec"]    = "linz",
        ["curych"]   = "zurich",
        ["brusel"]   = "bruxelles",
        ["brussels"] = "bruxelles",
        ["benatky"]  = "venezia",
        ["venice"]   = "venezia",
        ["prague"]   = "praha",
        ["budapest"] = "budapest"
    };

    static string ApplyExonymAliases(string folded) {
        if (CityExonymAliases.TryGetValue(folded, out string? exact)) return exact;
        string[] parts = folded.Split(' ', StringSplitOptions.RemoveEmptyEntries);
        bool changed = false;
        for (int i = 0; i < parts.Length; i++) {
            if (CityExonymAliases.TryGetValue(parts[i], out string? mapped)) {
                parts[i] = mapped;
                changed = true;
            }
        }
        return changed ? string.Join(' ', parts) : folded;
    }

    public List<StopSearchResult> Search(string query, int limit = 10) {
        if (string.IsNullOrWhiteSpace(query)) return [ ];
        string foldedQ = ApplyExonymAliases(Fold(query.Trim()));
        if (foldedQ.Length == 0) return [ ];
        string[] qTokens = Tokenize(foldedQ);
        if (qTokens.Length == 0) return [ ];

        // Score-ranked results (higher score = better match)
        List<(double Score, StopSearchResult Result)> scored = new(limit * 4);
        HashSet<uint> seen = [ ];

        // 1. Score cities (exact, acronym, prefix, multi-token, contains, and fuzzy)
        foreach (CityEntry c in _cities) {
            double sc = ScoreCity(c, foldedQ, qTokens);
            if (sc > 0 && seen.Add(c.VirtualIndex)) {
                scored.Add((sc, new(c.VirtualIndex, c.Name, $"CITY:{c.Name}", c.Latitude, c.Longitude, c.ZoneId, "city", c.StopIndices.Length)));
            }
        }

        // 2. Fast pass on stations (exact, prefix, acronym, multi-token, contains)
        int directStationHits = 0;
        foreach (StationEntry s in _stations) {
            double sc = ScoreStationDirect(s, foldedQ, qTokens);
            if (sc > 0 && seen.Add(s.Index)) {
                scored.Add((sc, new(s.Index, s.Name, s.GtfsId, s.Latitude, s.Longitude, s.ZoneId, s.StopType, 0)));
                directStationHits++;
            }
        }

        // 3. Fuzzy pass on stations if direct hits are sparse (handles typos & transpositions like "Turtnov", "Duvr posta", "Miltin")
        if (directStationHits < limit && foldedQ.Length >= 3) {
            foreach (StationEntry s in _stations) {
                if (seen.Contains(s.Index)) continue;
                double sc = ScoreStationFuzzy(s, qTokens);
                if (sc > 0 && seen.Add(s.Index)) {
                    scored.Add((sc, new(s.Index, s.Name, s.GtfsId, s.Latitude, s.Longitude, s.ZoneId, s.StopType, 0)));
                }
            }
        }

        // Cap cities to at most 3 near top so individual stops always remain visible
        var ordered = scored.OrderByDescending(x => x.Score).ToList();
        List<StopSearchResult> finalResults = new(limit);
        int cityCount = 0;
        foreach (var item in ordered) {
            if (finalResults.Count >= limit) break;
            if (item.Result.StopType == "city") {
                if (cityCount >= 3 && ordered.Count > limit) continue;
                cityCount++;
            }
            finalResults.Add(item.Result);
        }

        // Fallback: if "City, StopName" had 0 hits (e.g. "Den Haag, Kurhaus" where feed omits city prefix), search the stop part
        if (finalResults.Count == 0) {
            int commaIdx = query.LastIndexOf(',');
            if (commaIdx >= 0 && commaIdx + 1 < query.Length) {
                string sub = query[(commaIdx + 1)..].Trim();
                if (sub.Length >= 3) {
                    return Search(sub, limit);
                }
            }
        }
        return finalResults;
    }

    static double ScoreCity(CityEntry c, string foldedQ, string[] qTokens) {
        double popBoost = Math.Min(12.0, Math.Log10(c.StopIndices.Length + 1) * 6.0);

        if (c.FoldedName == foldedQ) return 1000.0 + popBoost;
        if (qTokens.Length == 1 && c.Acronym.Length >= 2 && c.Acronym == foldedQ) return 960.0 + popBoost;
        if (c.FoldedName.StartsWith(foldedQ, StringComparison.Ordinal)) return 880.0 + popBoost;
        if (qTokens.Length == 1 && c.Acronym.Length >= 3 && foldedQ.Length >= 2 && c.Acronym.StartsWith(foldedQ, StringComparison.Ordinal)) {
            return 780.0 + popBoost;
        }
        if (c.FoldedName.Contains(foldedQ, StringComparison.Ordinal)) return 640.0 + popBoost;

        // Multi-token prefix match (e.g. "dvur kral" -> "dvur kralove nad labem")
        if (qTokens.Length >= 2 && AllTokensPrefixMatch(c.Tokens, qTokens)) {
            return 840.0 + popBoost;
        }

        // Fuzzy match on city name (typos / transpositions like "Turtnov", "Prhaa", "Miltin")
        if (foldedQ.Length >= 3) {
            if (qTokens.Length == 1) {
                int maxDist = foldedQ.Length >= 7 ? 2 : 1;
                int d = DamerauLevenshteinBounded(foldedQ, c.FoldedName, maxDist);
                if (d <= maxDist) return 700.0 - d * 90.0 + popBoost;

                // Also allow fuzzy match against first token of multi-word city (e.g. "Hradce" -> "Hradec Kralove")
                if (c.Tokens.Length > 1 && c.Tokens[0].Length >= 3) {
                    int dt = DamerauLevenshteinBounded(foldedQ, c.Tokens[0], maxDist);
                    if (dt <= maxDist) return 620.0 - dt * 90.0 + popBoost;
                }
            } else {
                int totalErr = FuzzyMultiTokenMatch(c.Tokens, c.Acronym, qTokens);
                if (totalErr >= 0) return 660.0 - totalErr * 70.0 + popBoost;
            }
        }

        return 0;
    }

    static double ScoreStationDirect(StationEntry s, string foldedQ, string[] qTokens) {
        if (s.FoldedName == foldedQ) return 950.0;
        if (s.FoldedName.StartsWith(foldedQ, StringComparison.Ordinal)) return 820.0;

        // Acronym match: e.g. "dknl" -> stops in Dvůr Králové nad Labem, or "dknl posta" -> "Dvůr Králové nad Labem, pošta"
        if (qTokens.Length == 1 && s.Acronym.Length >= 2 && s.Acronym == foldedQ) return 790.0;
        if (qTokens.Length == 1 && s.CityAcronym.Length >= 2 && s.CityAcronym == foldedQ) return 740.0;
        if (qTokens.Length >= 2 && s.CityAcronym.Length >= 2 && s.CityAcronym == qTokens[0]) {
            // Rest of tokens match station tokens
            if (AllTokensPrefixMatch(s.Tokens, qTokens.AsSpan(1))) return 890.0;
        }

        if (qTokens.Length >= 2 && AllTokensPrefixMatch(s.Tokens, qTokens)) return 800.0;
        if (s.FoldedName.Contains(foldedQ, StringComparison.Ordinal)) return 580.0;
        return 0;
    }

    static double ScoreStationFuzzy(StationEntry s, string[] qTokens) {
        int totalErr = FuzzyMultiTokenMatch(s.Tokens, s.CityAcronym, qTokens);
        if (totalErr < 0) return 0;
        return 520.0 - totalErr * 80.0;
    }

    static bool AllTokensPrefixMatch(string[] targetTokens, ReadOnlySpan<string> queryTokens) {
        for (int q = 0; q < queryTokens.Length; q++) {
            string qt = queryTokens[q];
            bool found = false;
            for (int t = 0; t < targetTokens.Length; t++) {
                if (targetTokens[t].StartsWith(qt, StringComparison.Ordinal)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    /// <summary>
    /// Returns total edit distance if every query token matches some target token (or acronym), or -1 if no match.
    /// </summary>
    static int FuzzyMultiTokenMatch(string[] targetTokens, string acronym, string[] qTokens) {
        int totalErr = 0;
        for (int q = 0; q < qTokens.Length; q++) {
            string qt = qTokens[q];
            if (q == 0 && acronym.Length >= 2 && acronym == qt) continue;

            int maxDist = qt.Length >= 7 ? 2 : (qt.Length >= 3 ? 1 : 0);
            int best = int.MaxValue;
            for (int t = 0; t < targetTokens.Length; t++) {
                string tt = targetTokens[t];
                if (tt.StartsWith(qt, StringComparison.Ordinal)) {
                    best = 0;
                    break;
                }
                if (maxDist == 0) continue;
                int d = DamerauLevenshteinBounded(qt, tt, maxDist);
                if (d < best) {
                    best = d;
                    if (best == 0) break;
                }
            }
            if (best > maxDist) return -1;
            totalErr += best;
            if (totalErr > 3) return -1;
        }
        return totalErr;
    }

    /// <summary>
    /// Optimal String Alignment (Damerau-Levenshtein) distance with early-exit bound (supports 1-cost adjacent transpositions).
    /// </summary>
    static int DamerauLevenshteinBounded(string a, string b, int maxDist) {
        int n = a.Length;
        int m = b.Length;
        if (Math.Abs(n - m) > maxDist) return maxDist + 1;
        if (n == 0) return m;
        if (m == 0) return n;

        // Stack-allocate small buffers for zero GC pressure on hot search loop
        Span<int> prev2 = stackalloc int[m + 1];
        Span<int> prev1 = stackalloc int[m + 1];
        Span<int> curr  = stackalloc int[m + 1];

        for (int j = 0; j <= m; j++) prev1[j] = j;

        for (int i = 1; i <= n; i++) {
            curr[0] = i;
            int rowMin = curr[0];
            char ca = a[i - 1];

            for (int j = 1; j <= m; j++) {
                char cb = b[j - 1];
                int cost = ca == cb ? 0 : 1;
                int del = prev1[j] + 1;
                int ins = curr[j - 1] + 1;
                int sub = prev1[j - 1] + cost;
                int val = del < ins ? (del < sub ? del : sub) : (ins < sub ? ins : sub);

                if (i > 1 && j > 1 && ca == b[j - 2] && a[i - 2] == cb) {
                    int trans = prev2[j - 2] + 1;
                    if (trans < val) val = trans;
                }

                curr[j] = val;
                if (val < rowMin) rowMin = val;
            }

            if (rowMin > maxDist) return maxDist + 1;

            prev1.CopyTo(prev2);
            curr.CopyTo(prev1);
        }

        return prev1[m];
    }

    static string[] Tokenize(string folded) =>
        folded.Split([' ', ',', '.', '-', '/', '(', ')'], StringSplitOptions.RemoveEmptyEntries);

    static string BuildAcronym(string[] tokens) {
        if (tokens.Length < 2) return "";
        StringBuilder sb = new(tokens.Length);
        foreach (string t in tokens) {
            if (t.Length > 0 && char.IsLetter(t[0])) sb.Append(t[0]);
        }
        return sb.ToString();
    }

    static string ResolveStopType(byte mask, string name) {
        if ((mask & 8) != 0) return "metro";
        if ((mask & 4) != 0) return "train";
        if ((mask & 2) != 0) return "tram";
        if (name.Contains("nádraží", StringComparison.OrdinalIgnoreCase) ||
            name.Contains("hl.n.", StringComparison.OrdinalIgnoreCase) ||
            name.Contains("hl. n.", StringComparison.OrdinalIgnoreCase)) {
            return "train";
        }
        return "bus";
    }

    static string? ExtractCityName(string stopName) {
        int comma = stopName.IndexOf(',');
        if (comma > 1) {
            return stopName[..comma].Trim();
        }
        string[] railSuffixes = [
            " hlavní nádraží", " hl. n.", " hl.n.",
            " železniční stanice", " žel. st.", " žel.st.",
            " nádraží", " město", " zastávka", " zast.",
            " střed", " dolní nádraží", " horní nádraží"
        ];
        foreach (string suf in railSuffixes) {
            if (stopName.EndsWith(suf, StringComparison.OrdinalIgnoreCase) && stopName.Length > suf.Length + 1) {
                return stopName[..^suf.Length].Trim();
            }
        }
        return null;
    }

    static string Fold(string text) {
        string norm = text.Normalize(NormalizationForm.FormD);
        StringBuilder sb = new(norm.Length);
        foreach (char ch in norm) {
            if (CharUnicodeInfo.GetUnicodeCategory(ch) != UnicodeCategory.NonSpacingMark) {
                sb.Append(char.ToLowerInvariant(ch));
            }
        }
        string s = sb.ToString();
        // Normalize common Czech transit stop synonyms so e.g. "autobusové stanice" matches "autobusové stanoviště" / "aut. st."
        s = s.Replace("autobusove stanoviste", "autst")
             .Replace("autobusova stanice", "autst")
             .Replace("autobusove stanice", "autst")
             .Replace("autobusove nadrazi", "autst")
             .Replace("autobusovy terminal", "autst")
             .Replace("aut. st.", "autst")
             .Replace("aut.st.", "autst")
             .Replace("aut. nadr.", "autst")
             .Replace("hlavni nadrazi", "hln")
             .Replace("hl. n.", "hln")
             .Replace("hl.n.", "hln")
             .Replace("zeleznicni stanice", "zelst")
             .Replace("zel. st.", "zelst")
             .Replace("zel.st.", "zelst")
             // Dutch abbreviations (e.g. "Alphen aan den Rijn" <-> "Alphen a/d Rijn")
             .Replace(" aan den ", " ad ")
             .Replace(" aan de ", " ad ")
             .Replace(" a/d ", " ad ")
             .Replace(" a.d. ", " ad ")
             .Replace(" a d ", " ad ");
        return s;
    }
}
