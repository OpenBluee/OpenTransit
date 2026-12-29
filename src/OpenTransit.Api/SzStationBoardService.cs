using System.Collections.Concurrent;
using System.Globalization;
using System.Net;
using System.Text;
using System.Text.RegularExpressions;

namespace OpenTransit.Api;

public sealed record SzBoardEntry(
    string DepartureTime,
    string DelayText,
    string TrainName,
    string TrainDigits,
    string Line,
    string Destination,
    string PlatformTrack
);

/// <summary>
/// Live official Správa železnic station departure boards (provoz.spravazeleznic.cz/tabule)
/// providing real-time platform & track assignments (nástupiště / kolej) for Czech rail stations.
/// </summary>
public sealed class SzStationBoardService(IHttpClientFactory httpFactory) {
    private sealed record BoardCache(List<SzBoardEntry> Entries, DateTime ExpiresUtc);

    private readonly ConcurrentDictionary<string, Dictionary<string, string>> _letterIndex = new(StringComparer.OrdinalIgnoreCase);
    private readonly ConcurrentDictionary<string, BoardCache> _boardCache = new(StringComparer.OrdinalIgnoreCase);

    public async Task<List<SzBoardEntry>> GetDeparturesForStationAsync(string stationName, CancellationToken ct) {
        if (string.IsNullOrWhiteSpace(stationName)) return [];
        string? key = await ResolveStationKeyAsync(stationName, ct);
        if (string.IsNullOrEmpty(key)) return [];

        if (_boardCache.TryGetValue(key, out var cached) && cached.ExpiresUtc > DateTime.UtcNow) {
            return cached.Entries;
        }

        try {
            HttpClient http = httpFactory.CreateClient("RealtimeFeeds");
            using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            cts.CancelAfter(TimeSpan.FromSeconds(5));
            using HttpRequestMessage req = new(HttpMethod.Get, $"https://provoz.spravazeleznic.cz/tabule/Pages/StationTable.aspx?Key={Uri.EscapeDataString(key)}");
            req.Headers.UserAgent.ParseAdd("Mozilla/5.0 OpenTransit/3.3");
            using HttpResponseMessage resp = await http.SendAsync(req, cts.Token);
            if (!resp.IsSuccessStatusCode) return [];

            string html = await resp.Content.ReadAsStringAsync(cts.Token);
            List<SzBoardEntry> entries = [];
            foreach (Match rm in Regex.Matches(html, @"<tr[^>]*>(.*?)</tr>", RegexOptions.Singleline | RegexOptions.IgnoreCase)) {
                var cellMatches = Regex.Matches(rm.Groups[1].Value, @"<td[^>]*>(.*?)</td>", RegexOptions.Singleline | RegexOptions.IgnoreCase);
                if (cellMatches.Count < 10) continue;

                string Clean(int idx) => WebUtility.HtmlDecode(Regex.Replace(Regex.Replace(cellMatches[idx].Groups[1].Value, @"<[^>]+>", " "), @"\s+", " ")).Trim();
                string depTime = Clean(0);
                if (!Regex.IsMatch(depTime, @"^\d{1,2}:\d{2}$")) continue;

                string delayTxt = Clean(1);
                string trainName = Clean(3);
                string line = Clean(4);
                string dest = Clean(6);
                string platform = Clean(9);
                Match dm = Regex.Match(trainName, @"\b(\d{2,5})\b");
                string digits = dm.Success ? dm.Groups[1].Value : "";

                entries.Add(new SzBoardEntry(depTime, delayTxt, trainName, digits, line, dest, platform));
            }

            _boardCache[key] = new BoardCache(entries, DateTime.UtcNow.AddSeconds(45));
            return entries;
        } catch {
            return [];
        }
    }

    public async Task<string?> LookupLivePlatformAsync(string stationName, string? trainShortName, string? routeShortName, CancellationToken ct) {
        var entries = await GetDeparturesForStationAsync(stationName, ct);
        if (entries.Count == 0) return null;

        Match m1 = Regex.Match($"{trainShortName} {routeShortName}", @"\b(\d{2,5})\b");
        string digits = m1.Success ? m1.Groups[1].Value : "";
        if (string.IsNullOrEmpty(digits)) return null;

        var hit = entries.FirstOrDefault(e => e.TrainDigits == digits && !string.IsNullOrWhiteSpace(e.PlatformTrack));
        return hit?.PlatformTrack;
    }

    private async Task<string?> ResolveStationKeyAsync(string rawName, CancellationToken ct) {
        string norm = NormalizeStation(rawName);
        if (norm.Length < 2) return null;
        string letter = norm.StartsWith("ch") ? "CH" : char.ToUpperInvariant(norm[0]).ToString();

        if (!_letterIndex.TryGetValue(letter, out var map)) {
            map = await FetchLetterIndexAsync(letter, ct);
            if (map.Count > 0) _letterIndex[letter] = map;
        }
        if (map is null || map.Count == 0) return null;

        if (map.TryGetValue(norm, out string? k)) return k;
        // Expand common CZ abbreviations ("hl.n." -> "hlavni nadrazi", "n." -> "nad")
        string expanded = norm
            .Replace(" hl n", " hlavni nadrazi")
            .Replace(" nadr", " nadrazi")
            .Replace(" n ", " nad ");
        if (map.TryGetValue(expanded, out string? k2)) return k2;

        // Prefix match
        foreach (var kv in map) {
            if (kv.Key.StartsWith(expanded, StringComparison.Ordinal) || expanded.StartsWith(kv.Key, StringComparison.Ordinal)) {
                return kv.Value;
            }
        }
        return null;
    }

    private async Task<Dictionary<string, string>> FetchLetterIndexAsync(string letter, CancellationToken ct) {
        var map = new Dictionary<string, string>(StringComparer.Ordinal);
        try {
            HttpClient http = httpFactory.CreateClient("RealtimeFeeds");
            using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            cts.CancelAfter(TimeSpan.FromSeconds(5));
            using HttpRequestMessage req = new(HttpMethod.Get, $"https://provoz.spravazeleznic.cz/tabule/Pages/StationList.aspx?Key={Uri.EscapeDataString(letter)}");
            req.Headers.UserAgent.ParseAdd("Mozilla/5.0 OpenTransit/3.3");
            using HttpResponseMessage resp = await http.SendAsync(req, cts.Token);
            if (!resp.IsSuccessStatusCode) return map;

            string html = await resp.Content.ReadAsStringAsync(cts.Token);
            foreach (Match m in Regex.Matches(html, @"StationTable\.aspx\?Key=([0-9A-Za-z]+)[^>]*>([^<]+)", RegexOptions.IgnoreCase)) {
                string key = m.Groups[1].Value.Trim();
                string name = WebUtility.HtmlDecode(m.Groups[2].Value).Trim();
                string norm = NormalizeStation(name);
                if (norm.Length >= 2) map.TryAdd(norm, key);
            }
        } catch { /* non-fatal */ }
        return map;
    }

    private static string NormalizeStation(string raw) {
        string s = raw.Trim().ToLowerInvariant().Normalize(NormalizationForm.FormD);
        StringBuilder sb = new(s.Length);
        foreach (char c in s) {
            if (CharUnicodeInfo.GetUnicodeCategory(c) == UnicodeCategory.NonSpacingMark) continue;
            sb.Append(char.IsLetterOrDigit(c) ? c : ' ');
        }
        return Regex.Replace(sb.ToString(), @"\s+", " ").Trim();
    }
}

