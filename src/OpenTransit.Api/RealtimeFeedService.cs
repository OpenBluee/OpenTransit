using System.Globalization;
using System.IO.Compression;
using OpenTransit.Core;

namespace OpenTransit.Api;

public sealed class RealtimeFeedService(
    TimetableContext             ctx,
    CountryTimetableRegistry     registry,
    LiveDelayStore               store,
    IHttpClientFactory           httpFactory,
    ILogger<RealtimeFeedService> logger
) : BackgroundService {
    const string CzpttUrl      = "https://motis.obehy.cz/get-feeds/cz-czptt-gtfs-rt.pb";
    const string PidUrl        = "https://api.golemio.cz/v2/vehiclepositions/gtfsrt/pid_feed.pb";
    const string JdfUrl        = "https://motis.obehy.cz/get-feeds/cz-jdf-gtfs-rt.pb";
    const string IdzkTripUrl   = "https://datahub.idzk.cz/gtfs-rt/trip_updates.pb";
    const string IdzkPosUrl    = "https://datahub.idzk.cz/gtfs-rt/vehicle_positions.pb";
    const string IdsJmkGtfsUrl = "https://kordis-jmk.cz/gtfs/gtfs.zip";
    const string IdsJmkRtUrl   = "https://kordis-jmk.cz/gtfs/gtfsReal.dat";
    const string DukTripUrl    = "https://tabule.portabo.cz/api/v1-tabule/gtfsReal/trip_updates";
    const string DukPosUrl     = "https://tabule.portabo.cz/api/v1-tabule/gtfsReal/vehicle_positions";
    const string NlTripUrl     = "https://gtfs.ovapi.nl/nl/tripUpdates.pb";
    const string NlTrainUrl    = "https://gtfs.ovapi.nl/nl/trainUpdates.pb";
    const string NlPosUrl      = "https://gtfs.ovapi.nl/nl/vehiclePositions.pb";
    const string SkZsrTripUrl  = "https://jbb.ghsq.de/gtfs/zsr/TripUpdates";
    const string SkZsrPosUrl   = "https://jbb.ghsq.de/gtfs/zsr/VehiclePositions";
    const string EeElronPosUrl = "https://jbb.ghsq.de/gtfs/elron/VehiclePositions";
    const string ChTripUrl     = "https://api.opentransportdata.swiss/la/gtfs-rt";
    const string IeTripUrl     = "https://api.nationaltransport.ie/gtfsr/v2/TripUpdates";

    static readonly TimeZoneInfo PragueTz = ResolvePragueTz();

    readonly record struct TripSummary(
        uint   TripId,
        ushort FirstDepMin,
        ushort LastArrMin,
        float  MinLat,
        float  MaxLat,
        float  MinLon,
        float  MaxLon,
        string LineLabel,
        string LastStopName
    );

    Dictionary<string, List<TripSummary>>             _trainsByShortName = new(StringComparer.OrdinalIgnoreCase);
    Dictionary<(string, ushort), List<TripSummary>>   _tripsByRouteStart = new();
    Dictionary<string, List<TripSummary>>             _tripsByRoute      = new(StringComparer.OrdinalIgnoreCase);
    Dictionary<string, Dictionary<string, uint>>      _gtfsTripIdMaps    = new(StringComparer.OrdinalIgnoreCase);
    Dictionary<string, (string RouteKey, ushort FirstDepMin)> _idsJmkTripMap = new(StringComparer.Ordinal);
    DateTime _idsJmkIndexLoadedUtc = DateTime.MinValue;
    bool _indexed;

    public int LastCzpttMatched { get; private set; }
    public int LastPidMatched   { get; private set; }
    public int LastJdfMatched   { get; private set; }
    public int LastIdzkMatched  { get; private set; }
    public int LastIdsJmkMatched { get; private set; }
    public int LastDukMatched   { get; private set; }
    public int LastNlMatched    { get; private set; }
    public int LastSkMatched    { get; private set; }
    public int LastChMatched    { get; private set; }
    public int LastIeMatched    { get; private set; }
    public DateTime? LastPollUtc { get; private set; }

    public Task TriggerPollNowAsync(CancellationToken ct) => PollAllFeedsAsync(ct);

    protected override async Task ExecuteAsync(CancellationToken stoppingToken) {
        // Yield startup so Kestrel binds immediately
        await Task.Delay(TimeSpan.FromSeconds(2), stoppingToken);

        BuildIndex();

        while (!stoppingToken.IsCancellationRequested) {
            try {
                await PollAllFeedsAsync(stoppingToken);
            } catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) {
                break;
            } catch (Exception ex) {
                logger.LogWarning(ex, "Realtime feed poll cycle failed");
            }

            try {
                await Task.Delay(TimeSpan.FromSeconds(45), stoppingToken);
            } catch (OperationCanceledException) {
                break;
            }
        }
    }

    void BuildIndex() {
        if (_indexed || ctx.Metadata is null) return;
        MetadataContext meta = ctx.Metadata;
        ReadOnlySpan<Connection> conns = ctx.Connections.Span;

        int tripCount = (int)ctx.Header.TripCount;
        ushort[] firstDep = new ushort[tripCount];
        ushort[] lastArr  = new ushort[tripCount];
        float[]  minLat   = new float[tripCount];
        float[]  maxLat   = new float[tripCount];
        float[]  minLon   = new float[tripCount];
        float[]  maxLon   = new float[tripCount];
        uint[]   lastStop = new uint[tripCount];
        Array.Fill(firstDep, ushort.MaxValue);
        Array.Fill(minLat, float.MaxValue);
        Array.Fill(maxLat, float.MinValue);
        Array.Fill(minLon, float.MaxValue);
        Array.Fill(maxLon, float.MinValue);

        for (int i = 0; i < conns.Length; i++) {
            ref readonly Connection c = ref conns[i];
            int tid = (int)c.TripId;
            if ((uint)tid >= (uint)tripCount) continue;

            if (c.DepartureTime < firstDep[tid]) firstDep[tid] = c.DepartureTime;
            if (c.ArrivalTime >= lastArr[tid]) {
                lastArr[tid]  = c.ArrivalTime;
                lastStop[tid] = c.ArrivalStopId;
            }

            StopMetadata ds = meta.GetStop(c.DepartureStopId);
            if (ds.Latitude != 0 || ds.Longitude != 0) {
                if (ds.Latitude  < minLat[tid]) minLat[tid] = ds.Latitude;
                if (ds.Latitude  > maxLat[tid]) maxLat[tid] = ds.Latitude;
                if (ds.Longitude < minLon[tid]) minLon[tid] = ds.Longitude;
                if (ds.Longitude > maxLon[tid]) maxLon[tid] = ds.Longitude;
            }
            StopMetadata as_ = meta.GetStop(c.ArrivalStopId);
            if (as_.Latitude != 0 || as_.Longitude != 0) {
                if (as_.Latitude  < minLat[tid]) minLat[tid] = as_.Latitude;
                if (as_.Latitude  > maxLat[tid]) maxLat[tid] = as_.Latitude;
                if (as_.Longitude < minLon[tid]) minLon[tid] = as_.Longitude;
                if (as_.Longitude > maxLon[tid]) maxLon[tid] = as_.Longitude;
            }
        }

        for (int tid = 0; tid < tripCount; tid++) {
            if (firstDep[tid] == ushort.MaxValue) continue;
            TripMetadata tr = meta.GetTrip((uint)tid);
            string lineLabel = !string.IsNullOrEmpty(tr.RouteShortName) ? tr.RouteShortName : tr.ShortName;
            string lastStopName = meta.GetStop(lastStop[tid]).Name;

            TripSummary sum = new(
                TripId:       (uint)tid,
                FirstDepMin:  firstDep[tid],
                LastArrMin:   lastArr[tid],
                MinLat:       minLat[tid],
                MaxLat:       maxLat[tid],
                MinLon:       minLon[tid],
                MaxLon:       maxLon[tid],
                LineLabel:    lineLabel,
                LastStopName: lastStopName
            );

            if (tr.RouteType is 2 or 100 or 101 or 102 or 106 or 109 && !string.IsNullOrWhiteSpace(tr.ShortName)) {
                string key = tr.ShortName.Trim();
                if (!_trainsByShortName.TryGetValue(key, out var list)) {
                    list = [ ];
                    _trainsByShortName[key] = list;
                }
                list.Add(sum);
            }

            if (!string.IsNullOrWhiteSpace(tr.RouteShortName)) {
                string rKey = tr.RouteShortName.Trim().ToUpperInvariant();
                var startKey = (rKey, firstDep[tid]);
                if (!_tripsByRouteStart.TryGetValue(startKey, out var sList)) {
                    sList = [ ];
                    _tripsByRouteStart[startKey] = sList;
                }
                sList.Add(sum);

                if (!_tripsByRoute.TryGetValue(rKey, out var rList)) {
                    rList = [ ];
                    _tripsByRoute[rKey] = rList;
                }
                rList.Add(sum);
            }
        }

        _indexed = true;

        // Build direct GtfsTripId -> TripIndex maps for active international GTFS-RT countries
        BuildDirectTripIdMap("nl");
        BuildDirectTripIdMap("sk");
        BuildDirectTripIdMap("ee");
        if (!string.IsNullOrWhiteSpace(Environment.GetEnvironmentVariable("OPENTRANSIT_CH_RT_API_KEY"))) {
            BuildDirectTripIdMap("ch");
        }
        if (!string.IsNullOrWhiteSpace(Environment.GetEnvironmentVariable("OPENTRANSIT_IE_RT_API_KEY"))) {
            BuildDirectTripIdMap("ie");
        }

        logger.LogInformation(
            "Realtime index built: {Trains} train numbers, {Routes} routes, {IntlCountries} intl RT maps",
            _trainsByShortName.Count, _tripsByRoute.Count, _gtfsTripIdMaps.Count);
    }

    void BuildDirectTripIdMap(string countryCode) {
        if (!registry.TryGet(countryCode, out CountryDataset ds) || ds.Context.Metadata is null) return;
        TripMetadata[] trips = ds.Context.Metadata.Trips;
        var map = new Dictionary<string, uint>(trips.Length, StringComparer.Ordinal);
        for (int i = 0; i < trips.Length; i++) {
            string gid = trips[i].GtfsTripId;
            if (!string.IsNullOrEmpty(gid)) {
                map[gid] = (uint)i;
            }
        }
        _gtfsTripIdMaps[countryCode] = map;
        logger.LogInformation("Built direct GTFS-RT trip map for {Country}: {Count:N0} trips", countryCode.ToUpperInvariant(), map.Count);
    }

    async Task PollAllFeedsAsync(CancellationToken ct) {
        HttpClient http = httpFactory.CreateClient("RealtimeFeeds");
        bool strictOpenData = string.Equals(
            Environment.GetEnvironmentVariable("OPENTRANSIT_STRICT_OPENDATA"),
            "true",
            StringComparison.OrdinalIgnoreCase
        );
        Task<int> tCzptt   = strictOpenData ? Task.FromResult(0) : PollCzpttAsync(http, ct);
        Task<int> tPid     = PollPidAsync(http, ct);
        Task<int> tJdf     = strictOpenData ? Task.FromResult(0) : PollJdfAsync(http, ct);
        Task<int> tIdzk    = PollIdzkAsync(http, ct);
        Task<int> tIdsJmk  = PollIdsJmkAsync(http, ct);
        Task<int> tDuk     = PollDukAsync(http, ct);
        Task<int> tNlTrip  = PollDirectGtfsRtAsync(http, "nl", NlTripUrl,    "ovapi-nl",      null, null, ct);
        Task<int> tNlTrain = PollDirectGtfsRtAsync(http, "nl", NlTrainUrl,   "ovapi-nl-rail", null, null, ct);
        Task<int> tSkZsr   = PollDirectGtfsRtAsync(http, "sk", SkZsrTripUrl, "zsr-sk",        null, null, ct);

        string? chKey = Environment.GetEnvironmentVariable("OPENTRANSIT_CH_RT_API_KEY");
        string? ieKey = Environment.GetEnvironmentVariable("OPENTRANSIT_IE_RT_API_KEY");
        Task<int> tCh = !string.IsNullOrWhiteSpace(chKey)
            ? PollDirectGtfsRtAsync(http, "ch", ChTripUrl, "sbb-ch", "Authorization", chKey.Trim(), ct)
            : Task.FromResult(0);
        Task<int> tIe = !string.IsNullOrWhiteSpace(ieKey)
            ? PollDirectGtfsRtAsync(http, "ie", IeTripUrl, "tfi-ie", "x-api-key", ieKey.Trim(), ct)
            : Task.FromResult(0);

        await Task.WhenAll(tCzptt, tPid, tJdf, tIdzk, tIdsJmk, tDuk, tNlTrip, tNlTrain, tSkZsr, tCh, tIe);

        // Enrich international countries with live GPS VehiclePositions (SK ZSR, NL OVapi, EE Elron)
        Task<int> tSkPos = PollDirectVehiclePositionsAsync(http, "sk", SkZsrPosUrl,   "zsr-sk",   ct);
        Task<int> tNlPos = PollDirectVehiclePositionsAsync(http, "nl", NlPosUrl,      "ovapi-nl", ct);
        Task<int> tEePos = PollDirectVehiclePositionsAsync(http, "ee", EeElronPosUrl, "elron-ee", ct);
        await Task.WhenAll(tSkPos, tNlPos, tEePos);

        LastCzpttMatched  = await tCzptt;
        LastPidMatched    = await tPid;
        LastJdfMatched    = await tJdf;
        LastIdzkMatched   = await tIdzk;
        LastIdsJmkMatched = await tIdsJmk;
        LastDukMatched    = await tDuk;
        LastNlMatched     = (await tNlTrip) + (await tNlTrain) + (await tNlPos);
        LastSkMatched     = Math.Max(await tSkZsr, await tSkPos);
        LastChMatched     = await tCh;
        LastIeMatched     = await tIe;
        LastPollUtc       = DateTime.UtcNow;

        logger.LogInformation(
            "Realtime poll complete: CZPTT={Czptt}, PID={Pid}, JDF={Jdf}, IDZK={Idzk}, IDSJMK={IdsJmk}, DUK={Duk}, NL={Nl}, SK={Sk}, EE={Ee}, CH={Ch}, IE={Ie}",
            LastCzpttMatched, LastPidMatched, LastJdfMatched, LastIdzkMatched, LastIdsJmkMatched, LastDukMatched, LastNlMatched, LastSkMatched, await tEePos, LastChMatched, LastIeMatched);
    }

    async Task<int> PollDirectGtfsRtAsync(
        HttpClient http,
        string countryCode,
        string url,
        string sourceName,
        string? authHeader,
        string? authValue,
        CancellationToken ct
    ) {
        if (!_gtfsTripIdMaps.TryGetValue(countryCode, out Dictionary<string, uint>? tripMap)) return 0;
        if (!registry.TryGet(countryCode, out CountryDataset ds) || ds.Context.Metadata is null) return 0;

        byte[]? bytes = await FetchBytesSafeAsync(http, url, ct, authHeader, authValue);
        if (bytes is null || bytes.Length == 0) return 0;

        RtFeedResult feed = GtfsRtReader.Parse(bytes);
        MetadataContext meta = ds.Context.Metadata;
        DateTime baseDate = new(ds.Context.Header.BaseDateUtcTicks, DateTimeKind.Utc);
        ReadOnlySpan<ulong> tripMasks = ds.Context.TripMasks.Span;
        int matched = 0;

        foreach (RtTripUpdate tu in feed.TripUpdates) {
            if (string.IsNullOrEmpty(tu.TripId)) continue;
            if (!tripMap.TryGetValue(tu.TripId, out uint tid)) continue;

            int? delaySec = tu.Delay;
            if (!delaySec.HasValue && tu.StopTimeUpdates.Count > 0) {
                for (int i = tu.StopTimeUpdates.Count - 1; i >= 0; i--) {
                    RtStopTimeUpdate stu = tu.StopTimeUpdates[i];
                    delaySec = stu.DepartureDelay ?? stu.ArrivalDelay;
                    if (delaySec.HasValue) break;
                }
            }
            if (!delaySec.HasValue) continue;
            int clamped = delaySec.Value;
            if (clamped < -600 || clamped > 7200) continue;

            DateTime serviceDate = ParseServiceDate(tu.StartDate);
            int dayOffset = (serviceDate.Date - baseDate.Date).Days;
            if (dayOffset is < 0 or >= 64) continue;
            if (tid >= tripMasks.Length || (tripMasks[(int)tid] & (1UL << dayOffset)) == 0) continue;

            TripMetadata tr = meta.GetTrip(tid);
            string lineLabel = !string.IsNullOrEmpty(tr.RouteShortName) ? tr.RouteShortName : tr.ShortName;
            string dayStr = serviceDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

            store.UpsertFeed(new LiveDelayReport(
                TripId:       tid,
                Date:         dayStr,
                LineLabel:    lineLabel,
                StopIndex:    0,
                StopName:     tr.Headsign ?? "",
                EventType:    "feed",
                DelaySeconds: clamped,
                DelayMinutes: (int)Math.Round(clamped / 60.0),
                Latitude:     null,
                Longitude:    null,
                UpdatedAtUtc: DateTime.UtcNow,
                Source:       sourceName,
                Country:      countryCode
            ));
            matched++;
        }

        return matched;
    }

    async Task<int> PollDirectVehiclePositionsAsync(
        HttpClient http,
        string countryCode,
        string url,
        string sourceName,
        CancellationToken ct
    ) {
        if (!_gtfsTripIdMaps.TryGetValue(countryCode, out Dictionary<string, uint>? tripMap)) return 0;
        if (!registry.TryGet(countryCode, out CountryDataset ds) || ds.Context.Metadata is null) return 0;

        byte[]? bytes = await FetchBytesSafeAsync(http, url, ct);
        if (bytes is null || bytes.Length == 0) return 0;

        RtFeedResult feed = GtfsRtReader.Parse(bytes);
        MetadataContext meta = ds.Context.Metadata;
        DateTime nowLocal = TimeZoneInfo.ConvertTimeFromUtc(DateTime.UtcNow, PragueTz);
        string defaultDay = nowLocal.Date.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        int matched = 0;

        foreach (RtVehiclePosition vp in feed.VehiclePositions) {
            if (string.IsNullOrEmpty(vp.TripId)) continue;
            if (Math.Abs(vp.Latitude) < 0.01f && Math.Abs(vp.Longitude) < 0.01f) continue;
            if (!tripMap.TryGetValue(vp.TripId, out uint tid)) continue;

            string dayStr = defaultDay;
            TripMetadata tr = meta.GetTrip(tid);
            string lineLabel = !string.IsNullOrEmpty(tr.RouteShortName) ? tr.RouteShortName : tr.ShortName;

            LiveDelayReport? existing = store.TryGet(dayStr, tid, countryCode);
            if (existing is not null) {
                store.UpsertFeed(existing with { Latitude = vp.Latitude, Longitude = vp.Longitude, UpdatedAtUtc = DateTime.UtcNow });
            } else {
                store.UpsertFeed(new LiveDelayReport(
                    TripId:       tid,
                    Date:         dayStr,
                    LineLabel:    lineLabel,
                    StopIndex:    0,
                    StopName:     tr.Headsign ?? "",
                    EventType:    "feed",
                    DelaySeconds: 0,
                    DelayMinutes: 0,
                    Latitude:     vp.Latitude,
                    Longitude:    vp.Longitude,
                    UpdatedAtUtc: DateTime.UtcNow,
                    Source:       sourceName,
                    Country:      countryCode
                ));
            }
            matched++;
        }

        return matched;
    }

    async Task<int> PollCzpttAsync(HttpClient http, CancellationToken ct) {
        byte[]? bytes = await FetchBytesSafeAsync(http, CzpttUrl, ct);
        if (bytes is null || bytes.Length == 0) return 0;

        RtFeedResult feed = GtfsRtReader.Parse(bytes);
        Dictionary<string, RtVehiclePosition> vpByTrip = new(StringComparer.Ordinal);
        Dictionary<string, RtVehiclePosition> vpByTrain = new(StringComparer.OrdinalIgnoreCase);
        foreach (RtVehiclePosition vp in feed.VehiclePositions) {
            if (!string.IsNullOrEmpty(vp.TripId)) vpByTrip[vp.TripId] = vp;
            string? tn = ExtractTrainNumber(vp.VehicleId, vp.VehicleLabel);
            if (!string.IsNullOrEmpty(tn)) vpByTrain[tn] = vp;
        }

        DateTime baseDate = new(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc);
        ReadOnlySpan<ulong> tripMasks = ctx.TripMasks.Span;
        int matched = 0;

        foreach (RtTripUpdate tu in feed.TripUpdates) {
            string? trainNum = ExtractTrainNumber(tu.VehicleId, tu.VehicleLabel);
            if (string.IsNullOrEmpty(trainNum)) continue;
            if (!_trainsByShortName.TryGetValue(trainNum, out List<TripSummary>? candidates)) continue;

            DateTime serviceDate = ParseServiceDate(tu.StartDate);
            int dayOffset = (serviceDate.Date - baseDate.Date).Days;
            if (dayOffset is < 0 or >= 64) continue;
            ulong dayBit = 1UL << dayOffset;
            string dayStr = serviceDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

            RtVehiclePosition? vp = null;
            if (!string.IsNullOrEmpty(tu.TripId)) vpByTrip.TryGetValue(tu.TripId, out vp);
            vp ??= vpByTrain.GetValueOrDefault(trainNum);

            long? lastStuEpoch = null;
            int?  directDelay  = tu.Delay;
            if (tu.StopTimeUpdates.Count > 0) {
                RtStopTimeUpdate last = tu.StopTimeUpdates[^1];
                directDelay ??= last.DepartureDelay ?? last.ArrivalDelay;
                lastStuEpoch = last.ArrivalTime ?? last.DepartureTime;
            }

            TripSummary? best = null;
            int bestDelay = 0;
            int bestAbsErr = int.MaxValue;

            foreach (TripSummary cand in candidates) {
                if (cand.TripId >= tripMasks.Length || (tripMasks[(int)cand.TripId] & dayBit) == 0) continue;

                int delaySec;
                if (directDelay.HasValue) {
                    delaySec = directDelay.Value;
                } else if (lastStuEpoch.HasValue) {
                    long schedLast = GetPragueEpochSeconds(serviceDate, cand.LastArrMin);
                    delaySec = (int)(lastStuEpoch.Value - schedLast);
                } else {
                    continue;
                }

                if (delaySec < -600 || delaySec > 7200) continue;
                int absErr = Math.Abs(delaySec);
                if (vp is not null && !InBounds(cand, vp.Latitude, vp.Longitude, 0.25f)) {
                    absErr += 3600;
                }
                if (absErr < bestAbsErr) {
                    bestAbsErr = absErr;
                    best = cand;
                    bestDelay = delaySec;
                }
            }

            if (best is not null) {
                TripSummary b = best.Value;
                store.UpsertFeed(new LiveDelayReport(
                    TripId:       b.TripId,
                    Date:         dayStr,
                    LineLabel:    b.LineLabel,
                    StopIndex:    0,
                    StopName:     "SŽ / ČD live",
                    EventType:    "feed",
                    DelaySeconds: bestDelay,
                    DelayMinutes: (int)Math.Round(bestDelay / 60.0),
                    Latitude:     vp is not null ? vp.Latitude : null,
                    Longitude:    vp is not null ? vp.Longitude : null,
                    UpdatedAtUtc: DateTime.UtcNow,
                    Source:       "czptt"
                ));
                matched++;
            }
        }

        return matched;
    }

    async Task<int> PollPidAsync(HttpClient http, CancellationToken ct) {
        byte[]? bytes = await FetchBytesSafeAsync(http, PidUrl, ct);
        if (bytes is null || bytes.Length == 0) return 0;

        RtFeedResult feed = GtfsRtReader.Parse(bytes);
        Dictionary<string, RtVehiclePosition> vpByTrip = new(StringComparer.Ordinal);
        foreach (RtVehiclePosition vp in feed.VehiclePositions) {
            if (!string.IsNullOrEmpty(vp.TripId)) vpByTrip[vp.TripId] = vp;
        }

        DateTime baseDate = new(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc);
        ReadOnlySpan<ulong> tripMasks = ctx.TripMasks.Span;
        int matched = 0;

        foreach (RtTripUpdate tu in feed.TripUpdates) {
            if (string.IsNullOrEmpty(tu.RouteId) || string.IsNullOrEmpty(tu.StartTime)) continue;
            string routeName = NormalizePidRoute(tu.RouteId);
            if (!TryParseStartMinutes(tu.StartTime, out ushort startMin)) continue;

            if (!_tripsByRouteStart.TryGetValue((routeName, startMin), out List<TripSummary>? candidates)) continue;

            DateTime serviceDate = ParseServiceDate(tu.StartDate);
            int dayOffset = (serviceDate.Date - baseDate.Date).Days;
            if (dayOffset is < 0 or >= 64) continue;
            ulong dayBit = 1UL << dayOffset;
            string dayStr = serviceDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

            int? delaySec = tu.Delay;
            if (!delaySec.HasValue && tu.StopTimeUpdates.Count > 0) {
                for (int i = tu.StopTimeUpdates.Count - 1; i >= 0; i--) {
                    RtStopTimeUpdate stu = tu.StopTimeUpdates[i];
                    if (stu.DepartureDelay.HasValue || stu.ArrivalDelay.HasValue) {
                        delaySec = stu.DepartureDelay ?? stu.ArrivalDelay;
                        break;
                    }
                }
            }
            if (!delaySec.HasValue) continue;
            int clampedDelay = Math.Clamp(delaySec.Value, -600, 7200);

            RtVehiclePosition? vp = !string.IsNullOrEmpty(tu.TripId) ? vpByTrip.GetValueOrDefault(tu.TripId) : null;

            TripSummary? best = null;
            foreach (TripSummary cand in candidates) {
                if (cand.TripId >= tripMasks.Length || (tripMasks[(int)cand.TripId] & dayBit) == 0) continue;
                if (vp is not null && InBounds(cand, vp.Latitude, vp.Longitude, 0.04f)) {
                    best = cand;
                    break;
                }
                best ??= cand;
            }

            if (best is not null) {
                TripSummary b = best.Value;
                store.UpsertFeed(new LiveDelayReport(
                    TripId:       b.TripId,
                    Date:         dayStr,
                    LineLabel:    b.LineLabel,
                    StopIndex:    0,
                    StopName:     "PID live",
                    EventType:    "feed",
                    DelaySeconds: clampedDelay,
                    DelayMinutes: (int)Math.Round(clampedDelay / 60.0),
                    Latitude:     vp is not null ? vp.Latitude : null,
                    Longitude:    vp is not null ? vp.Longitude : null,
                    UpdatedAtUtc: DateTime.UtcNow,
                    Source:       "pid"
                ));
                matched++;
            }
        }

        return matched;
    }

    async Task<int> PollJdfAsync(HttpClient http, CancellationToken ct) {
        byte[]? bytes = await FetchBytesSafeAsync(http, JdfUrl, ct);
        if (bytes is null || bytes.Length == 0) return 0;

        RtFeedResult feed = GtfsRtReader.Parse(bytes);
        Dictionary<string, RtVehiclePosition> vpByTrip = new(StringComparer.Ordinal);
        foreach (RtVehiclePosition vp in feed.VehiclePositions) {
            if (!string.IsNullOrEmpty(vp.TripId)) vpByTrip[vp.TripId] = vp;
        }

        DateTime baseDate = new(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc);
        ReadOnlySpan<ulong> tripMasks = ctx.TripMasks.Span;
        int matched = 0;

        foreach (RtTripUpdate tu in feed.TripUpdates) {
            if (string.IsNullOrEmpty(tu.TripId)) continue;
            // Format: jdf:trip:690414:260830:25 -> line6 = 690414 -> suffix = 414
            string? lineSuffix = ExtractJdfLineSuffix(tu.TripId);
            if (string.IsNullOrEmpty(lineSuffix)) continue;
            if (!_tripsByRoute.TryGetValue(lineSuffix, out List<TripSummary>? candidates)) continue;

            RtVehiclePosition? vp = vpByTrip.GetValueOrDefault(tu.TripId);
            // Require GPS VehiclePosition for JDF to avoid cross-region line number collisions (e.g. two regions having a line "101")
            if (vp is null) continue;

            long? lastStuEpoch = null;
            int?  directDelay  = tu.Delay;
            if (tu.StopTimeUpdates.Count > 0) {
                RtStopTimeUpdate last = tu.StopTimeUpdates[^1];
                directDelay ??= last.DepartureDelay ?? last.ArrivalDelay;
                lastStuEpoch = last.ArrivalTime ?? last.DepartureTime;
            }
            if (!directDelay.HasValue && !lastStuEpoch.HasValue) continue;

            DateTime serviceDate = ParseServiceDate(tu.StartDate);
            int dayOffset = (serviceDate.Date - baseDate.Date).Days;
            if (dayOffset is < 0 or >= 64) continue;
            ulong dayBit = 1UL << dayOffset;
            string dayStr = serviceDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

            TripSummary? best = null;
            int bestDelay = 0;
            int bestScore = int.MaxValue;

            foreach (TripSummary cand in candidates) {
                if (cand.TripId >= tripMasks.Length || (tripMasks[(int)cand.TripId] & dayBit) == 0) continue;
                if (!InBounds(cand, vp.Latitude, vp.Longitude, 0.03f)) continue;

                int delaySec;
                if (directDelay.HasValue) {
                    delaySec = directDelay.Value;
                } else {
                    long schedLast = GetPragueEpochSeconds(serviceDate, cand.LastArrMin);
                    delaySec = (int)(lastStuEpoch!.Value - schedLast);
                }

                // Tight sanity window for regional bus matching (-5 min .. +45 min)
                if (delaySec < -300 || delaySec > 2700) continue;

                int score = Math.Abs(delaySec);
                if (score < bestScore) {
                    bestScore = score;
                    best = cand;
                    bestDelay = delaySec;
                }
            }

            if (best is not null) {
                TripSummary b = best.Value;
                store.UpsertFeed(new LiveDelayReport(
                    TripId:       b.TripId,
                    Date:         dayStr,
                    LineLabel:    b.LineLabel,
                    StopIndex:    0,
                    StopName:     "JDF / CIS live",
                    EventType:    "feed",
                    DelaySeconds: bestDelay,
                    DelayMinutes: (int)Math.Round(bestDelay / 60.0),
                    Latitude:     vp.Latitude,
                    Longitude:    vp.Longitude,
                    UpdatedAtUtc: DateTime.UtcNow,
                    Source:       "jdf"
                ));
                matched++;
            }
        }

        return matched;
    }

    async Task<int> PollIdzkAsync(HttpClient http, CancellationToken ct) {
        Task<byte[]?> tTu = FetchBytesSafeAsync(http, IdzkTripUrl, ct);
        Task<byte[]?> tVp = FetchBytesSafeAsync(http, IdzkPosUrl, ct);
        await Task.WhenAll(tTu, tVp);

        byte[]? tuBytes = await tTu;
        if (tuBytes is null || tuBytes.Length == 0) return 0;

        RtFeedResult tuFeed = GtfsRtReader.Parse(tuBytes);
        Dictionary<string, RtVehiclePosition> vpByTrip = new(StringComparer.Ordinal);
        byte[]? vpBytes = await tVp;
        if (vpBytes is { Length: > 0 }) {
            RtFeedResult vpFeed = GtfsRtReader.Parse(vpBytes);
            foreach (RtVehiclePosition vp in vpFeed.VehiclePositions) {
                if (!string.IsNullOrEmpty(vp.TripId)) vpByTrip[vp.TripId] = vp;
            }
        }

        DateTime baseDate = new(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc);
        ReadOnlySpan<ulong> tripMasks = ctx.TripMasks.Span;
        DateTime nowPrague = TimeZoneInfo.ConvertTimeFromUtc(DateTime.UtcNow, PragueTz);
        int nowMin = nowPrague.Hour * 60 + nowPrague.Minute;
        int matched = 0;

        foreach (RtTripUpdate tu in tuFeed.TripUpdates) {
            if (string.IsNullOrEmpty(tu.TripId) || tu.TripId.StartsWith("VLAK", StringComparison.OrdinalIgnoreCase)) continue;
            string? lineKey = ExtractIdzkLineKey(tu.RouteId, tu.TripId);
            if (string.IsNullOrEmpty(lineKey)) continue;
            if (!_tripsByRoute.TryGetValue(lineKey, out List<TripSummary>? candidates)) continue;

            int? delaySec = tu.Delay;
            if (!delaySec.HasValue && tu.StopTimeUpdates.Count > 0) {
                for (int i = tu.StopTimeUpdates.Count - 1; i >= 0; i--) {
                    RtStopTimeUpdate stu = tu.StopTimeUpdates[i];
                    if (stu.DepartureDelay.HasValue || stu.ArrivalDelay.HasValue) {
                        delaySec = stu.DepartureDelay ?? stu.ArrivalDelay;
                        break;
                    }
                }
            }
            if (!delaySec.HasValue) continue;
            int clampedDelay = Math.Clamp(delaySec.Value, -300, 2700);

            DateTime serviceDate = ParseServiceDate(tu.StartDate);
            int dayOffset = (serviceDate.Date - baseDate.Date).Days;
            if (dayOffset is < 0 or >= 64) continue;
            ulong dayBit = 1UL << dayOffset;
            string dayStr = serviceDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

            RtVehiclePosition? vp = vpByTrip.GetValueOrDefault(tu.TripId);

            TripSummary? best = null;
            int bestScore = int.MaxValue;
            foreach (TripSummary cand in candidates) {
                if (cand.TripId >= tripMasks.Length || (tripMasks[(int)cand.TripId] & dayBit) == 0) continue;
                // Must be in Zlín region (48.85..49.55, 17.15..18.45)
                if (cand.MaxLat < 48.85f || cand.MinLat > 49.55f || cand.MaxLon < 17.15f || cand.MinLon > 18.45f) continue;
                if (vp is not null && !InBounds(cand, vp.Latitude, vp.Longitude, 0.04f)) continue;

                // Must be currently active (around nowMin)
                if (nowMin < cand.FirstDepMin - 15 || nowMin > cand.LastArrMin + 45) continue;
                int midMin = (cand.FirstDepMin + cand.LastArrMin) / 2;
                int score = Math.Abs(nowMin - midMin);
                if (score < bestScore) {
                    bestScore = score;
                    best = cand;
                }
            }

            if (best is not null) {
                TripSummary b = best.Value;
                store.UpsertFeed(new LiveDelayReport(
                    TripId:       b.TripId,
                    Date:         dayStr,
                    LineLabel:    b.LineLabel,
                    StopIndex:    0,
                    StopName:     "IDZK live",
                    EventType:    "feed",
                    DelaySeconds: clampedDelay,
                    DelayMinutes: (int)Math.Round(clampedDelay / 60.0),
                    Latitude:     vp is not null ? vp.Latitude : null,
                    Longitude:    vp is not null ? vp.Longitude : null,
                    UpdatedAtUtc: DateTime.UtcNow,
                    Source:       "idzk"
                ));
                matched++;
            }
        }

        return matched;
    }

    static string? ExtractIdzkLineKey(string? routeId, string? tripId) {
        if (!string.IsNullOrWhiteSpace(routeId)) {
            string r = routeId.Trim();
            if (r.Length > 1 && (r[0] == 'L' || r[0] == 'l') && char.IsDigit(r[1])) {
                return r[1..].TrimStart('0').ToUpperInvariant();
            }
            // e.g. mhd_zlin_otrokovice_825015 or 805303_1
            int lastUnderscore = r.LastIndexOf('_');
            string tail = lastUnderscore >= 0 ? r[(lastUnderscore + 1)..] : r;
            if (tail.Length == 6 && tail.All(char.IsDigit)) {
                string s = tail[3..].TrimStart('0');
                return string.IsNullOrEmpty(s) ? "0" : s;
            }
            string head = lastUnderscore >= 0 ? r[..lastUnderscore] : r;
            if (head.Length == 6 && head.All(char.IsDigit)) {
                string s = head[3..].TrimStart('0');
                return string.IsNullOrEmpty(s) ? "0" : s;
            }
        }
        if (!string.IsNullOrWhiteSpace(tripId)) {
            int idx = tripId.IndexOf('_');
            if (idx == 6 && tripId[..6].All(char.IsDigit)) {
                string s = tripId[3..6].TrimStart('0');
                return string.IsNullOrEmpty(s) ? "0" : s;
            }
        }
        return null;
    }

    async Task EnsureIdsJmkTripIndexAsync(HttpClient http, CancellationToken ct) {
        if (_idsJmkTripMap.Count > 0 && DateTime.UtcNow - _idsJmkIndexLoadedUtc < TimeSpan.FromHours(24)) return;
        try {
            byte[]? zipBytes = await FetchBytesSafeAsync(http, IdsJmkGtfsUrl, ct);
            if (zipBytes is null || zipBytes.Length == 0) return;

            using MemoryStream ms = new(zipBytes);
            using ZipArchive archive = new(ms, ZipArchiveMode.Read);

            Dictionary<string, string> routeShort = new(StringComparer.Ordinal);
            if (archive.GetEntry("routes.txt") is { } rEntry) {
                using StreamReader sr = new(rEntry.Open());
                string? header = sr.ReadLine();
                if (header is not null) {
                    string[] cols = SplitCsvLine(header);
                    int iId = Array.IndexOf(cols, "route_id");
                    int iSn = Array.IndexOf(cols, "route_short_name");
                    if (iId >= 0 && iSn >= 0) {
                        while (sr.ReadLine() is { } line) {
                            string[] f = SplitCsvLine(line);
                            if (iId < f.Length && iSn < f.Length && !string.IsNullOrEmpty(f[iId])) {
                                routeShort[f[iId]] = f[iSn].Trim().ToUpperInvariant();
                            }
                        }
                    }
                }
            }

            Dictionary<string, string> tripToRoute = new(StringComparer.Ordinal);
            if (archive.GetEntry("trips.txt") is { } tEntry) {
                using StreamReader sr = new(tEntry.Open());
                string? header = sr.ReadLine();
                if (header is not null) {
                    string[] cols = SplitCsvLine(header);
                    int iRid = Array.IndexOf(cols, "route_id");
                    int iTid = Array.IndexOf(cols, "trip_id");
                    if (iRid >= 0 && iTid >= 0) {
                        while (sr.ReadLine() is { } line) {
                            string[] f = SplitCsvLine(line);
                            if (iRid < f.Length && iTid < f.Length && routeShort.TryGetValue(f[iRid], out string? rsn) && !string.IsNullOrEmpty(rsn)) {
                                tripToRoute[f[iTid]] = rsn;
                            }
                        }
                    }
                }
            }

            Dictionary<string, (string RouteKey, ushort FirstDepMin)> newMap = new(tripToRoute.Count, StringComparer.Ordinal);
            if (archive.GetEntry("stop_times.txt") is { } stEntry) {
                using StreamReader sr = new(stEntry.Open());
                string? header = sr.ReadLine();
                if (header is not null) {
                    string[] cols = SplitCsvLine(header);
                    int iTid = Array.IndexOf(cols, "trip_id");
                    int iDep = Array.IndexOf(cols, "departure_time");
                    int iSeq = Array.IndexOf(cols, "stop_sequence");
                    if (iTid >= 0 && iDep >= 0) {
                        while (sr.ReadLine() is { } line) {
                            string[] f = SplitCsvLine(line);
                            if (iTid >= f.Length || iDep >= f.Length) continue;
                            string tid = f[iTid];
                            if (newMap.ContainsKey(tid)) continue;
                            if (iSeq >= 0 && iSeq < f.Length && f[iSeq] is not ("1" or "0")) continue;
                            if (!tripToRoute.TryGetValue(tid, out string? rsn)) continue;
                            if (TryParseStartMinutes(f[iDep], out ushort depMin)) {
                                newMap[tid] = (rsn, depMin);
                            }
                        }
                    }
                }
            }

            if (newMap.Count > 0) {
                _idsJmkTripMap = newMap;
                _idsJmkIndexLoadedUtc = DateTime.UtcNow;
                logger.LogInformation("Loaded IDS JMK trip index: {Count:N0} trips", newMap.Count);
            }
        } catch (Exception ex) {
            logger.LogWarning(ex, "Failed to load IDS JMK static GTFS trip index");
        }
    }

    static string[] SplitCsvLine(string line) {
        if (!line.Contains('"')) return line.Split(',');
        List<string> res = new(8);
        bool inQ = false;
        int start = 0;
        for (int i = 0; i < line.Length; i++) {
            char c = line[i];
            if (c == '"') inQ = !inQ;
            else if (c == ',' && !inQ) {
                res.Add(line[start..i].Trim('"'));
                start = i + 1;
            }
        }
        res.Add(line[start..].Trim('"'));
        return res.ToArray();
    }

    async Task<int> PollIdsJmkAsync(HttpClient http, CancellationToken ct) {
        await EnsureIdsJmkTripIndexAsync(http, ct);
        if (_idsJmkTripMap.Count == 0) return 0;

        byte[]? bytes = await FetchBytesSafeAsync(http, IdsJmkRtUrl, ct);
        if (bytes is null || bytes.Length == 0) return 0;

        RtFeedResult feed = GtfsRtReader.Parse(bytes);
        DateTime baseDate = new(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc);
        DateTime nowPrague = TimeZoneInfo.ConvertTimeFromUtc(DateTime.UtcNow, PragueTz);
        int dayOffset = (nowPrague.Date - baseDate.Date).Days;
        if (dayOffset is < 0 or >= 64) return 0;
        ulong dayBit = 1UL << dayOffset;
        string dayStr = nowPrague.Date.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        ReadOnlySpan<ulong> tripMasks = ctx.TripMasks.Span;

        HashSet<uint> seenTrips = new();
        int matched = 0;

        foreach (RtVehiclePosition vp in feed.VehiclePositions) {
            if (string.IsNullOrEmpty(vp.TripId)) continue;
            if (vp.Latitude < 48.6f || vp.Latitude > 49.7f || vp.Longitude < 15.5f || vp.Longitude > 17.8f) continue;
            if (!_idsJmkTripMap.TryGetValue(vp.TripId, out var info)) continue;
            if (!_tripsByRouteStart.TryGetValue((info.RouteKey, info.FirstDepMin), out List<TripSummary>? candidates)) continue;

            TripSummary? best = null;
            foreach (TripSummary cand in candidates) {
                if (cand.TripId >= tripMasks.Length || (tripMasks[(int)cand.TripId] & dayBit) == 0) continue;
                if (InBounds(cand, vp.Latitude, vp.Longitude, 0.04f)) {
                    best = cand;
                    break;
                }
            }

            if (best is not null && seenTrips.Add(best.Value.TripId)) {
                TripSummary b = best.Value;
                LiveDelayReport? existing = store.TryGet(dayStr, b.TripId, "cz");
                if (existing is not null && !string.Equals(existing.Source, "idsjmk", StringComparison.OrdinalIgnoreCase)) {
                    // Keep real dispatch delay from CZPTT/JDF, only enrich GPS if missing
                    if (existing.Latitude is null || existing.Longitude is null) {
                        store.UpsertFeed(existing with { Latitude = vp.Latitude, Longitude = vp.Longitude });
                    }
                } else {
                    store.UpsertFeed(new LiveDelayReport(
                        TripId:       b.TripId,
                        Date:         dayStr,
                        LineLabel:    b.LineLabel,
                        StopIndex:    0,
                        StopName:     "IDS JMK GPS",
                        EventType:    "feed",
                        DelaySeconds: 0,
                        DelayMinutes: 0,
                        Latitude:     vp.Latitude,
                        Longitude:    vp.Longitude,
                        UpdatedAtUtc: DateTime.UtcNow,
                        Source:       "idsjmk"
                    ));
                }
                matched++;
            }
        }

        return matched;
    }

    async Task<int> PollDukAsync(HttpClient http, CancellationToken ct) {
        Task<byte[]?> tTu = FetchBytesSafeAsync(http, DukTripUrl, ct);
        Task<byte[]?> tVp = FetchBytesSafeAsync(http, DukPosUrl, ct);
        await Task.WhenAll(tTu, tVp);

        byte[]? tuBytes = await tTu;
        if (tuBytes is null || tuBytes.Length == 0) return 0;

        RtFeedResult tuFeed = GtfsRtReader.Parse(tuBytes);
        Dictionary<string, RtVehiclePosition> vpByTrip = new(StringComparer.Ordinal);
        byte[]? vpBytes = await tVp;
        if (vpBytes is { Length: > 0 }) {
            RtFeedResult vpFeed = GtfsRtReader.Parse(vpBytes);
            foreach (RtVehiclePosition vp in vpFeed.VehiclePositions) {
                if (!string.IsNullOrEmpty(vp.TripId)) vpByTrip[vp.TripId] = vp;
            }
        }

        DateTime baseDate = new(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc);
        ReadOnlySpan<ulong> tripMasks = ctx.TripMasks.Span;
        DateTime nowPrague = TimeZoneInfo.ConvertTimeFromUtc(DateTime.UtcNow, PragueTz);
        int nowMin = nowPrague.Hour * 60 + nowPrague.Minute;
        int matched = 0;

        foreach (RtTripUpdate tu in tuFeed.TripUpdates) {
            if (string.IsNullOrEmpty(tu.TripId)) continue;
            string? lineKey = ExtractDukLineKey(tu.RouteId, tu.TripId);
            if (string.IsNullOrEmpty(lineKey)) continue;
            if (!_tripsByRoute.TryGetValue(lineKey, out List<TripSummary>? candidates)) continue;

            int? delaySec = tu.Delay;
            if (!delaySec.HasValue && tu.StopTimeUpdates.Count > 0) {
                for (int i = tu.StopTimeUpdates.Count - 1; i >= 0; i--) {
                    RtStopTimeUpdate stu = tu.StopTimeUpdates[i];
                    if (stu.DepartureDelay.HasValue || stu.ArrivalDelay.HasValue) {
                        delaySec = stu.DepartureDelay ?? stu.ArrivalDelay;
                        break;
                    }
                }
            }
            if (!delaySec.HasValue) continue;
            int clampedDelay = Math.Clamp(delaySec.Value, -300, 2700);

            DateTime serviceDate = ParseServiceDate(tu.StartDate);
            int dayOffset = (serviceDate.Date - baseDate.Date).Days;
            if (dayOffset is < 0 or >= 64) continue;
            ulong dayBit = 1UL << dayOffset;
            string dayStr = serviceDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

            RtVehiclePosition? vp = vpByTrip.GetValueOrDefault(tu.TripId);

            TripSummary? best = null;
            int bestScore = int.MaxValue;
            foreach (TripSummary cand in candidates) {
                if (cand.TripId >= tripMasks.Length || (tripMasks[(int)cand.TripId] & dayBit) == 0) continue;
                // Must be in Ústecký kraj region (49.95..51.15, 12.85..14.85)
                if (cand.MaxLat < 49.95f || cand.MinLat > 51.15f || cand.MaxLon < 12.85f || cand.MinLon > 14.85f) continue;
                if (vp is not null && !InBounds(cand, vp.Latitude, vp.Longitude, 0.04f)) continue;

                if (nowMin < cand.FirstDepMin - 15 || nowMin > cand.LastArrMin + 45) continue;
                int midMin = (cand.FirstDepMin + cand.LastArrMin) / 2;
                int score = Math.Abs(nowMin - midMin);
                if (score < bestScore) {
                    bestScore = score;
                    best = cand;
                }
            }

            if (best is not null) {
                TripSummary b = best.Value;
                store.UpsertFeed(new LiveDelayReport(
                    TripId:       b.TripId,
                    Date:         dayStr,
                    LineLabel:    b.LineLabel,
                    StopIndex:    0,
                    StopName:     "DÚK live",
                    EventType:    "feed",
                    DelaySeconds: clampedDelay,
                    DelayMinutes: (int)Math.Round(clampedDelay / 60.0),
                    Latitude:     vp is not null ? vp.Latitude : null,
                    Longitude:    vp is not null ? vp.Longitude : null,
                    UpdatedAtUtc: DateTime.UtcNow,
                    Source:       "duk"
                ));
                matched++;
            }
        }

        return matched;
    }

    static string? ExtractDukLineKey(string? routeId, string? tripId) {
        // e.g. tripId = "CIST-585101-10121-75-30" -> 6-digit CIS line "585101" -> "101"
        if (!string.IsNullOrWhiteSpace(tripId)) {
            string[] parts = tripId.Split('-');
            foreach (string p in parts) {
                if (p.Length == 6 && p.All(char.IsDigit)) {
                    string s = p[3..].TrimStart('0');
                    return string.IsNullOrEmpty(s) ? "0" : s;
                }
            }
        }
        if (!string.IsNullOrWhiteSpace(routeId)) {
            string r = routeId.Trim();
            if (r.Length == 6 && r.All(char.IsDigit)) {
                string s = r[3..].TrimStart('0');
                return string.IsNullOrEmpty(s) ? "0" : s;
            }
            if (r.Length is >= 1 and <= 4) return r.ToUpperInvariant();
        }
        return null;
    }

    static async Task<byte[]?> FetchBytesSafeAsync(
        HttpClient http,
        string url,
        CancellationToken ct,
        string? authHeader = null,
        string? authValue = null
    ) {
        try {
            using HttpRequestMessage req = new(HttpMethod.Get, url);
            req.Headers.UserAgent.ParseAdd("OpenTransit/1.0");
            if (!string.IsNullOrEmpty(authHeader) && !string.IsNullOrEmpty(authValue)) {
                req.Headers.TryAddWithoutValidation(authHeader, authValue);
            }
            using HttpResponseMessage resp = await http.SendAsync(req, ct);
            if (!resp.IsSuccessStatusCode) return null;
            return await resp.Content.ReadAsByteArrayAsync(ct);
        } catch {
            return null;
        }
    }

    static bool InBounds(TripSummary s, float lat, float lon, float pad) =>
        lat >= s.MinLat - pad && lat <= s.MaxLat + pad &&
        lon >= s.MinLon - pad && lon <= s.MaxLon + pad;

    static string? ExtractTrainNumber(string? vehId, string? vehLabel) {
        if (!string.IsNullOrWhiteSpace(vehLabel)) return vehLabel.Trim();
        if (!string.IsNullOrWhiteSpace(vehId)) {
            int idx = vehId.LastIndexOf(':');
            string part = idx >= 0 ? vehId[(idx + 1)..] : vehId;
            if (!string.IsNullOrWhiteSpace(part)) return part.Trim();
        }
        return null;
    }

    static string NormalizePidRoute(string routeId) {
        string r = routeId.Trim().ToUpperInvariant();
        return r switch {
            "L991" => "A",
            "L992" => "B",
            "L993" => "C",
            _ => r.StartsWith('L') && r.Length > 1 ? r[1..] : r
        };
    }

    static string? ExtractJdfLineSuffix(string tripId) {
        // jdf:trip:690414:260830:25
        string[] parts = tripId.Split(':');
        if (parts.Length < 3) return null;
        string line6 = parts[2];
        if (line6.Length != 6) return line6.TrimStart('0').ToUpperInvariant();
        string suf = line6[3..].TrimStart('0');
        return string.IsNullOrEmpty(suf) ? line6.TrimStart('0').ToUpperInvariant() : suf.ToUpperInvariant();
    }

    static bool TryParseStartMinutes(string startTime, out ushort minutes) {
        minutes = 0;
        string[] parts = startTime.Split(':');
        if (parts.Length < 2) return false;
        if (!int.TryParse(parts[0], out int h) || !int.TryParse(parts[1], out int m)) return false;
        int total = h * 60 + m;
        if (total < 0 || total > ushort.MaxValue) return false;
        minutes = (ushort)total;
        return true;
    }

    static DateTime ParseServiceDate(string? startDate) {
        if (!string.IsNullOrWhiteSpace(startDate) &&
            startDate.Length == 8 &&
            DateTime.TryParseExact(startDate, "yyyyMMdd", CultureInfo.InvariantCulture, DateTimeStyles.None, out DateTime parsed)) {
            return parsed;
        }
        return TimeZoneInfo.ConvertTimeFromUtc(DateTime.UtcNow, PragueTz).Date;
    }

    static long GetPragueEpochSeconds(DateTime serviceDate, ushort minutes) {
        DateTime local = DateTime.SpecifyKind(serviceDate.Date.AddMinutes(minutes), DateTimeKind.Unspecified);
        DateTime utc = TimeZoneInfo.ConvertTimeToUtc(local, PragueTz);
        return new DateTimeOffset(utc, TimeSpan.Zero).ToUnixTimeSeconds();
    }

    static TimeZoneInfo ResolvePragueTz() {
        try { return TimeZoneInfo.FindSystemTimeZoneById("Europe/Prague"); }
        catch { return TimeZoneInfo.Local; }
    }
}

