using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace OpenTransit.Api;

public sealed class CommunityToiletRecord {
    public string   Id            { get; set; } = "";
    public string   Name          { get; set; } = "Veřejné WC";
    public double   Lat           { get; set; }
    public double   Lon           { get; set; }
    public string?  Fee           { get; set; } // "free", "paid", null
    public string?  Charge        { get; set; }
    public string?  Wheelchair    { get; set; } // "yes", "limited", "no", null
    public string?  OpeningHours  { get; set; }
    public bool     ChangingTable { get; set; }
    public string?  Note          { get; set; }
    public DateTime CreatedAtUtc  { get; set; } = DateTime.UtcNow;
    public HashSet<string> ConfirmClients { get; set; } = new(StringComparer.Ordinal);
    public HashSet<string> GoneClients    { get; set; } = new(StringComparer.Ordinal);
}

public sealed class CommunityToiletStore {
    private readonly string _filePath;
    private readonly object _lock = new();
    private readonly List<CommunityToiletRecord> _items = [];

    private static readonly JsonSerializerOptions JsonOpts = new() { WriteIndented = true };

    public CommunityToiletStore(string cacheDir) {
        Directory.CreateDirectory(cacheDir);
        _filePath = Path.Combine(cacheDir, "community_toilets.json");
        Load();
    }

    private static string HashClientId(string clientId) {
        if (string.IsNullOrWhiteSpace(clientId)) return "h:anon";
        string trimmed = clientId.Trim();
        if (trimmed.StartsWith("h:", StringComparison.Ordinal) && trimmed.Length == 26) return trimmed;
        byte[] hash = SHA256.HashData(Encoding.UTF8.GetBytes("ot-wc-v1:" + trimmed));
        return "h:" + Convert.ToHexString(hash, 0, 12).ToLowerInvariant();
    }

    private void Load() {
        try {
            if (!File.Exists(_filePath)) return;
            string json = File.ReadAllText(_filePath);
            var loaded = JsonSerializer.Deserialize<List<CommunityToiletRecord>>(json);
            if (loaded is not null) {
                bool migrated = false;
                foreach (var r in loaded) {
                    if (r.ConfirmClients.Any(c => !c.StartsWith("h:", StringComparison.Ordinal))) {
                        r.ConfirmClients = r.ConfirmClients.Select(HashClientId).ToHashSet(StringComparer.Ordinal);
                        migrated = true;
                    }
                    if (r.GoneClients.Any(c => !c.StartsWith("h:", StringComparison.Ordinal))) {
                        r.GoneClients = r.GoneClients.Select(HashClientId).ToHashSet(StringComparer.Ordinal);
                        migrated = true;
                    }
                }
                _items.AddRange(loaded);
                if (migrated) SaveUnsafe();
            }
        } catch { /* ignore corrupted file */ }
    }

    private void SaveUnsafe() {
        try {
            string tmp = _filePath + ".tmp";
            File.WriteAllText(tmp, JsonSerializer.Serialize(_items, JsonOpts));
            File.Move(tmp, _filePath, overwrite: true);
        } catch { /* non-fatal */ }
    }

    public List<PublicToiletItem> GetNearby(double lat, double lon, int radiusMeters) {
        lock (_lock) {
            List<PublicToiletItem> result = [];
            foreach (var r in _items) {
                // Auto-hide if >= 3 users marked it gone and more gone votes than confirms
                if (r.GoneClients.Count >= 3 && r.GoneClients.Count > r.ConfirmClients.Count) continue;
                double d = SharedMobilityService.FastMeters(lat, lon, r.Lat, r.Lon);
                if (d > radiusMeters) continue;
                result.Add(new PublicToiletItem(
                    Id: Math.Abs((long)r.Id.GetHashCode()) + 900_000_000_000L,
                    Name: r.Name,
                    Lat: r.Lat,
                    Lon: r.Lon,
                    DistanceMeters: (int)Math.Round(d),
                    Fee: r.Fee,
                    Charge: r.Charge,
                    Wheelchair: r.Wheelchair,
                    OpeningHours: r.OpeningHours,
                    ChangingTable: r.ChangingTable,
                    Operator: r.Note,
                    Source: "community",
                    CommunityId: r.Id,
                    Confirms: Math.Max(1, r.ConfirmClients.Count),
                    GoneVotes: r.GoneClients.Count
                ));
            }
            return result;
        }
    }

