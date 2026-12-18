using System.Text.Json;

namespace OpenTransit.Api;

/// <summary>
/// Thread-safe JSON-backed store for shareable multi-leg planned trips (/?trip={id}).
/// Persisted under cache/shared_trips.json so shared links survive API restarts.
/// </summary>
public sealed class PlannedTripStore {
    private readonly string _filePath;
    private readonly object _lock = new();
    private Dictionary<string, JsonElement> _trips = new(StringComparer.OrdinalIgnoreCase);

    public PlannedTripStore(string cacheDir) {
        Directory.CreateDirectory(cacheDir);
        _filePath = Path.Combine(cacheDir, "shared_trips.json");
        Load();
    }

    private void Load() {
        lock (_lock) {
            if (!File.Exists(_filePath)) {
                _trips = new(StringComparer.OrdinalIgnoreCase);
                return;
            }
            try {
                string raw = File.ReadAllText(_filePath);
                var loaded = JsonSerializer.Deserialize<Dictionary<string, JsonElement>>(raw);
                _trips = loaded is not null
                    ? new Dictionary<string, JsonElement>(loaded, StringComparer.OrdinalIgnoreCase)
                    : new(StringComparer.OrdinalIgnoreCase);
            } catch {
                _trips = new(StringComparer.OrdinalIgnoreCase);
            }
        }
    }

    private void SaveLocked() {
        string tmp = _filePath + ".tmp";
        File.WriteAllText(tmp, JsonSerializer.Serialize(_trips));
        File.Move(tmp, _filePath, overwrite: true);
    }

    public string Save(JsonElement payload) {
        lock (_lock) {
            string id = Guid.NewGuid().ToString("N")[..8];
            _trips[id] = payload.Clone();
            // Keep store bounded to 2,000 most recent shared trips
            if (_trips.Count > 2000) {
                string? oldest = _trips.Keys.FirstOrDefault();
                if (oldest is not null) _trips.Remove(oldest);
            }
            SaveLocked();
            return id;
        }
    }

    public JsonElement? Get(string id) {
        if (string.IsNullOrWhiteSpace(id)) return null;
        lock (_lock) {
            return _trips.TryGetValue(id.Trim(), out JsonElement el) ? el : null;
        }
    }
}

