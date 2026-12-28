using System.Diagnostics;
using System.Globalization;
using System.IO.Compression;
using CsvHelper.Configuration;
using OpenTransit.Compiler.Models;
using OpenTransit.Compiler.Parsers;
using OpenTransit.Compiler.Services;
using OpenTransit.Core;

string country = "cz";
for (int i = 0; i < args.Length; i++) {
    if ((args[i] == "--country" || args[i] == "-c") && i + 1 < args.Length) {
        country = args[i + 1].Trim().ToLowerInvariant();
    }
}

const string CacheDir = "cache";
string feedUrl;
string zipFileName;
string outputPath;
string verifyFromQuery;
string verifyToQuery;

if (country == "nl") {
    feedUrl         = "https://gtfs.ovapi.nl/nl/gtfs-nl.zip";
    zipFileName     = "ovapi-nl-gtfs.zip";
    outputPath      = $"{CacheDir}/timetable_nl.bin";
    verifyFromQuery = "Amsterdam Centraal";
    verifyToQuery   = "Rotterdam Centraal";
} else if (country == "ch") {
    feedUrl         = "https://data.opentransportdata.swiss/en/dataset/timetable-2027-gtfs2020/permalink";
    zipFileName     = "opentransportdata-ch-gtfs.zip";
    outputPath      = $"{CacheDir}/timetable_ch.bin";
    verifyFromQuery = "Zürich HB";
    verifyToQuery   = "Bern";
} else if (country == "lu") {
    feedUrl         = "https://data.public.lu/fr/datasets/r/5bbe453f-c111-48e4-8a8a-93d321e450f9";
    zipFileName     = "mobiliteit-lu-gtfs.zip";
    outputPath      = $"{CacheDir}/timetable_lu.bin";
    verifyFromQuery = "Luxembourg, Gare Centrale";
    verifyToQuery   = "Esch-sur-Alzette";
} else if (country == "dk") {
    feedUrl         = "https://www.rejseplanen.info/labs/GTFS.zip";
    zipFileName     = "rejseplanen-dk-gtfs.zip";
    outputPath      = $"{CacheDir}/timetable_dk.bin";
    verifyFromQuery = "København H";
    verifyToQuery   = "Aarhus H";
} else if (country == "ee") {
    feedUrl         = "https://eu-gtfs.remix.com/estonia_unified_gtfs.zip";
    zipFileName     = "peatus-ee-gtfs.zip";
    outputPath      = $"{CacheDir}/timetable_ee.bin";
    verifyFromQuery = "Balti jaam";
    verifyToQuery   = "Tartu";
} else if (country == "ie") {
    feedUrl         = "https://www.transportforireland.ie/transitData/Data/GTFS_All.zip";
    zipFileName     = "tfi-ie-gtfs.zip";
    outputPath      = $"{CacheDir}/timetable_ie.bin";
    verifyFromQuery = "Heuston";
    verifyToQuery   = "Cork";
} else if (country == "sk") {
    feedUrl         = "https://github.gtfs.sk/modified-zsr-feed/gtfs.zip";
    zipFileName     = "zsr-modified-sk-gtfs.zip";
    outputPath      = $"{CacheDir}/timetable_sk.bin";
    verifyFromQuery = "Bratislava hl.st.";
    verifyToQuery   = "Košice";
} else {
    feedUrl         = "https://www.spojenka.cz/jrdata/jizdnirady-gtfs.zip";
    zipFileName     = "spojenka-gtfs.zip";
    outputPath      = $"{CacheDir}/timetable.bin";
    verifyFromQuery = "Praha hl";
    verifyToQuery   = "Pardubice hl";
}

Console.WriteLine($"=== OpenTransit Compiler [{country.ToUpperInvariant()}] -> {outputPath} ===");

CsvConfiguration csvConfig = new(CultureInfo.InvariantCulture) {
    HasHeaderRecord   = true,
    MissingFieldFound = null,
    HeaderValidated   = null
};

TimeZoneInfo tz = TimeZoneInfo.TryFindSystemTimeZoneById("Europe/Prague", out TimeZoneInfo? prague)
    ? prague
    : (TimeZoneInfo.TryFindSystemTimeZoneById("Central Europe Standard Time", out TimeZoneInfo? cest) ? cest : TimeZoneInfo.Local);
