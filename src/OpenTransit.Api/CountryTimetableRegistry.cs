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
        TryLoadOptional("nl", "Nizozemsko", "OPENTRANSIT_NL_TIMETABLE_PATH", "timetable_nl.bin", dir);
        TryLoadOptional("ch", "Švýcarsko",  "OPENTRANSIT_CH_TIMETABLE_PATH", "timetable_ch.bin", dir);
        TryLoadOptional("lu", "Lucembursko","OPENTRANSIT_LU_TIMETABLE_PATH", "timetable_lu.bin", dir);
        TryLoadOptional("dk", "Dánsko",     "OPENTRANSIT_DK_TIMETABLE_PATH", "timetable_dk.bin", dir);
        TryLoadOptional("ee", "Estonsko",   "OPENTRANSIT_EE_TIMETABLE_PATH", "timetable_ee.bin", dir);
        TryLoadOptional("ie", "Irsko",      "OPENTRANSIT_IE_TIMETABLE_PATH", "timetable_ie.bin", dir);
    }

    private void TryLoadOptional(string code, string name, string envVar, string fileName, string dir) {
        string path = Environment.GetEnvironmentVariable(envVar) ?? Path.Combine(dir, fileName);
        if (File.Exists(path) && File.Exists(Path.ChangeExtension(path, ".meta.bin"))) {
            try {
                CountryDataset ds = Load(code, name, isBeta: true, path);
                _datasets[code] = ds;
                _ordered.Add(ds);
                Console.WriteLine($"[Countries] Loaded {code.ToUpperInvariant()} timetable: {ds.Context.Header.StopCount:N0} stops, {ds.Context.Header.ConnectionCount:N0} connections");
            } catch (Exception ex) {
                Console.WriteLine($"[Countries] Failed to load {code.ToUpperInvariant()} timetable at '{path}': {ex.Message}");
            }
        } else {
            Console.WriteLine($"[Countries] {code.ToUpperInvariant()} timetable not found at '{path}' — running without {code.ToUpperInvariant()}");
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