    public PublicToiletItem Add(
        string  name,
        double  lat,
        double  lon,
        string? fee,
        string? charge,
        string? wheelchair,
        string? openingHours,
        bool    changingTable,
        string? note,
        string  clientId
    ) {
        string cleanName = string.IsNullOrWhiteSpace(name) ? "Veřejné WC" : name.Trim();
        if (cleanName.Length > 80) cleanName = cleanName[..80];
        string? cleanCharge = string.IsNullOrWhiteSpace(charge) ? null : charge.Trim();
        string? cleanHours = string.IsNullOrWhiteSpace(openingHours) ? null : openingHours.Trim();
        string? cleanNote = string.IsNullOrWhiteSpace(note) ? null : note.Trim();
        string? cleanFee = fee is "free" or "paid" ? fee : null;
        string? cleanWc = wheelchair is "yes" or "limited" or "no" ? wheelchair : null;

        string hashedClient = HashClientId(clientId);
        lock (_lock) {
            // Merge if an active community WC already exists within 25m
            var existing = _items.FirstOrDefault(r =>
                !(r.GoneClients.Count >= 3 && r.GoneClients.Count > r.ConfirmClients.Count) &&
                SharedMobilityService.FastMeters(lat, lon, r.Lat, r.Lon) < 25.0);

            if (existing is not null) {
                existing.ConfirmClients.Add(hashedClient);
                if (!string.IsNullOrWhiteSpace(cleanName) && existing.Name == "Veřejné WC") existing.Name = cleanName;
                if (cleanFee is not null) existing.Fee = cleanFee;
                if (cleanCharge is not null) existing.Charge = cleanCharge;
                if (cleanWc is not null) existing.Wheelchair = cleanWc;
                if (cleanHours is not null) existing.OpeningHours = cleanHours;
                if (changingTable) existing.ChangingTable = true;
                if (cleanNote is not null) existing.Note = cleanNote;
                SaveUnsafe();
                return ToItem(existing, 0);
            }

            var rec = new CommunityToiletRecord {
                Id = Guid.NewGuid().ToString("N")[..12],
                Name = cleanName,
                Lat = Math.Round(lat, 6),
                Lon = Math.Round(lon, 6),
                Fee = cleanFee,
                Charge = cleanCharge,
                Wheelchair = cleanWc,
                OpeningHours = cleanHours,
                ChangingTable = changingTable,
                Note = cleanNote,
                CreatedAtUtc = DateTime.UtcNow
            };
            rec.ConfirmClients.Add(hashedClient);
            _items.Add(rec);
            SaveUnsafe();
            return ToItem(rec, 0);
        }
    }

    public (PublicToiletItem? Item, bool Hidden) Vote(string id, string action, string clientId) {
        string hashedClient = HashClientId(clientId);
        lock (_lock) {
            var rec = _items.FirstOrDefault(r => r.Id.Equals(id, StringComparison.OrdinalIgnoreCase));
            if (rec is null) return (null, false);

            if (string.Equals(action, "gone", StringComparison.OrdinalIgnoreCase)) {
                rec.ConfirmClients.Remove(hashedClient);
                rec.GoneClients.Add(hashedClient);
            } else {
                rec.GoneClients.Remove(hashedClient);
                rec.ConfirmClients.Add(hashedClient);
            }
            SaveUnsafe();
            bool hidden = rec.GoneClients.Count >= 3 && rec.GoneClients.Count > rec.ConfirmClients.Count;
            return (hidden ? null : ToItem(rec, 0), hidden);
        }
    }

    public List<object> GetAllForAdmin() {
        lock (_lock) {
            return _items
                .OrderByDescending(r => r.CreatedAtUtc)
                .Select(r => (object)new {
                    id = r.Id,
                    name = r.Name,
                    lat = r.Lat,
                    lon = r.Lon,
                    fee = r.Fee,
                    charge = r.Charge,
                    wheelchair = r.Wheelchair,
                    openingHours = r.OpeningHours,
                    changingTable = r.ChangingTable,
                    note = r.Note,
                    createdAtUtc = r.CreatedAtUtc,
                    confirms = r.ConfirmClients.Count,
                    goneVotes = r.GoneClients.Count
                })
                .ToList();
        }
    }

    public int Count {
        get { lock (_lock) { return _items.Count; } }
    }

    public bool UpdateAdmin(string id, string? name, string? fee, string? charge, string? wheelchair, string? openingHours, bool? changingTable, string? note) {
        lock (_lock) {
            var rec = _items.FirstOrDefault(r => r.Id.Equals(id, StringComparison.OrdinalIgnoreCase));
            if (rec is null) return false;
            if (!string.IsNullOrWhiteSpace(name)) rec.Name = name.Trim().Length > 80 ? name.Trim()[..80] : name.Trim();
            if (fee is "free" or "paid" or "") rec.Fee = string.IsNullOrEmpty(fee) ? null : fee;
            if (charge is not null) rec.Charge = string.IsNullOrWhiteSpace(charge) ? null : charge.Trim();
            if (wheelchair is "yes" or "limited" or "no" or "") rec.Wheelchair = string.IsNullOrEmpty(wheelchair) ? null : wheelchair;
            if (openingHours is not null) rec.OpeningHours = string.IsNullOrWhiteSpace(openingHours) ? null : openingHours.Trim();
            if (changingTable.HasValue) rec.ChangingTable = changingTable.Value;
            if (note is not null) rec.Note = string.IsNullOrWhiteSpace(note) ? null : note.Trim();
            SaveUnsafe();
            return true;
        }
    }

    public bool DeleteAdmin(string id) {
        lock (_lock) {
            int removed = _items.RemoveAll(r => r.Id.Equals(id, StringComparison.OrdinalIgnoreCase));
            if (removed > 0) SaveUnsafe();
            return removed > 0;
        }
    }

    private static PublicToiletItem ToItem(CommunityToiletRecord r, int dist) => new(
        Id: Math.Abs((long)r.Id.GetHashCode()) + 900_000_000_000L,
        Name: r.Name,
        Lat: r.Lat,
        Lon: r.Lon,
        DistanceMeters: dist,
        Fee: r.Fee,
        Charge: r.Charge,
        Wheelchair: r.Wheelchair,
        OpeningHours: r.OpeningHours,
        ChangingTable: r.ChangingTable,
        Operator: r.Note,
        Source: "community",
        CommunityId: r.Id,
        Confirms: Math.Max(1, r.ConfirmClients.Count),
        GoneVotes: r.GoneClients.Count
    );
}