DateTime baseDate = TimeZoneInfo.ConvertTimeFromUtc(DateTime.UtcNow, tz).Date;

using ZipArchive archive = await GtfsFeedDownloader.EnsureFeedDownloadedAsync(feedUrl, CacheDir, zipFileName);

var (stops, stopMetadata, stopIdMap, childToParentMap) = StopParser.Parse(archive, csvConfig);
Dictionary<string, ulong> serviceMasks = CalendarParser.Parse(archive, baseDate, csvConfig);

var (tripIdMap, tripServiceMasks, tripMetadata) = TripParser.Parse(archive, serviceMasks, csvConfig);

Dictionary<(uint TripId, uint StopId), byte> stopFlags = new();
List<Connection> connections = ConnectionParser.Parse(archive, stopIdMap, tripIdMap, csvConfig, tripMetadata, stopFlags);

if (country == "cz") {
    await SupplementaryGtfsMerger.MergeMhdTrutnovAsync(
        CacheDir, baseDate, csvConfig,
        stops, stopMetadata, stopIdMap, childToParentMap,
        tripIdMap, tripServiceMasks, tripMetadata, connections);
}

if (country == "sk") {
    (string Url, string ZipName, string Prefix, string Label)[] skFeeds = [
        ("https://www.arcgis.com/sharing/rest/content/items/aba12fd2cbac4843bc7406151bc66106/data", "dpb-bratislava-gtfs.zip", "dpb:", "DPB Bratislava"),
        ("https://transiq.xhyrom.dev/gtfs/sk/ids-bk_regional.zip",           "idsbk-regional-gtfs.zip",    "idsbk:",   "IDS BK Regional"),
        // IDS Východ (Košický & Prešovský kraj) + MHD Prešov
        ("https://transiq.xhyrom.dev/gtfs/sk/eurobus-as.zip",                "sk-eurobus-gtfs.zip",        "eurobus:", "eurobus (IDS Východ)"),
        ("https://transiq.xhyrom.dev/gtfs/sk/sad-presov-sk.zip",             "sk-sad-presov-gtfs.zip",     "sadpo:",   "SAD Prešov (IDS Východ)"),
        ("https://transiq.xhyrom.dev/gtfs/sk/arriva-michalovce-as.zip",      "sk-arriva-mi-gtfs.zip",      "arrmi:",   "ARRIVA Michalovce (IDS Východ)"),
        ("https://transiq.xhyrom.dev/gtfs/sk/sad-humenne-as.zip",            "sk-sad-humenne-gtfs.zip",    "sadhe:",   "SAD Humenné (IDS Východ)"),
        ("https://transiq.xhyrom.dev/gtfs/sk/sad-poprad-as.zip",             "sk-sad-poprad-gtfs.zip",     "sadpp:",   "SAD Poprad (IDS Východ)"),
        ("https://transiq.xhyrom.dev/gtfs/sk/dpmp.zip",                      "sk-dpmp-gtfs.zip",           "dpmp:",    "DPMP Prešov"),
        // Remaining Slovak regional bus operators (all 8 regions)
        ("https://transiq.xhyrom.dev/gtfs/sk/arriva-liorbus-as.zip",         "sk-arriva-liorbus-gtfs.zip", "arrlio:",  "ARRIVA Liorbus"),
        ("https://transiq.xhyrom.dev/gtfs/sk/arriva-nitra-as.zip",           "sk-arriva-nitra-gtfs.zip",   "arrnr:",   "ARRIVA Nitra"),
        ("https://transiq.xhyrom.dev/gtfs/sk/arriva-nove-zamky-as.zip",      "sk-arriva-nz-gtfs.zip",      "arrnz:",   "ARRIVA Nové Zámky"),
        ("https://transiq.xhyrom.dev/gtfs/sk/arriva-trnava-as.zip",          "sk-arriva-trnava-gtfs.zip",  "arrtt:",   "ARRIVA Trnava"),
        ("https://transiq.xhyrom.dev/gtfs/sk/sad-dunajska-streda-as.zip",    "sk-sad-ds-gtfs.zip",         "sadds:",   "SAD Dunajská Streda"),
        ("https://transiq.xhyrom.dev/gtfs/sk/sad-lucenec-as.zip",            "sk-sad-lucenec-gtfs.zip",    "sadlc:",   "SAD Lučenec"),
        ("https://transiq.xhyrom.dev/gtfs/sk/sad-prievidza-as.zip",          "sk-sad-prievidza-gtfs.zip",  "sadpd:",   "SAD Prievidza"),
        ("https://transiq.xhyrom.dev/gtfs/sk/sad-trencin-as.zip",            "sk-sad-trencin-gtfs.zip",    "sadtn:",   "SAD Trenčín"),
        ("https://transiq.xhyrom.dev/gtfs/sk/sad-zilina-as.zip",             "sk-sad-zilina-gtfs.zip",     "sadza:",   "SAD Žilina"),
        ("https://transiq.xhyrom.dev/gtfs/sk/sad-zvolen-as.zip",             "sk-sad-zvolen-gtfs.zip",     "sadzv:",   "SAD Zvolen"),
        // Long-distance & local SK feeds
        ("https://transiq.xhyrom.dev/gtfs/sk/slovak-lines-express-as.zip",   "sk-slovak-lines-gtfs.zip",   "slexp:",   "Slovak Lines Express"),
        ("https://transiq.xhyrom.dev/gtfs/sk/regiojet-as.zip",               "sk-regiojet-gtfs.zip",       "rjsk:",    "RegioJet SK"),
        ("https://transiq.xhyrom.dev/gtfs/sk/a-express-sro.zip",             "sk-a-express-gtfs.zip",      "aexp:",    "A-Express"),
        ("https://transiq.xhyrom.dev/gtfs/sk/cestovna-kancelaria-daka.zip",  "sk-daka-gtfs.zip",           "daka:",    "DAKA"),
        ("https://github.gtfs.sk/kompa-vojka/gtfs.zip",                      "sk-kompa-vojka-gtfs.zip",    "kompa:",   "Kompa Vojka"),
        ("https://github.gtfs.sk/mirror-dzk/gtfs.zip",                       "sk-dzk-gtfs.zip",            "dzk:",     "Detská železnica Košice")
    ];

    foreach (var feed in skFeeds) {
        try {
            await SupplementaryGtfsMerger.MergeFullFeedAsync(
                feed.Url, feed.ZipName, feed.Prefix, feed.Label,
                CacheDir, baseDate, csvConfig,
                stops, stopMetadata, stopIdMap, childToParentMap,
                tripIdMap, tripServiceMasks, tripMetadata, connections, stopFlags);
        } catch (Exception ex) {
            Console.WriteLine($"  [WARN] Failed to merge SK feed '{feed.Label}': {ex.Message}");
        }
    }
}

