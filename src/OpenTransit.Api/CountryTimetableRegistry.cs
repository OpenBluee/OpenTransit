using OpenTransit.Core;

namespace OpenTransit.Api;

public sealed record CountryDataset(
    string               Code,
    string               Name,
    bool                 IsBeta,
    string               TimetablePath,
    TimetableContext     Context,
    ConnectionScanRouter Router,
    StopSearchIndex      StopIndex,
    Dictionary<(uint TripId, uint StopId), byte> StopFlags
);

public sealed class CountryTimetableRegistry {
    private readonly Dictionary<string, CountryDataset> _datasets = new(StringComparer.OrdinalIgnoreCase);
    private readonly List<CountryDataset> _ordered = [];

    public CountryDataset Default { get; }
    public IReadOnlyList<CountryDataset> All => _ordered;

    public CountryTimetableRegistry(string czTimetablePath) {
        CountryDataset cz = Load("cz", "Česko", isBeta: false, czTimetablePath);
        _datasets["cz"] = cz;
        _ordered.Add(cz);
        Default = cz;

        string dir = Path.GetDirectoryName(czTimetablePath) ?? "cache";
        string nlPath = Environment.GetEnvironmentVariable("OPENTRANSIT_NL_TIMETABLE_PATH")
                        ?? Path.Combine(dir, "timetable_nl.bin");
        if (File.Exists(nlPath) && File.Exists(Path.ChangeExtension(nlPath, ".meta.bin"))) {
            try {
                CountryDataset nl = Load("nl", "Nizozemsko", isBeta: true, nlPath);
                _datasets["nl"] = nl;
                _ordered.Add(nl);
                Console.WriteLine($"[Countries] Loaded NL timetable: {nl.Context.Header.StopCount:N0} stops, {nl.Context.Header.ConnectionCount:N0} connections");
            } catch (Exception ex) {
                Console.WriteLine($"[Countries] Failed to load NL timetable at '{nlPath}': {ex.Message}");
            }
        } else {
            Console.WriteLine($"[Countries] NL timetable not found at '{nlPath}' — running without NL");
        }

        string chPath = Environment.GetEnvironmentVariable("OPENTRANSIT_CH_TIMETABLE_PATH")
                        ?? Path.Combine(dir, "timetable_ch.bin");
        if (File.Exists(chPath) && File.Exists(Path.ChangeExtension(chPath, ".meta.bin"))) {
            try {
                CountryDataset ch = Load("ch", "Švýcarsko", isBeta: true, chPath);
                _datasets["ch"] = ch;
                _ordered.Add(ch);
                Console.WriteLine($"[Countries] Loaded CH timetable: {ch.Context.Header.StopCount:N0} stops, {ch.Context.Header.ConnectionCount:N0} connections");
            } catch (Exception ex) {
                Console.WriteLine($"[Countries] Failed to load CH timetable at '{chPath}': {ex.Message}");
            }
        } else {
            Console.WriteLine($"[Countries] CH timetable not found at '{chPath}' — running without CH");
        }
    }

    private static CountryDataset Load(string code, string name, bool isBeta, string path) {
        TimetableContext ctx = TimetableContext.Load(path);
        ConnectionScanRouter router = new(ctx);
        StopSearchIndex stopIndex = new(ctx);
        Dictionary<(uint TripId, uint StopId), byte> stopFlags = LoadStopFlags(path);
        return new CountryDataset(code, name, isBeta, path, ctx, router, stopIndex, stopFlags);
    }

    private static Dictionary<(uint TripId, uint StopId), byte> LoadStopFlags(string timetablePath) {
        string dir = Path.GetDirectoryName(timetablePath) ?? "cache";
        string flagsPath = Path.Combine(dir, Path.GetFileNameWithoutExtension(timetablePath) + ".stopflags.bin");
        Dictionary<(uint TripId, uint StopId), byte> dict = new();
        if (!File.Exists(flagsPath)) return dict;
        try {
            using FileStream fs = File.OpenRead(flagsPath);
            using BufferedStream bs = new(fs, 65536);
            using BinaryReader br = new(bs);
            int count = br.ReadInt32();
            dict.EnsureCapacity(count);
            for (int i = 0; i < count; i++) {
                uint tid = br.ReadUInt32();
                uint sid = br.ReadUInt32();
                byte fl  = br.ReadByte();
                dict[(tid, sid)] = fl;
            }
            Console.WriteLine($"[Countries] Loaded {count:N0} per-stop flags from {flagsPath}");
        } catch (Exception ex) {
            Console.WriteLine($"[Countries] Failed to load stop flags from '{flagsPath}': {ex.Message}");
        }
        return dict;
    }

    public CountryDataset Get(string? country) {
        if (!string.IsNullOrWhiteSpace(country) && _datasets.TryGetValue(country.Trim(), out CountryDataset? ds)) {
            return ds;
        }
        return Default;
    }

    public bool TryGet(string? country, out CountryDataset dataset) {
        if (!string.IsNullOrWhiteSpace(country) && _datasets.TryGetValue(country.Trim(), out CountryDataset? ds)) {
            dataset = ds;
            return true;
        }
        dataset = Default;
        return false;
    }
}

