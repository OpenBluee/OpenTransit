using System.Collections.Concurrent;

namespace OpenTransit.Api;

public sealed record DisruptionInfo(
    string  Id,
    string  Title,
    string  Description,
    string  Severity, // "warning" | "severe"
    string  Source,
    string? Url
);

/// <summary>
/// Polls official PID GTFS-RT alerts feed in the background and matches active
/// service disruptions to routes/lines and stops.
/// </summary>
public sealed class DisruptionService : BackgroundService {
    const string PidAlertsUrl = "https://api.golemio.cz/v2/vehiclepositions/gtfsrt/alerts.pb";

    readonly HttpClient _http;
    readonly ILogger<DisruptionService> _logger;

    volatile List<RtAlert> _activeAlerts = [ ];
    readonly ConcurrentDictionary<string, List<DisruptionInfo>> _byLine = new(StringComparer.OrdinalIgnoreCase);

    public int ActiveCount => _activeAlerts.Count;
    public DateTime? LastPollUtc { get; private set; }

    public DisruptionService(ILogger<DisruptionService> logger) {
        _logger = logger;
        _http = new HttpClient { Timeout = TimeSpan.FromSeconds(15) };
        _http.DefaultRequestHeaders.UserAgent.ParseAdd("OpenTransit/1.12 (+https://opentransit.tadeasnosek.cz)");
    }

    protected override async Task ExecuteAsync(CancellationToken stoppingToken) {
        while (!stoppingToken.IsCancellationRequested) {
            try {
                await PollOnceAsync(stoppingToken);
            } catch (Exception ex) when (ex is not OperationCanceledException) {
                _logger.LogDebug(ex, "Disruption poll failed");
            }
            try {
                await Task.Delay(TimeSpan.FromSeconds(90), stoppingToken);
            } catch (OperationCanceledException) {
                break;
            }
        }
    }

    async Task PollOnceAsync(CancellationToken ct) {
        byte[] bytes = await _http.GetByteArrayAsync(PidAlertsUrl, ct);
        List<RtAlert> parsed = GtfsRtReader.ParseAlerts(bytes);
        long nowUnix = DateTimeOffset.UtcNow.ToUnixTimeSeconds();

        List<RtAlert> active = [ ];
        Dictionary<string, List<DisruptionInfo>> byLine = new(StringComparer.OrdinalIgnoreCase);

        foreach (RtAlert a in parsed) {
            if (a.ActiveEnd is long end && end > 0 && end < nowUnix) continue;
            if (a.ActiveStart is long start && start > nowUnix + 86400) continue; // ignore far-future planned items
            active.Add(a);

            string severity = a.Effect is 1 or 2 or 3 or 4 ? "severe" : "warning";
            DisruptionInfo info = new(
                a.Id,
                string.IsNullOrWhiteSpace(a.Header) ? "Mimořádnost v provozu" : a.Header,
                a.Description,
                severity,
                "PID",
                a.Url
            );

            foreach (string rawRoute in a.RouteIds) {
                string norm = NormalizeRouteKey(rawRoute);
                if (string.IsNullOrEmpty(norm)) continue;
                if (!byLine.TryGetValue(norm, out List<DisruptionInfo>? list)) {
                    list = [ ];
                    byLine[norm] = list;
                }
                if (!list.Any(x => x.Id == info.Id)) list.Add(info);
            }
        }

        _activeAlerts = active;
        _byLine.Clear();
        foreach ((string k, List<DisruptionInfo> v) in byLine) _byLine[k] = v;
        LastPollUtc = DateTime.UtcNow;
    }

    public List<DisruptionInfo> GetForTrip(string? routeShortName, string? shortName, string? agencyName) {
        if (_byLine.IsEmpty) return [ ];
        List<DisruptionInfo> res = [ ];
        HashSet<string> seen = new();

        void TryKey(string? raw) {
            string key = NormalizeRouteKey(raw);
            if (string.IsNullOrEmpty(key)) return;
            if (_byLine.TryGetValue(key, out List<DisruptionInfo>? list)) {
                foreach (DisruptionInfo d in list) {
                    if (seen.Add(d.Id)) res.Add(d);
                }
            }
        }

        TryKey(routeShortName);
        if (!string.Equals(shortName, routeShortName, StringComparison.OrdinalIgnoreCase)) {
            TryKey(shortName);
        }
        return res;
    }

    public List<object> GetAllActive() => _activeAlerts.Select(a => (object)new {
        id = a.Id,
        title = a.Header,
        description = a.Description,
        routes = a.RouteIds.Select(NormalizeRouteKey).Distinct().ToList(),
        url = a.Url,
        source = "PID"
    }).ToList();

    static string NormalizeRouteKey(string? raw) {
        if (string.IsNullOrWhiteSpace(raw)) return "";
        string s = raw.Trim();
        // PID GTFS-RT route_ids look like "L429", "L991" (Metro A=L991, B=L992, C=L993), "L22", "S9"
        if (s.Equals("L991", StringComparison.OrdinalIgnoreCase)) return "A";
        if (s.Equals("L992", StringComparison.OrdinalIgnoreCase)) return "B";
        if (s.Equals("L993", StringComparison.OrdinalIgnoreCase)) return "C";
        if (s.Length >= 2 && (s[0] == 'L' || s[0] == 'l') && char.IsDigit(s[1])) {
            return s[1..];
        }
        return s;
    }
}