if (country is "cz" or "sk" or "nl" or "ch" or "lu" or "dk") {
    await CrossBorderGtfsMerger.MergeAsync(
        country, CacheDir, baseDate, csvConfig,
        stops, stopMetadata, stopIdMap,
        tripIdMap, tripServiceMasks, tripMetadata, connections);
}

if (country == "cz") {
    await RegioJetTrainStitcher.StitchAsync(
        CacheDir, baseDate,
        stops, stopMetadata, stopIdMap,
        tripMetadata, connections);
}

string osmPbfPath = country switch {
    "nl" => $"{CacheDir}/netherlands-latest.osm.pbf",
    "ch" => $"{CacheDir}/switzerland-latest.osm.pbf",
    "sk" => $"{CacheDir}/slovakia-latest.osm.pbf",
    "lu" => $"{CacheDir}/luxembourg-latest.osm.pbf",
    "dk" => $"{CacheDir}/denmark-latest.osm.pbf",
    "ee" => $"{CacheDir}/estonia-latest.osm.pbf",
    "ie" => $"{CacheDir}/ireland-and-northern-ireland-latest.osm.pbf",
    _    => $"{CacheDir}/czech-republic-latest.osm.pbf"
};

List<Transfer>   transfers   = TransferParser.ParseAndAssignToStops(archive, stops, stopIdMap, childToParentMap, csvConfig, osmPbfPath, tripIdMap, tripMetadata);

