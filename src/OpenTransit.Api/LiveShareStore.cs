using System.Collections.Concurrent;
using System.Text.Json;

namespace OpenTransit.Api;

public sealed record LiveShareRecord(
    string   Code,
    string   Country,
    long     TripId,
    string   Date,
    string   Line,
    string   Headsign,
    string   FromStop,
    string   ToStop,
    string   DepartureTime,
    string   ArrivalTime,
    DateTime CreatedAtUtc,
    DateTime ExpiresAtUtc
);

public sealed class LiveShareStore {
    private readonly string _filePath;
    private readonly ConcurrentDictionary<string, LiveShareRecord> _shares = new(StringComparer.OrdinalIgnoreCase);
    private readonly object _saveLock = new();

    public LiveShareStore(string cacheDir) {
        Directory.CreateDirectory(cacheDir);
        _filePath = Path.Combine(cacheDir, "live_shares.json");
        Load();
    }

    private void Load() {
        try {
            if (!File.Exists(_filePath)) return;
            var list = JsonSerializer.Deserialize<List<LiveShareRecord>>(File.ReadAllText(_filePath));
            if (list is null) return;
            DateTime now = DateTime.UtcNow;
            foreach (var r in list) {
                if (r.ExpiresAtUtc > now) _shares[r.Code] = r;
            }
        } catch { /* non-fatal */ }
    }

    private void Save() {
        lock (_saveLock) {
            try {
                DateTime now = DateTime.UtcNow;
                var active = _shares.Values.Where(v => v.ExpiresAtUtc > now).ToList();
                string tmp = _filePath + ".tmp";
                File.WriteAllText(tmp, JsonSerializer.Serialize(active));
                File.Move(tmp, _filePath, overwrite: true);
            } catch { /* non-fatal */ }
        }
    }

    public LiveShareRecord Create(
        string country,
        long   tripId,
        string date,
        string line,
        string headsign,
        string fromStop,
        string toStop,
        string departureTime,
        string arrivalTime
    ) {
        string code = Guid.NewGuid().ToString("N")[..8];
        DateTime now = DateTime.UtcNow;
        var rec = new LiveShareRecord(
            Code: code,
            Country: string.IsNullOrWhiteSpace(country) ? "cz" : country.ToLowerInvariant(),
            TripId: tripId,
            Date: date,
            Line: line,
            Headsign: headsign,
            FromStop: fromStop,
            ToStop: toStop,
            DepartureTime: departureTime,
            ArrivalTime: arrivalTime,
            CreatedAtUtc: now,
            ExpiresAtUtc: now.AddHours(24)
        );
        _shares[code] = rec;
        Save();
        return rec;
    }

    public LiveShareRecord? Get(string code) {
        if (!_shares.TryGetValue(code, out var rec)) return null;
        if (rec.ExpiresAtUtc < DateTime.UtcNow) {
            _shares.TryRemove(code, out _);
            return null;
        }
        return rec;
    }
}

