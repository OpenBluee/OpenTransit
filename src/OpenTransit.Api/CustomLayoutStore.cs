using System.Text.Json;
using System.Text.Json.Serialization;
using OpenTransit.Core;

namespace OpenTransit.Api;

public sealed record CustomLayoutCell(
    int     X,
    int     Y,
    string  Type,       // "seat" | "fold_seat" | "priority_seat" | "driver" | "wc" | "bike" | "wheelchair" | "stroller" | "table" | "luggage" | "wall" | "stairs" | "bistro"
    int     Rotation,   // 0 (up/forward), 90 (right), 180 (down), 270 (left)
    string? Label = null,
    string? Zone  = null,
    int     Deck  = 0   // 0 = lower/single deck, 1 = upper deck
);

public sealed record CustomLayoutDoor(
    string Side,        // "left" | "right"
    int    Row,         // starting row index (0..rows-1)
    int    Span = 1     // 1 = single door, 2+ = double/wide door
);

public sealed record CustomVehicleLayout(
    string                  Id,
    string                  Name,
    string                  Country,
    int                     Cols,
    int                     Rows,
    List<CustomLayoutCell>  Cells,
    string                  ScopeMode,            // "trip_only" | "same_time_daily" | "selected_trips" | "whole_line"
    long?                   SourceTripId,
    string?                 RouteShortName,
    string?                 Headsign,
    string?                 DepartureTime,        // "HH:mm"
    List<long>?             TargetTripIds,
    List<string>?           TargetDepartureTimes, // optional "HH:mm" list
    DateTime                UpdatedAtUtc,
    List<CustomLayoutDoor>? Doors  = null,        // edge-mounted doors on outer hull walls
    List<int>?              Joints = null,        // row indices AFTER which an articulated gangway bellows splits sections
    int                     Decks  = 1            // 1 = single deck, 2 = double-decker
);

/// <summary>
/// Thread-safe JSON-backed store for user-authored custom vehicle layouts (e.g. buses).
/// Persisted under cache/custom_layouts.json so layouts survive API restarts.
/// </summary>
public sealed class CustomLayoutStore {
    readonly string _filePath;
    readonly object _lock = new();
    readonly JsonSerializerOptions _jsonOpts = new() {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
        WriteIndented = true,
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull
    };

    List<CustomVehicleLayout> _layouts = [ ];

    public CustomLayoutStore(string cacheDir) {
        Directory.CreateDirectory(cacheDir);
        _filePath = Path.Combine(cacheDir, "custom_layouts.json");
        Load();
    }

    void Load() {
        lock (_lock) {
            if (!File.Exists(_filePath)) {
                _layouts = [ ];
                return;
            }
            try {
                string raw = File.ReadAllText(_filePath);
                _layouts = JsonSerializer.Deserialize<List<CustomVehicleLayout>>(raw, _jsonOpts) ?? [ ];
            } catch {
                _layouts = [ ];
            }
        }
    }

    void SaveLocked() {
        string tmp = _filePath + ".tmp";
        File.WriteAllText(tmp, JsonSerializer.Serialize(_layouts, _jsonOpts));
        File.Move(tmp, _filePath, overwrite: true);
    }

    public List<CustomVehicleLayout> GetAll() {
        lock (_lock) {
            return _layouts.OrderByDescending(l => l.UpdatedAtUtc).ToList();
        }
    }

    public CustomVehicleLayout Upsert(CustomVehicleLayout layout) {
        lock (_lock) {
            string id = string.IsNullOrWhiteSpace(layout.Id)
                ? Guid.NewGuid().ToString("N")[..12]
                : layout.Id.Trim();
            CustomVehicleLayout clean = layout with {
                Id = id,
                Country = string.IsNullOrWhiteSpace(layout.Country) ? "cz" : layout.Country.Trim().ToLowerInvariant(),
                Cols = Math.Clamp(layout.Cols, 3, 12),
                Rows = Math.Clamp(layout.Rows, 4, 30),
                Decks = Math.Clamp(layout.Decks <= 0 ? 1 : layout.Decks, 1, 2),
                UpdatedAtUtc = DateTime.UtcNow
            };
            int idx = _layouts.FindIndex(l => string.Equals(l.Id, id, StringComparison.OrdinalIgnoreCase));
            if (idx >= 0) _layouts[idx] = clean;
            else _layouts.Add(clean);
            SaveLocked();
            return clean;
        }
    }

    public bool Delete(string id) {
        lock (_lock) {
            int removed = _layouts.RemoveAll(l => string.Equals(l.Id, id, StringComparison.OrdinalIgnoreCase));
            if (removed > 0) SaveLocked();
            return removed > 0;
        }
    }

    /// <summary>
    /// Finds the highest-priority saved custom layout matching a given trip.
    /// Priority: 1) exact tripId (trip_only / selected_trips), 2) same_time_daily (route + departure HH:mm), 3) whole_line.
    /// </summary>
    public CustomVehicleLayout? FindForTrip(string country, long tripId, TripMetadata trip, string? firstDepartureTime) {
        string c = string.IsNullOrWhiteSpace(country) ? "cz" : country.Trim().ToLowerInvariant();
        string line = (trip.RouteShortName ?? "").Trim();
        string dep = (firstDepartureTime ?? "").Trim();

        lock (_lock) {
            var candidates = _layouts.Where(l => string.Equals(l.Country, c, StringComparison.OrdinalIgnoreCase)).ToList();
            if (candidates.Count == 0) return null;

            // 1. Exact tripId match (trip_only or selected_trips)
            var exact = candidates
                .Where(l =>
                    (l.ScopeMode == "trip_only" && l.SourceTripId == tripId) ||
                    (l.ScopeMode == "selected_trips" && ((l.TargetTripIds != null && l.TargetTripIds.Contains(tripId)) || l.SourceTripId == tripId)))
                .OrderByDescending(l => l.UpdatedAtUtc)
                .FirstOrDefault();
            if (exact is not null) return exact;

            // 2. Same departure time daily on the same line (or selected departure times)
            if (!string.IsNullOrEmpty(line) && !string.IsNullOrEmpty(dep)) {
                var daily = candidates
                    .Where(l =>
                        string.Equals(l.RouteShortName, line, StringComparison.OrdinalIgnoreCase) &&
                        ((l.ScopeMode == "same_time_daily" && string.Equals(l.DepartureTime, dep, StringComparison.OrdinalIgnoreCase)) ||
                         (l.ScopeMode == "selected_trips" && l.TargetDepartureTimes != null && l.TargetDepartureTimes.Contains(dep))))
                    .OrderByDescending(l => l.UpdatedAtUtc)
                    .FirstOrDefault();
                if (daily is not null) return daily;
            }

            // 3. Whole line match
            if (!string.IsNullOrEmpty(line)) {
                var byLine = candidates
                    .Where(l =>
                        l.ScopeMode == "whole_line" &&
                        string.Equals(l.RouteShortName, line, StringComparison.OrdinalIgnoreCase))
                    .OrderByDescending(l => l.UpdatedAtUtc)
                    .FirstOrDefault();
                if (byLine is not null) return byLine;
            }

            return null;
        }
    }
}