CompiledDataset dataset = new(
    stops, stopMetadata, stopIdMap,
    serviceMasks, tripIdMap, tripServiceMasks, tripMetadata,
    connections, transfers, baseDate
);

await TimetableSerializer.SerializeAsync(dataset, outputPath);

string metaPath = Path.ChangeExtension(outputPath, ".meta.bin");
MetadataContext.Save(metaPath, stopMetadata, tripMetadata);
Console.WriteLine($"Serialized metadata to {metaPath}");

string flagsPath = Path.Combine(Path.GetDirectoryName(outputPath) ?? CacheDir, Path.GetFileNameWithoutExtension(outputPath) + ".stopflags.bin");
using (FileStream fsFlags = File.Create(flagsPath))
using (BufferedStream bsFlags = new(fsFlags, 65536))
using (BinaryWriter bwFlags = new(bsFlags)) {
    bwFlags.Write(stopFlags.Count);
    foreach (var ((tid, sid), fl) in stopFlags) {
        bwFlags.Write(tid);
        bwFlags.Write(sid);
        bwFlags.Write(fl);
    }
}
Console.WriteLine($"Serialized {stopFlags.Count:N0} per-stop flags to {flagsPath}");

Console.WriteLine("\n=== Verifying Router & Latency ===");
using TimetableContext context = TimetableContext.Load(outputPath);
ConnectionScanRouter   router  = new(context);

// Verify search via the compiled MetadataContext
StopMetadata fromMeta = context.Metadata?.SearchStops(verifyFromQuery).FirstOrDefault()
    ?? stopMetadata.First(s => s.Name.Contains(verifyFromQuery, StringComparison.OrdinalIgnoreCase));

StopMetadata toMeta = context.Metadata?.SearchStops(verifyToQuery).FirstOrDefault()
    ?? stopMetadata.First(s => s.Name.Contains(verifyToQuery, StringComparison.OrdinalIgnoreCase));

uint originId = fromMeta.Index;
uint targetId = toMeta.Index;

Console.WriteLine($"Route: [{originId}] '{fromMeta.Name}' -> [{targetId}] '{toMeta.Name}'");

DateTime depTime = baseDate.AddHours(8);

router.FindEarliestArrival(originId, targetId, depTime);

Stopwatch         sw   = Stopwatch.StartNew();
List<JourneyLeg>? legs = router.FindEarliestArrival(originId, targetId, depTime);
sw.Stop();

Console.WriteLine($"Query finished in {sw.Elapsed.TotalMilliseconds:F2} ms ({sw.ElapsedTicks:N0} ticks).");

if (legs is null || legs.Count == 0) {
    Console.WriteLine("No journey found.");
}
else {
    Console.WriteLine($"Found journey with {legs.Count} leg(s):");
    Console.WriteLine(new string('-', 60));

    foreach (JourneyLeg leg in legs) {
        string depTimeStr = $"{leg.DepartureTime / 60:D2}:{leg.DepartureTime % 60:D2}";
        string arrTimeStr = $"{leg.ArrivalTime   / 60:D2}:{leg.ArrivalTime   % 60:D2}";

        StopMetadata depStop = context.Metadata?.GetStop(leg.DepartureStopId) ?? stopMetadata[(int)leg.DepartureStopId];
        StopMetadata arrStop = context.Metadata?.GetStop(leg.ArrivalStopId)   ?? stopMetadata[(int)leg.ArrivalStopId];

        if (leg.IsTransfer) {
            Console.WriteLine($"  [WALK] {depTimeStr} -> {arrTimeStr} | Transfer to {arrStop.Name}");
        }
        else {
            TripMetadata trip = context.Metadata?.GetTrip(leg.TripId) ?? tripMetadata[(int)leg.TripId];
            Console.WriteLine(
                $"  [TRIP] {depTimeStr} {depStop.Name} -> {arrTimeStr} {arrStop.Name} | {trip.ShortName} ({trip.Headsign})");
        }
    }

    Console.WriteLine(new string('-', 60));
}