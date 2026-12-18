using System.Collections.Concurrent;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace OpenTransit.Api;

public sealed record TrainAmenityItem(
    string Icon,
    string Text,
    bool   IsRestriction = false
);

/// <summary>
/// Fetches official ČD train amenities (Wi-Fi, 230V, quiet zone, bistro/restaurant car,
/// bike/stroller carriage, mandatory reservation, air conditioning, etc.) from cd.cz/vlak/{num}/.
/// Cached per train number for 6 hours so route searches stay instant.
/// </summary>
public sealed partial class TrainAmenitiesService {
    readonly HttpClient _http;
    readonly ConcurrentDictionary<string, (DateTime ExpiresUtc, List<TrainAmenityItem> Items)> _cache = new();

    public TrainAmenitiesService() {
        _http = new HttpClient { Timeout = TimeSpan.FromSeconds(7) };
        _http.DefaultRequestHeaders.UserAgent.ParseAdd("Mozilla/5.0 (X11; Linux x86_64) OpenTransit/1.12");
    }

    public async Task<List<TrainAmenityItem>> GetTrainAmenitiesAsync(string? shortName, string? routeShortName, int routeType, CancellationToken ct = default) {
        bool isRail = routeType == 2 || (routeType >= 100 && routeType <= 199);
        if (!isRail) return [ ];

        string? trainNum = ExtractTrainNumber(shortName) ?? ExtractTrainNumber(routeShortName);
        if (string.IsNullOrEmpty(trainNum)) return [ ];

        if (_cache.TryGetValue(trainNum, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
            return cached.Items;
        }

        List<TrainAmenityItem> items = [ ];
        try {
            string html = await _http.GetStringAsync($"https://www.cd.cz/vlak/{trainNum}/", ct);
            HashSet<string> seen = new(StringComparer.OrdinalIgnoreCase);

            foreach (Match m in AmenityRegex().Matches(html)) {
                string rawTitle = UnescapeJson(m.Groups["title"].Value).Trim();
                string css      = m.Groups["css"].Value;
                bool   restr    = m.Groups["restr"].Value == "true";

                if (string.IsNullOrWhiteSpace(rawTitle)) continue;
                string normalized = CapitalizeFirst(rawTitle);
                if (!seen.Add(normalized)) continue;

                items.Add(new(MapCssToIcon(css, rawTitle), normalized, restr));
            }
        } catch {
            // Best-effort enrichment; cache empty briefly so we don't hammer cd.cz on failures
            _cache[trainNum] = (DateTime.UtcNow.AddMinutes(10), items);
            return items;
        }

        _cache[trainNum] = (DateTime.UtcNow.AddHours(6), items);
        return items;
    }

    static string? ExtractTrainNumber(string? text) {
        if (string.IsNullOrWhiteSpace(text)) return null;
        Match m = TrainNumRegex().Match(text);
        return m.Success ? m.Groups[1].Value : null;
    }

    static string UnescapeJson(string s) {
        try { return JsonSerializer.Deserialize<string>($"\"{s}\"") ?? s; }
        catch { return s; }
    }

    static string CapitalizeFirst(string s) =>
        s.Length == 0 ? s : char.ToUpperInvariant(s[0]) + s[1..];

    static string MapCssToIcon(string css, string title) {
        string c = css.ToLowerInvariant();
        string t = title.ToLowerInvariant();
        if (c.Contains("wifi") || t.Contains("bezdrátov") || t.Contains("wi-fi")) return "wifi";
        if (c.Contains("plug") || t.Contains("230 v") || t.Contains("zásuvk")) return "power";
        if (c.Contains("restaurant") || c.Contains("bistro") || t.Contains("restaurač") || t.Contains("občerstven")) return "restaurant";
        if (c.Contains("silent") || c.Contains("quiet") || t.Contains("tichý")) return "volume_off";
        if (c.Contains("reservation") || t.Contains("rezervac") || t.Contains("místenk")) return "confirmation_number";
        if (c.Contains("bike") || c.Contains("bicycle") || t.Contains("jízdních kol") || t.Contains("kolo")) return "pedal_bike";
        if (c.Contains("child") || c.Contains("cinema") || c.Contains("kids") || t.Contains("dětsk")) return "child_care";
        if (c.Contains("wheelchair") || c.Contains("handicap") || t.Contains("vozíč")) return "accessible";
        if (c.Contains("air") || t.Contains("klimatiz")) return "ac_unit";
        if (c.Contains("first") || c.Contains("class1") || t.Contains("1. vozov") || t.Contains("1. tříd")) return "tally_1";
        if (c.Contains("second") || c.Contains("class2") || t.Contains("2. vozov") || t.Contains("2. tříd")) return "tally_2";
        if (c.Contains("business")) return "airline_seat_recline_extra";
        if (c.Contains("signal") || t.Contains("palubní portál")) return "router";
        if (c.Contains("woman") || c.Contains("ladies") || t.Contains("ženy")) return "wc";
        return "train";
    }

    [GeneratedRegex(@"""title""\s*:\s*""(?<title>(?:\\.|[^""\\])+)""\s*,\s*""css""\s*:\s*""(?<css>[^""]*)""\s*,\s*""code""\s*:\s*""[^""]*""\s*,\s*""restriction""\s*:\s*(?<restr>true|false)", RegexOptions.Compiled)]
    private static partial Regex AmenityRegex();

    [GeneratedRegex(@"\b(\d{2,6})\b", RegexOptions.Compiled)]
    private static partial Regex TrainNumRegex();
}

