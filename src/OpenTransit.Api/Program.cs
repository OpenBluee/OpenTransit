using System.Collections.Concurrent;
using System.Diagnostics;
using OpenTransit.Api;
using OpenTransit.Core;
using Scalar.AspNetCore;

WebApplicationBuilder builder = WebApplication.CreateBuilder(args);
builder.Services.AddOpenApi();
builder.Services.AddHttpClient<IredoTariffClient>(client => {
    client.Timeout = TimeSpan.FromSeconds(8);
});
builder.Services.AddHttpClient<IdolTariffClient>(client => {
    client.Timeout = TimeSpan.FromSeconds(8);
});
builder.Services.AddHttpClient<RegioJetTariffClient>(client => {
    client.Timeout = TimeSpan.FromSeconds(8);
});
builder.Services.AddHttpClient("RealtimeFeeds", client => {
    client.Timeout = TimeSpan.FromSeconds(15);
});

string timetablePath = ResolveTimetablePath();
CountryTimetableRegistry registry = new(timetablePath);
builder.Services.AddSingleton(registry);
builder.Services.AddSingleton(registry.Default.Context);
builder.Services.AddSingleton(registry.Default.Router);
builder.Services.AddSingleton(registry.Default.StopIndex);
builder.Services.AddSingleton<LiveDelayStore>();
builder.Services.AddSingleton<RealtimeFeedService>();
builder.Services.AddHostedService(sp => sp.GetRequiredService<RealtimeFeedService>());
builder.Services.AddSingleton<SharedMobilityService>();
builder.Services.AddHostedService(sp => sp.GetRequiredService<SharedMobilityService>());
builder.Services.AddSingleton<DisruptionService>();
builder.Services.AddHostedService(sp => sp.GetRequiredService<DisruptionService>());
builder.Services.AddSingleton<TrainAmenitiesService>();
builder.Services.AddSingleton<TrainCompositionService>();
builder.Services.AddSingleton<FlixBusPriceService>();
builder.Services.AddSingleton<NavigationService>();
builder.Services.AddSingleton<SzStationBoardService>();
string cacheDirPath = Path.Combine(AppContext.BaseDirectory, "cache");
IredoTariffClient.ConfigurePersistence(cacheDirPath);
IredoSplitCache.ConfigurePersistence(cacheDirPath);
builder.Services.AddSingleton(new CustomLayoutStore(cacheDirPath));
builder.Services.AddSingleton(new PlannedTripStore(cacheDirPath));
builder.Services.AddSingleton(new TripReportStore(cacheDirPath));
builder.Services.AddSingleton(new CommunityToiletStore(cacheDirPath));
builder.Services.AddSingleton(new LiveShareStore(cacheDirPath));
builder.Services.AddSingleton(new CrowdsourcedShapeStore(cacheDirPath));
builder.Services.AddSingleton(new AdminAuthService(cacheDirPath));
builder.Services.AddSingleton(new AdminMetricsStore(cacheDirPath));

WebApplication app = builder.Build();

if (app.Environment.IsDevelopment()) {
    app.MapOpenApi();
    app.MapScalarApiReference();
}

app.Use(async (httpCtx, next) => {
    var sw = System.Diagnostics.Stopwatch.StartNew();
    await next();
    sw.Stop();
    var metrics = httpCtx.RequestServices.GetRequiredService<AdminMetricsStore>();
    metrics.RecordRequest(httpCtx.Request.Path.Value ?? "", httpCtx.Response.StatusCode, sw.Elapsed.TotalMilliseconds);
});

app.UseDefaultFiles();
app.UseStaticFiles();

app.MapGet("/download/OpenTransit.apk", (HttpContext httpCtx, IWebHostEnvironment env) => {
    string apkPath = Path.Combine(env.WebRootPath ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"), "downloads", "OpenTransit.apk");
    if (!File.Exists(apkPath)) {
        return Results.NotFound("APK soubor nebyl nalezen.");
    }
    httpCtx.Response.Headers.CacheControl = "no-store, no-cache, must-revalidate";
    return Results.File(apkPath, "application/vnd.android.package-archive", "OpenTransit.apk");
});

IResult ServeAdminApk(HttpContext httpCtx, IWebHostEnvironment env) {
    string apkPath = Path.Combine(env.WebRootPath ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"), "downloads", "OpenTransitAdmin.apk");
    if (!File.Exists(apkPath)) {
        return Results.NotFound("Admin APK soubor nebyl nalezen.");
    }
    httpCtx.Response.Headers.CacheControl = "no-store, no-cache, must-revalidate";
    return Results.File(apkPath, "application/vnd.android.package-archive", "OpenTransitAdmin.apk");
}
app.MapGet("/download/OpenTransitAdmin.apk", ServeAdminApk);
app.MapGet("/downloads/OpenTransitAdmin.apk", ServeAdminApk);

app.MapGet("/api/app/version", (IWebHostEnvironment env) => {
    string downloadsDir = Path.Combine(env.WebRootPath ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"), "downloads");
    string apkPath = Path.Combine(downloadsDir, "OpenTransit.apk");
    if (!File.Exists(apkPath)) {
        return Results.NotFound(new { error = "APK not available" });
    }

    FileInfo fi = new(apkPath);
    int versionCode = 1;
    string versionName = "1.0";
    string releaseNotes = "";

    string metaPath = Path.Combine(downloadsDir, "version.json");
    if (File.Exists(metaPath)) {
        try {
            using var doc = System.Text.Json.JsonDocument.Parse(File.ReadAllText(metaPath));
            var root = doc.RootElement;
            if (root.TryGetProperty("versionCode", out var vc)) versionCode = vc.GetInt32();
            if (root.TryGetProperty("versionName", out var vn)) versionName = vn.GetString() ?? versionName;
            if (root.TryGetProperty("releaseNotes", out var rn)) releaseNotes = rn.GetString() ?? "";
        } catch { }
    }

    return Results.Ok(new {
        versionCode,
        versionName,
        releaseNotes,
        apkSizeBytes = fi.Length,
        updatedAtUtc = fi.LastWriteTimeUtc,
        downloadUrl = $"/download/OpenTransit.apk?v={versionCode}"
    });
});

app.MapGet("/api/countries", (CountryTimetableRegistry reg) => {
    return Results.Ok(reg.All.Select(d => new {
        code = d.Code,
        name = d.Name,
        isBeta = d.IsBeta,
        stops = d.Context.Header.StopCount,
        trips = d.Context.Header.TripCount,
        connections = d.Context.Header.ConnectionCount
    }));
});

app.MapGet("/api/offline/info", (string? country, CountryTimetableRegistry reg) => {
    CountryDataset ds = reg.Get(country);
    TimetableContext ctx = ds.Context;
    string binPath = ds.TimetablePath;
    string metaPath = Path.ChangeExtension(binPath, ".meta.bin");
    if (!File.Exists(binPath) || !File.Exists(metaPath)) {
        return Results.NotFound(new { error = "Timetable files not found" });
    }
    string binGz = EnsureGzipped(binPath);
    string metaGz = EnsureGzipped(metaPath);
    FileInfo binFi = new(binPath);
    FileInfo metaFi = new(metaPath);
    FileInfo binGzFi = new(binGz);
    FileInfo metaGzFi = new(metaGz);
    DateTime baseDate = new(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc);

    return Results.Ok(new {
        country = ds.Code,
        baseDate = baseDate.ToString("yyyy-MM-dd"),
        updatedAtUtc = binFi.LastWriteTimeUtc,
        binSizeBytes = binFi.Length,
        metaSizeBytes = metaFi.Length,
        binGzipSizeBytes = binGzFi.Length,
        metaGzipSizeBytes = metaGzFi.Length,
        totalDownloadBytes = binGzFi.Length + metaGzFi.Length,
        stops = ctx.Header.StopCount,
        trips = ctx.Header.TripCount,
        connections = ctx.Header.ConnectionCount
    });
});

app.MapGet("/api/offline/timetable.bin.gz", (string? country, CountryTimetableRegistry reg) => {
    CountryDataset ds = reg.Get(country);
    string gzPath = EnsureGzipped(ds.TimetablePath);
    return Results.File(gzPath, "application/gzip", Path.GetFileName(gzPath));
});

app.MapGet("/api/offline/timetable.meta.bin.gz", (string? country, CountryTimetableRegistry reg) => {
    CountryDataset ds = reg.Get(country);
    string metaPath = Path.ChangeExtension(ds.TimetablePath, ".meta.bin");
    string gzPath = EnsureGzipped(metaPath);
    return Results.File(gzPath, "application/gzip", Path.GetFileName(gzPath));
});

app.MapGet("/api/health", (TimetableContext ctx, LiveDelayStore liveStore, RealtimeFeedService rt, SharedMobilityService mobility) => {
    DateTime baseDate = new(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc);
    return Results.Ok(new {
        baseDate = baseDate.ToString("yyyy-MM-dd"),
        stops = ctx.Header.StopCount,
        transfers = ctx.Header.TransferCount,
        trips = ctx.Header.TripCount,
        connections = ctx.Header.ConnectionCount,
        realtime = new {
            activeCount = liveStore.ActiveCount,
            czptt = rt.LastCzpttMatched,
            pid = rt.LastPidMatched,
            jdf = rt.LastJdfMatched,
            idzk = rt.LastIdzkMatched,
            idsjmk = rt.LastIdsJmkMatched,
            nl = rt.LastNlMatched,
            sk = rt.LastSkMatched,
            ch = rt.LastChMatched,
            ie = rt.LastIeMatched,
            lastPollUtc = rt.LastPollUtc
        },
        mobility = new {
            stations = mobility.StationCount,
            liveVehicles = mobility.LiveBikeCount,
            providers = mobility.ProviderCounts,
            lastUpdatedUtc = mobility.LastUpdatedUtc
        }
    });
});

app.MapPost("/api/live-delay", (LiveDelaySubmission req, LiveDelayStore store) => {
    if (req.TripId < 0 || string.IsNullOrWhiteSpace(req.Date)) {
        return Results.BadRequest();
    }
    int clampedSec = Math.Clamp(req.DelaySeconds, -600, 7200);
    string eventType = string.Equals(req.EventType, "enter", StringComparison.OrdinalIgnoreCase) ? "enter" : "exit";
    LiveDelayReport report = store.Upsert(new(
        req.TripId,
        req.Date.Trim(),
        req.LineLabel ?? "",
        req.StopIndex,
        req.StopName ?? "",
        eventType,
        clampedSec,
        (int)Math.Round(clampedSec / 60.0),
        req.Latitude,
        req.Longitude,
        DateTime.UtcNow,
        Source: "gps",
        Country: string.IsNullOrWhiteSpace(req.Country) ? "cz" : req.Country.Trim().ToLowerInvariant()
    ));
    return Results.Ok(report);
});

app.MapGet("/api/live-delay", (long tripId, string? date, string? country, LiveDelayStore store) => {
    string day = string.IsNullOrWhiteSpace(date) ? GetPragueNow().ToString("yyyy-MM-dd") : date.Trim();
    string cc  = string.IsNullOrWhiteSpace(country) ? "cz" : country.Trim().ToLowerInvariant();
    LiveDelayReport? report = store.TryGet(day, tripId, cc);
    return report is null ? Results.NotFound() : Results.Ok(report);
});

app.MapGet("/api/live-delays", (string? date, string? country, LiveDelayStore store) => {
    string? day = string.IsNullOrWhiteSpace(date) ? null : date.Trim();
    string? cc  = string.IsNullOrWhiteSpace(country) ? null : country.Trim().ToLowerInvariant();
    return Results.Ok(new {
        delays = store.GetActive(day, cc)
    });
});

app.MapGet("/api/live-vehicles", (
    string? country,
    double? minLat,
    double? maxLat,
    double? minLon,
    double? maxLon,
    string? mode,
    int? limit,
    LiveDelayStore store,
    CountryTimetableRegistry reg
) => {
    string cc = string.IsNullOrWhiteSpace(country) ? "cz" : country.Trim().ToLowerInvariant();
    int maxItems = Math.Clamp(limit ?? 350, 1, 800);
    string modeFilter = (mode ?? "all").Trim().ToLowerInvariant();
    bool hasBbox = minLat.HasValue && maxLat.HasValue && minLon.HasValue && maxLon.HasValue;

    MetadataContext? meta = reg.TryGet(cc, out CountryDataset ds) ? ds.Context.Metadata : null;
    IReadOnlyList<LiveDelayReport> active = store.GetActive(date: null, country: cc);

    int totalWithGps = 0;
    int totalInView = 0;
    List<object> vehicles = new(Math.Min(maxItems, 256));
    HashSet<long> seenTrips = new();

    static bool MatchesMode(int routeType, string modeFilter) {
        if (modeFilter == "all") return true;
        bool isRail  = routeType == 2 || (routeType >= 100 && routeType <= 199);
        bool isMetro = routeType == 1 || (routeType >= 400 && routeType <= 405);
        bool isTram  = routeType == 0 || (routeType >= 900 && routeType <= 999);
        bool isBus   = !isRail && !isMetro && !isTram;
        return modeFilter switch {
            "train" => isRail,
            "metro" => isMetro,
            "tram"  => isTram,
            "bus"   => isBus,
            _       => true
        };
    }

    foreach (LiveDelayReport r in active) {
        if (r.Latitude is null || r.Longitude is null) continue;
        double lat = r.Latitude.Value;
        double lon = r.Longitude.Value;
        if (Math.Abs(lat) < 0.01 && Math.Abs(lon) < 0.01) continue;
        totalWithGps++;

        if (hasBbox && (lat < minLat!.Value || lat > maxLat!.Value || lon < minLon!.Value || lon > maxLon!.Value)) {
            continue;
        }

        int routeType = 3;
        string routeShortName = r.LineLabel ?? "";
        string shortName = "";
        string headsign = "";
        string agencyName = "";

        if (meta is not null && r.TripId >= 0 && r.TripId < meta.Trips.Length) {
            TripMetadata tr = meta.GetTrip((uint)r.TripId);
            routeType = tr.RouteType;
            routeShortName = tr.RouteShortName;
            shortName = tr.ShortName;
            headsign = tr.Headsign;
            agencyName = tr.AgencyName;
        }

        if (!MatchesMode(routeType, modeFilter)) continue;

        seenTrips.Add(r.TripId);
        totalInView++;
        if (vehicles.Count < maxItems) {
            vehicles.Add(new {
                tripId         = r.TripId,
                date           = r.Date,
                line           = r.LineLabel,
                routeShortName,
                shortName,
                headsign,
                routeType,
                agencyName,
                lat,
                lon,
                delaySeconds   = r.DelaySeconds,
                delayMinutes   = r.DelayMinutes,
                source         = r.Source,
                updatedAtUtc   = r.UpdatedAtUtc
            });
        }
    }

    // For countries without full live GPS feeds (e.g. CH, LU, DK, IE, or regional buses in SK/EE/NL),
    // interpolate currently-running scheduled trips along their active segment so every country is alive on the Map.
    if (cc != "cz" && totalWithGps < 200 && reg.TryGet(cc, out CountryDataset fallbackDs) && fallbackDs.Context.Metadata is not null) {
        TimeZoneInfo countryTz = cc switch {
            "ie" => TimeZoneInfo.TryFindSystemTimeZoneById("Europe/Dublin", out var tzIe) ? tzIe : TimeZoneInfo.Utc,
            "ee" => TimeZoneInfo.TryFindSystemTimeZoneById("Europe/Tallinn", out var tzEe) ? tzEe : TimeZoneInfo.Utc,
            _    => TimeZoneInfo.TryFindSystemTimeZoneById("Europe/Prague", out var tzCe) ? tzCe : TimeZoneInfo.Utc
        };
        DateTime nowLocal = TimeZoneInfo.ConvertTimeFromUtc(DateTime.UtcNow, countryTz);
        DateTime baseDate = new(fallbackDs.Context.Header.BaseDateUtcTicks, DateTimeKind.Utc);
        int dayOffset = (nowLocal.Date - baseDate.Date).Days;
        if (dayOffset is >= 0 and < 64) {
            ulong dayBit = 1UL << dayOffset;
            string dayStr = nowLocal.Date.ToString("yyyy-MM-dd");
            double nowMinExact = nowLocal.Hour * 60.0 + nowLocal.Minute + nowLocal.Second / 60.0;
            int nowMinInt = (int)nowMinExact;

            ReadOnlySpan<Connection> conns = fallbackDs.Context.Connections.Span;
            ReadOnlySpan<ulong> tripMasks = fallbackDs.Context.TripMasks.Span;
            ReadOnlySpan<Stop> stopsSpan = fallbackDs.Context.Stops.Span;
            MetadataContext fMeta = fallbackDs.Context.Metadata;

            // Binary search first connection with DepartureTime >= nowMinInt - 180
            int lo = 0, hi = conns.Length;
            int minSearchDep = Math.Max(0, nowMinInt - 180);
            while (lo < hi) {
                int mid = (lo + hi) >> 1;
                if (conns[mid].DepartureTime < minSearchDep) lo = mid + 1;
                else hi = mid;
            }

            (double MinLat, double MaxLat, double MinLon, double MaxLon) countryBounds = cc switch {
                "cz" => (48.40, 51.20, 11.90, 19.00),
                "sk" => (47.60, 49.75, 16.70, 22.70),
                "nl" => (50.60, 53.70,  3.20,  7.40),
                "ch" => (45.70, 47.95,  5.80, 10.65),
                "lu" => (49.30, 50.30,  5.60,  6.70),
                "dk" => (54.40, 57.90,  7.90, 15.30),
                "ee" => (57.40, 59.80, 21.60, 28.40),
                "ie" => (51.30, 55.55, -10.70, -5.30),
                _    => (-90.0, 90.0, -180.0, 180.0)
            };

            for (int i = lo; i < conns.Length; i++) {
                ref readonly Connection c = ref conns[i];
                if (c.DepartureTime > nowMinInt) break;
                if (c.ArrivalTime < nowMinInt) continue;
                int tid = (int)c.TripId;
                if ((uint)tid >= (uint)tripMasks.Length || (tripMasks[tid] & dayBit) == 0) continue;
                if (!seenTrips.Add(tid)) continue;

                if (c.DepartureStopId >= stopsSpan.Length || c.ArrivalStopId >= stopsSpan.Length) continue;
                Stop sFrom = stopsSpan[(int)c.DepartureStopId];
                Stop sTo   = stopsSpan[(int)c.ArrivalStopId];
                if ((Math.Abs(sFrom.Latitude) < 0.01f && Math.Abs(sFrom.Longitude) < 0.01f) ||
                    (Math.Abs(sTo.Latitude) < 0.01f && Math.Abs(sTo.Longitude) < 0.01f)) continue;

                double span = Math.Max(1.0, c.ArrivalTime - c.DepartureTime);
                double frac = Math.Clamp((nowMinExact - c.DepartureTime) / span, 0.0, 1.0);
                double lat  = sFrom.Latitude  + (sTo.Latitude  - sFrom.Latitude)  * frac;
                double lon  = sFrom.Longitude + (sTo.Longitude - sFrom.Longitude) * frac;

                // Keep only vehicles currently inside (or just across the border of) the selected country
                if (lat < countryBounds.MinLat || lat > countryBounds.MaxLat ||
                    lon < countryBounds.MinLon || lon > countryBounds.MaxLon) {
                    continue;
                }

                totalWithGps++;
                if (hasBbox && (lat < minLat!.Value || lat > maxLat!.Value || lon < minLon!.Value || lon > maxLon!.Value)) {
                    continue;
                }

                TripMetadata tr = fMeta.GetTrip((uint)tid);
                if (!MatchesMode(tr.RouteType, modeFilter)) continue;

                LiveDelayReport? delayRep = store.TryGet(dayStr, tid, cc);
                totalInView++;
                if (vehicles.Count < maxItems) {
                    vehicles.Add(new {
                        tripId         = (long)tid,
                        date           = dayStr,
                        line           = !string.IsNullOrEmpty(tr.RouteShortName) ? tr.RouteShortName : tr.ShortName,
                        routeShortName = tr.RouteShortName,
                        shortName      = tr.ShortName,
                        headsign       = tr.Headsign,
                        routeType      = tr.RouteType,
                        agencyName     = tr.AgencyName,
                        lat,
                        lon,
                        delaySeconds   = delayRep?.DelaySeconds ?? 0,
                        delayMinutes   = delayRep?.DelayMinutes ?? 0,
                        source         = delayRep?.Source ?? "schedule",
                        updatedAtUtc   = DateTime.UtcNow
                    });
                }
            }
        }
    }

    return Results.Ok(new {
        country = cc,
        totalWithGps,
        totalInView,
        vehicles
    });
});

app.MapGet("/api/live-delay-events", (long? tripId, string? date, LiveDelayStore store) => {
    string? day = string.IsNullOrWhiteSpace(date) ? null : date.Trim();
    return Results.Ok(new {
        events = store.GetEvents(day, tripId)
    });
});

app.MapGet("/api/trips/search", (
    string? q,
    string? date,
    int? limit,
    string? country,
    CountryTimetableRegistry reg,
    LiveDelayStore liveStore,
    DisruptionService disruptionsSvc
) => {
    string query = (q ?? "").Trim();
    if (query.Length < 1) return Results.Ok(new { query, date = "", trips = Array.Empty<object>() });

    CountryDataset ds = reg.Get(country);
    TimetableContext ctx = ds.Context;
    if (ctx.Metadata is null) return Results.Ok(new { query, date = "", trips = Array.Empty<object>() });

    int maxResults = Math.Clamp(limit ?? 25, 1, 50);
    bool isCz = string.Equals(ds.Code, "cz", StringComparison.OrdinalIgnoreCase);

    DateTime baseDate = new(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc);
    DateTime targetDate = DateTime.TryParseExact(date, "yyyy-MM-dd", System.Globalization.CultureInfo.InvariantCulture, System.Globalization.DateTimeStyles.None, out DateTime parsedDt)
        ? parsedDt.Date
        : GetPragueNow().Date;
    string dayStr = targetDate.ToString("yyyy-MM-dd", System.Globalization.CultureInfo.InvariantCulture);
    int dayOffset = (targetDate - baseDate.Date).Days;
    ulong dayBit = dayOffset is >= 0 and < 64 ? (1UL << dayOffset) : 0UL;

    static string Fold(string? s) {
        if (string.IsNullOrWhiteSpace(s)) return "";
        string d = s.Trim().ToLowerInvariant().Normalize(System.Text.NormalizationForm.FormD);
        System.Text.StringBuilder sb = new(d.Length);
        foreach (char ch in d) {
            if (System.Globalization.CharUnicodeInfo.GetUnicodeCategory(ch) != System.Globalization.UnicodeCategory.NonSpacingMark) sb.Append(ch);
        }
        return sb.ToString();
    }

    string[] tokens = Fold(query).Split(' ', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
    if (tokens.Length == 0) return Results.Ok(new { query, date = dayStr, trips = Array.Empty<object>() });

    MetadataContext meta = ctx.Metadata;
    ReadOnlySpan<ulong> tripMasks = ctx.TripMasks.Span;

    // Score matching trips (prefer active on targetDate, exact shortName/routeShortName match, rail/named trains first)
    List<(uint TripId, int Score, bool ActiveToday)> scored = [ ];
    for (int i = 0; i < meta.Trips.Length; i++) {
        TripMetadata tr = meta.Trips[i];
        string fRoute = Fold(tr.RouteShortName);
        string fShort = Fold(tr.ShortName);
        string fAgency = Fold(tr.AgencyName);
        string fHead = Fold(tr.Headsign);
        string combined = $"{fRoute} {fShort} {fAgency} {fHead}";

        bool allMatch = true;
        int score = 0;
        foreach (string tok in tokens) {
            bool inShort = fShort.Contains(tok, StringComparison.Ordinal);
            bool inRoute = fRoute.Contains(tok, StringComparison.Ordinal);
            bool inAgency = fAgency.Contains(tok, StringComparison.Ordinal);
            bool inHead = fHead.Contains(tok, StringComparison.Ordinal);
            if (!inShort && !inRoute && !inAgency && !inHead) {
                allMatch = false;
                break;
            }
            if (fShort == tok || fRoute == tok) score += 100;
            else if (inShort) score += 60;
            else if (inRoute) score += 50;
            else if (inAgency) score += 25;
            else score += 10;
        }
        if (!allMatch) continue;

        bool activeToday = dayBit != 0 && i < tripMasks.Length && (tripMasks[i] & dayBit) != 0;
        if (activeToday) score += 40;
        if (tr.RouteType == 2 || tr.RouteType is >= 100 and <= 199) score += 15;
        scored.Add(((uint)i, score, activeToday));
    }

    // If we have matches active today, prioritize them; otherwise fall back to any matching trip
    bool anyActive = scored.Any(x => x.ActiveToday);
    var topIds = scored
        .Where(x => !anyActive || x.ActiveToday)
        .OrderByDescending(x => x.Score)
        .ThenBy(x => x.TripId)
        .Take(maxResults)
        .Select(x => x.TripId)
        .ToHashSet();

    if (topIds.Count == 0) {
        return Results.Ok(new { query, date = dayStr, trips = Array.Empty<object>() });
    }

    // Single pass over connections to collect first & last stop/time for matched trips
    Dictionary<uint, (ushort FirstDep, uint FirstStop, ushort LastArr, uint LastStop)> bounds = new(topIds.Count);
    ReadOnlySpan<Connection> conns = ctx.Connections.Span;
    for (int i = 0; i < conns.Length; i++) {
        ref readonly Connection c = ref conns[i];
        if (!topIds.Contains(c.TripId)) continue;
        if (!bounds.TryGetValue(c.TripId, out var b)) {
            bounds[c.TripId] = (c.DepartureTime, c.DepartureStopId, c.ArrivalTime, c.ArrivalStopId);
        } else {
            ushort fDep = b.FirstDep; uint fStop = b.FirstStop;
            ushort lArr = b.LastArr;  uint lStop = b.LastStop;
            if (c.DepartureTime < fDep) { fDep = c.DepartureTime; fStop = c.DepartureStopId; }
            if (c.ArrivalTime >= lArr)  { lArr = c.ArrivalTime;   lStop = c.ArrivalStopId; }
            bounds[c.TripId] = (fDep, fStop, lArr, lStop);
        }
    }

    var results = scored
        .Where(x => topIds.Contains(x.TripId) && bounds.ContainsKey(x.TripId))
        .OrderByDescending(x => x.Score)
        .ThenBy(x => bounds[x.TripId].FirstDep)
        .Select(x => {
            uint tid = x.TripId;
            TripMetadata tr = meta.GetTrip(tid);
            var b = bounds[tid];
            StopMetadata fs = meta.GetStop(b.FirstStop);
            StopMetadata ls = meta.GetStop(b.LastStop);
            LiveDelayReport? ld = liveStore.TryGet(dayStr, tid, ds.Code);
            var disr = isCz
                ? disruptionsSvc.GetForTrip(tr.RouteShortName, tr.ShortName, tr.AgencyName, tid)
                    .Select(d => new { id = d.Id, title = d.Title, description = d.Description, severity = d.Severity, source = d.Source, url = d.Url, isNad = d.IsNad, nadSections = d.NadSections is null ? null : d.NadSections.Select(ns => new { from = ns.From, to = ns.To }).ToList() })
                    .ToList()
                : [];
            return new {
                tripId               = (long)tid,
                date                 = dayStr,
                line                 = !string.IsNullOrEmpty(tr.RouteShortName) ? tr.RouteShortName : tr.ShortName,
                routeShortName       = tr.RouteShortName,
                shortName            = tr.ShortName,
                routeType            = tr.RouteType,
                headsign             = tr.Headsign,
                agencyName           = tr.AgencyName,
                wheelchairAccessible = tr.WheelchairAccessible,
                firstDepartureTime   = FormatMinutes(b.FirstDep),
                lastArrivalTime      = FormatMinutes(b.LastArr),
                durationMinutes      = Math.Max(0, b.LastArr - b.FirstDep),
                firstStop            = new { index = fs.Index, name = fs.Name, latitude = fs.Latitude, longitude = fs.Longitude, zoneId = fs.ZoneId, platformCode = fs.PlatformCode },
                lastStop             = new { index = ls.Index, name = ls.Name, latitude = ls.Latitude, longitude = ls.Longitude, zoneId = ls.ZoneId, platformCode = ls.PlatformCode },
                liveDelaySeconds     = ld?.DelaySeconds,
                liveDelayMinutes     = ld?.DelayMinutes,
                liveDelayStopName    = ld?.StopName,
                liveLatitude         = ld?.Latitude,
                liveLongitude        = ld?.Longitude,
                disruptions          = disr
            };
        })
        .ToList();

    return Results.Ok(new {
        query,
        date = dayStr,
        trips = results
    });
});

app.MapGet("/api/stops", (string? q, int? limit, string? country, CountryTimetableRegistry reg) => {
    if (string.IsNullOrWhiteSpace(q)) {
        return Results.Ok(Array.Empty<object>());
    }

    StopSearchIndex stopIndex = reg.Get(country).StopIndex;
    int max = Math.Clamp(limit ?? 10, 1, 30);
    List<StopSearchResult> matches = stopIndex.Search(q, max);
    return Results.Ok(matches.Select(s => new {
        index = s.Index,
        name = s.Name,
        gtfsId = s.GtfsId,
        latitude = s.Latitude,
        longitude = s.Longitude,
        zoneId = s.ZoneId,
        stopType = s.StopType,
        stopCount = s.StopCount
    }));
});

app.MapGet("/api/stops/nearby", (double lat, double lon, int? limit, string? country, CountryTimetableRegistry reg) => {
    CountryDataset ds = reg.Get(country);
    TimetableContext ctx = ds.Context;
    StopSearchIndex stopIndex = ds.StopIndex;
    if (ctx.Metadata is null) {
        return Results.Ok(Array.Empty<object>());
    }
    int max = Math.Clamp(limit ?? 8, 1, 20);
    StopMetadata[] allStops = ctx.Metadata.Stops;

    // Deduplicate by stop name, preferring parent/station stops and shortest distance
    Dictionary<string, (StopMetadata Stop, double Dist)> bestByName = new(StringComparer.OrdinalIgnoreCase);
    for (int i = 0; i < allStops.Length; i++) {
        ref readonly StopMetadata s = ref allStops[i];
        if (!s.IsParentStation && !string.IsNullOrEmpty(s.ParentGtfsId)) continue;
        if (s.Latitude == 0 && s.Longitude == 0) continue;
        if (string.IsNullOrWhiteSpace(s.Name)) continue;

        // Quick bounding-box prefilter (~30 km)
        if (Math.Abs(s.Latitude - lat) > 0.3 || Math.Abs(s.Longitude - lon) > 0.45) continue;

        double dist = HaversineMeters(lat, lon, s.Latitude, s.Longitude);
        if (bestByName.TryGetValue(s.Name, out var existing)) {
            bool sIsStation = s.IsParentStation || string.IsNullOrEmpty(s.ParentGtfsId);
            bool exIsStation = existing.Stop.IsParentStation || string.IsNullOrEmpty(existing.Stop.ParentGtfsId);
            // Prefer station stop if within 250m of platform, otherwise closer stop
            if (sIsStation && !exIsStation && dist <= existing.Dist + 250) {
                bestByName[s.Name] = (s, Math.Min(dist, existing.Dist));
            } else if (dist < existing.Dist && (sIsStation || !exIsStation)) {
                bestByName[s.Name] = (s, dist);
            }
        } else {
            bestByName[s.Name] = (s, dist);
        }
    }

    var ordered = bestByName.Values
        .OrderBy(x => x.Dist)
        .Take(max)
        .Select(x => new {
            index = x.Stop.Index,
            name = x.Stop.Name,
            gtfsId = x.Stop.GtfsId,
            latitude = x.Stop.Latitude,
            longitude = x.Stop.Longitude,
            zoneId = x.Stop.ZoneId,
            stopType = stopIndex.GetStopType(x.Stop.Index),
            distanceMeters = (int)Math.Round(x.Dist)
        })
        .ToList();

    return Results.Ok(ordered);
});

app.MapGet("/api/sz-board", async (
    string?               stop,
    SzStationBoardService szBoard,
    CancellationToken     ct
) => {
    if (string.IsNullOrWhiteSpace(stop)) return Results.Ok(Array.Empty<SzBoardEntry>());
    var list = await szBoard.GetDeparturesForStationAsync(stop, ct);
    return Results.Ok(list);
});

app.MapGet("/api/stops/{stopIndex:long}/departures", async (
    long                     stopIndex,
    DateTime?                time,
    int?                     limit,
    string?                  country,
    CountryTimetableRegistry reg,
    LiveDelayStore           liveDelays,
    DisruptionService        disruptionsSvc,
    SzStationBoardService    szBoard,
    CancellationToken        ct
) => {
    CountryDataset   ds   = reg.Get(country);
    TimetableContext ctx  = ds.Context;
    bool             isCz = ds.Code == "cz";
    MetadataContext? meta = ctx.Metadata;
    if (meta is null) return Results.Problem("MetadataContext is not loaded.");
    if (stopIndex < 0 || stopIndex >= meta.Stops.Length) return Results.NotFound();

    StopMetadata target = meta.GetStop((uint)stopIndex);
    int max = Math.Clamp(limit ?? 15, 1, 40);
    DateTime queryTime = time ?? GetPragueNow();
    int dayOffset = (queryTime.Date - new DateTime(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc).Date).Days;
    if (dayOffset is < 0 or >= 64) {
        return Results.Ok(new {
            stopIndex = target.Index,
            stopName = target.Name,
            zoneId = target.ZoneId,
            queryTime = queryTime.ToString("yyyy-MM-ddTHH:mm"),
            departures = Array.Empty<object>()
        });
    }

    // Gather all stop indices belonging to this station / stop name (all platforms)
    HashSet<uint> matchingStopIds = [ target.Index ];
    for (int i = 0; i < meta.Stops.Length; i++) {
        ref readonly StopMetadata s = ref meta.Stops[i];
        if (!string.IsNullOrEmpty(target.GtfsId) &&
            (string.Equals(s.ParentGtfsId, target.GtfsId, StringComparison.OrdinalIgnoreCase) ||
             (!string.IsNullOrEmpty(target.ParentGtfsId) &&
              string.Equals(s.ParentGtfsId, target.ParentGtfsId, StringComparison.OrdinalIgnoreCase)))) {
            matchingStopIds.Add(s.Index);
        } else if (!string.IsNullOrEmpty(target.Name) &&
                   string.Equals(s.Name, target.Name, StringComparison.OrdinalIgnoreCase)) {
            matchingStopIds.Add(s.Index);
        }
    }

    ReadOnlySpan<Connection> connections = ctx.Connections.Span;
    ReadOnlySpan<ulong> tripMasks = ctx.TripMasks.Span;
    int queryMinutes = queryTime.Hour * 60 + queryTime.Minute;

    var rawDeps = new List<(Connection Conn, string DateStr, int InMin, LiveDelayReport? Live)>(max);
    HashSet<(uint TripId, int Pass)> seenTrips = new();
    HashSet<uint> targetTripIds = new();

    for (int pass = 0; pass < 2 && rawDeps.Count < max; pass++) {
        int curDayOffset = dayOffset + pass;
        if (curDayOffset >= 64) break;
        ulong dayBit = 1UL << curDayOffset;
        int minuteOffset = pass * 1440;
        string depDateStr = queryTime.Date.AddDays(pass).ToString("yyyy-MM-dd");

        int searchMin = pass == 0 ? Math.Max(0, queryMinutes - 5) : 0;
        int startIdx = FindFirstConnectionIdx(connections, (ushort)searchMin);
        if (startIdx < 0) continue;

        for (int i = startIdx; i < connections.Length && rawDeps.Count < max; i++) {
            ref readonly Connection c = ref connections[i];
            if (!matchingStopIds.Contains(c.DepartureStopId)) continue;
            if (c.TripId >= tripMasks.Length || (tripMasks[(int)c.TripId] & dayBit) == 0) continue;
            if (!seenTrips.Add((c.TripId, pass))) continue;

            LiveDelayReport? live = liveDelays.TryGet(depDateStr, c.TripId, ds.Code);
            int liveDelayMin = live?.DelayMinutes ?? 0;
            int absDepMin = c.DepartureTime + minuteOffset;
            int effectiveDepMin = absDepMin + liveDelayMin;

            // Keep trips departing now or in the future (accounting for live delay)
            if (effectiveDepMin < queryMinutes) continue;

            int inMin = Math.Max(0, effectiveDepMin - queryMinutes);
            rawDeps.Add((c, depDateStr, inMin, live));
            targetTripIds.Add(c.TripId);
        }
    }

    // Single fast scan to find exact first & last stop of each matching trip
    Dictionary<uint, (uint FirstStopId, ushort FirstDepMin, uint LastStopId, ushort LastArrMin)> tripBounds = new(targetTripIds.Count);
    if (targetTripIds.Count > 0) {
        for (int i = 0; i < connections.Length; i++) {
            ref readonly Connection c = ref connections[i];
            if (!targetTripIds.Contains(c.TripId)) continue;
            if (!tripBounds.TryGetValue(c.TripId, out var b)) {
                tripBounds[c.TripId] = (c.DepartureStopId, c.DepartureTime, c.ArrivalStopId, c.ArrivalTime);
            } else {
                uint fs = b.FirstStopId; ushort fd = b.FirstDepMin;
                uint ls = b.LastStopId;  ushort la = b.LastArrMin;
                if (c.DepartureTime < fd) { fs = c.DepartureStopId; fd = c.DepartureTime; }
                if (c.ArrivalTime >= la)  { ls = c.ArrivalStopId;   la = c.ArrivalTime;   }
                tripBounds[c.TripId] = (fs, fd, ls, la);
            }
        }
    }

    // Enrich Czech rail departures with live Správa železnic platform / track assignments
    Dictionary<string, string> livePlatformsByTrain = new(StringComparer.OrdinalIgnoreCase);
    if (isCz && rawDeps.Any(r => { int rt = meta.GetTrip(r.Conn.TripId).RouteType; return rt == 2 || (rt >= 100 && rt <= 199); })) {
        try {
            var szEntries = await szBoard.GetDeparturesForStationAsync(target.Name, ct);
            foreach (var e in szEntries) {
                if (!string.IsNullOrEmpty(e.TrainDigits) && !string.IsNullOrWhiteSpace(e.PlatformTrack)) {
                    livePlatformsByTrain.TryAdd(e.TrainDigits, e.PlatformTrack);
                }
            }
        } catch { /* non-fatal */ }
    }

    List<object> departures = new(rawDeps.Count);
    foreach (var (c, depDateStr, inMin, live) in rawDeps) {
        TripMetadata tr = meta.GetTrip(c.TripId);
        StopMetadata depStop = meta.GetStop(c.DepartureStopId);
        string lineLabel = !string.IsNullOrEmpty(tr.RouteShortName) ? tr.RouteShortName : tr.ShortName;
        bool hasBounds = tripBounds.TryGetValue(c.TripId, out var bounds);
        StopMetadata firstStop = depStop;
        StopMetadata lastStop  = hasBounds ? meta.GetStop(bounds.LastStopId) : meta.GetStop(c.ArrivalStopId);
        ushort firstDepMin = c.DepartureTime;
        ushort lastArrMin  = hasBounds ? bounds.LastArrMin : c.ArrivalTime;

        string platformOut = depStop.PlatformCode;
        if (livePlatformsByTrain.Count > 0 && (tr.RouteType == 2 || (tr.RouteType >= 100 && tr.RouteType <= 199))) {
            var mDig = System.Text.RegularExpressions.Regex.Match($"{tr.ShortName} {tr.RouteShortName}", @"\b(\d{2,5})\b");
            if (mDig.Success && livePlatformsByTrain.TryGetValue(mDig.Groups[1].Value, out string? livePlat)) {
                platformOut = livePlat;
            }
        }

        departures.Add(new {
            tripId = c.TripId,
            date = depDateStr,
            line = lineLabel,
            routeShortName = tr.RouteShortName,
            shortName = tr.ShortName,
            routeType = tr.RouteType,
            headsign = tr.Headsign,
            agencyName = tr.AgencyName,
            platformCode = platformOut,
            departureStopIndex = depStop.Index,
            departureTime = FormatMinutes(c.DepartureTime),
            departureMinutes = c.DepartureTime,
            inMinutes = inMin,
            wheelchairAccessible = tr.WheelchairAccessible,
            attributes = tr.Attributes,
            liveDelaySeconds = live?.DelaySeconds,
            liveDelayMinutes = live?.DelayMinutes,
            liveDelayStopName = live?.StopName,
            liveLatitude = live?.Latitude,
            liveLongitude = live?.Longitude,
            firstDepartureTime = FormatMinutes(firstDepMin),
            lastArrivalTime = FormatMinutes(lastArrMin),
            durationMinutes = Math.Max(0, lastArrMin - firstDepMin),
            firstStop = new { index = firstStop.Index, name = firstStop.Name, latitude = firstStop.Latitude, longitude = firstStop.Longitude, zoneId = firstStop.ZoneId, platformCode = firstStop.PlatformCode },
            lastStop = new { index = lastStop.Index, name = lastStop.Name, latitude = lastStop.Latitude, longitude = lastStop.Longitude, zoneId = lastStop.ZoneId, platformCode = lastStop.PlatformCode },
            disruptions = isCz
                ? disruptionsSvc.GetForTrip(tr.RouteShortName, tr.ShortName, tr.AgencyName, tr.Index)
                    .Select(d => new { id = d.Id, title = d.Title, description = d.Description, severity = d.Severity, source = d.Source, url = d.Url, isNad = d.IsNad, nadSections = d.NadSections is null ? null : d.NadSections.Select(ns => new { from = ns.From, to = ns.To }).ToList() })
                    .ToList()
                : []
        });
    }

    return Results.Ok(new {
        stopIndex = target.Index,
        stopName = target.Name,
        zoneId = target.ZoneId,
        queryTime = queryTime.ToString("yyyy-MM-ddTHH:mm"),
        departures
    });
});

app.MapGet("/api/iredo-tariff", async (
    string?           fromZone,
    string?           toZone,
    string?           visitedZones,
    int?              durationMin,
    bool?             refresh,
    IredoTariffClient iredo,
    CancellationToken ct
) => {
    if (string.IsNullOrWhiteSpace(fromZone) || string.IsNullOrWhiteSpace(toZone)) {
        return Results.BadRequest(new { error = "fromZone and toZone are required." });
    }

    bool forceRefresh = refresh ?? false;
    string fz = fromZone.Trim();
    string tz = toZone.Trim();
    if (!string.IsNullOrWhiteSpace(visitedZones)) {
        List<string> zList = CompressConsecutiveZones(
            visitedZones.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries));
        var (primary, tickets, splitZone) = await ResolveIredoByZonesAsync(fz, tz, zList, durationMin ?? 0, iredo, ct, forceRefresh);
        if (primary is null) return Results.NotFound();
        return Results.Ok(new {
            fromZoneCode = primary.FromZoneCode,
            fromZoneName = primary.FromZoneName,
            toZoneCode = primary.ToZoneCode,
            toZoneName = primary.ToZoneName,
            tariffUnits = primary.TariffUnits,
            fares = primary.Fares,
            overzones = primary.Overzones,
            fromOredoZoneId = primary.FromOredoZoneId,
            toOredoZoneId = primary.ToOredoZoneId,
            tickets,
            splitStop = splitZone
        });
    }

    IredoTariffResult? tariff = await iredo.GetTariffByZoneCodesAsync(fz, tz, ct, forceRefresh);
    return tariff is null ? Results.NotFound() : Results.Ok(tariff);
});

app.MapGet("/api/iredo-zones", async (
    string?           overzones,
    int?              fromId,
    int?              toId,
    string?           endpointIds,
    IredoTariffClient iredo,
    CancellationToken ct
) => {
    IReadOnlyList<IredoZonePolygon> zones = await iredo.GetZonePolygonsAsync(overzones, fromId, toId, endpointIds, ct);
    return Results.Ok(new {
        zones = zones.Select(z => new {
            id = z.Id,
            name = z.Name,
            allowed = z.Allowed,
            isEndpoint = z.IsEndpoint,
            polygon = z.Polygon.Select(p => new[] { p.Lat, p.Lon })
        })
    });
});

app.MapGet("/api/pid-zones", (string? zones, TimetableContext ctx) => {
    if (ctx.Metadata is null) return Results.Problem("MetadataContext is not loaded.");

    HashSet<string>? active = string.IsNullOrWhiteSpace(zones)
        ? null
        : zones.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
               .ToHashSet(StringComparer.OrdinalIgnoreCase);

    IReadOnlyList<PidZonePolygon> polygons = PidTariffCalculator.GetPidZonePolygons(ctx.Metadata, active);
    return Results.Ok(new {
        zones = polygons.Select(z => new {
            zone = z.Zone,
            isActive = z.IsActive,
            polygon = z.Polygon.Select(p => new[] { p.Lat, p.Lon }),
            hole = z.Hole?.Select(p => new[] { p.Lat, p.Lon })
        })
    });
});

app.MapGet("/api/idsjmk-zones", (string? zones, TimetableContext ctx) => {
    if (ctx.Metadata is null) return Results.Problem("MetadataContext is not loaded.");

    HashSet<string>? active = string.IsNullOrWhiteSpace(zones)
        ? null
        : zones.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
               .ToHashSet(StringComparer.OrdinalIgnoreCase);

    IReadOnlyList<IdsJmkZonePolygon> polygons = IdsJmkTariffCalculator.GetZonePolygons(ctx.Metadata, active);
    return Results.Ok(new {
        zones = polygons.Select(z => new {
            zone = z.Zone,
            isActive = z.IsActive,
            polygon = z.Polygon.Select(p => new[] { p.Lat, p.Lon })
        })
    });
});

app.MapGet("/api/idol-tariff", async (
    string?           fromZone,
    string?           toZone,
    IdolTariffClient  idol,
    CancellationToken ct
) => {
    if (string.IsNullOrWhiteSpace(fromZone) || string.IsNullOrWhiteSpace(toZone)) {
        return Results.BadRequest(new { error = "fromZone and toZone are required." });
    }

    IdolTariffResult? tariff = await idol.GetTariffByZoneCodesAsync(fromZone.Trim(), toZone.Trim(), ct);
    return tariff is null ? Results.NotFound() : Results.Ok(tariff);
});

app.MapGet("/api/regiojet-tariff", async (
    uint                 from,
    uint                 to,
    string?              date,
    string?              time,
    string?              tariff,
    TimetableContext     ctx,
    RegioJetTariffClient rj,
    CancellationToken    ct
) => {
    if (ctx.Metadata is null || string.IsNullOrWhiteSpace(date) || string.IsNullOrWhiteSpace(time)) {
        return Results.BadRequest();
    }

    StopMetadata fromStop = ctx.Metadata.GetStop(from);
    StopMetadata toStop   = ctx.Metadata.GetStop(to);
    RegioJetTariffResult? res = await rj.GetTariffAsync(fromStop, toStop, date, time, tariff, ct);
    return res is null ? Results.NotFound() : Results.Ok(res);
});

app.MapGet("/api/idol-zones", (string? zones, TimetableContext ctx) => {
    if (ctx.Metadata is null) return Results.Problem("MetadataContext is not loaded.");

    HashSet<string>? active = string.IsNullOrWhiteSpace(zones)
        ? null
        : zones.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
               .ToHashSet(StringComparer.OrdinalIgnoreCase);

    IReadOnlyList<IdolZonePolygon> polygons = IdolTariffClient.GetZonePolygons(ctx.Metadata, active);
    return Results.Ok(new {
        zones = polygons.Select(z => new {
            zone = z.Zone,
            isActive = z.IsActive,
            polygon = z.Polygon.Select(p => new[] { p.Lat, p.Lon })
        })
    });
});

app.MapGet("/api/metro-lines", (string? country, CountryTimetableRegistry reg) => {
    CountryDataset ds = reg.Get(country);
    IReadOnlyList<MetroLineGeometry> lines = PidTariffCalculator.GetMetroLinesForCountry(ds.Context, ds.Code);
    return Results.Ok(new {
        lines = lines.Select(l => new {
            line = l.Line,
            color = l.Color,
            stations = l.Stations.Select(s => new { name = s.Name, lat = s.Lat, lon = s.Lon })
        })
    });
});

ConcurrentDictionary<string, WalkRouteResult> walkRouteCache = new();

app.MapGet("/api/walk-route", async (
    double              fromLat,
    double              fromLon,
    double              toLat,
    double              toLon,
    string?             profile,
    IHttpClientFactory  httpFactory,
    CancellationToken   ct
) => {
    bool isBike = string.Equals(profile, "bike", StringComparison.OrdinalIgnoreCase);
    string profKey = isBike ? "bike" : "foot";
    string key = $"{profKey}:{fromLat:F4},{fromLon:F4}->{toLat:F4},{toLon:F4}";
    if (walkRouteCache.TryGetValue(key, out WalkRouteResult? cached)) {
        return Results.Ok(cached);
    }

    double fallbackDist = HaversineMeters(fromLat, fromLon, toLat, toLon);
    double fallbackSpeedMps = isBike ? 4.3 : 1.25; // ~15.5 km/h bike vs ~4.5 km/h walk
    double fallbackSec  = fallbackDist / fallbackSpeedMps;
    WalkRouteResult fallback = new(
        DistanceMeters:  (int)Math.Round(fallbackDist),
        DurationSeconds: (int)Math.Round(fallbackSec),
        DurationMinutes: Math.Max(1, (int)Math.Ceiling(fallbackSec / 60.0) + (isBike ? 2 : 0)),
        IsMapRouted:     false,
        Coordinates:     [ [ fromLat, fromLon ], [ toLat, toLon ] ]
    );

    if (fallbackDist < 20) {
        return Results.Ok(fallback);
    }

    try {
        HttpClient http = httpFactory.CreateClient("RealtimeFeeds");
        string osrmBase = isBike
            ? "https://routing.openstreetmap.de/routed-bike/route/v1/driving"
            : "https://routing.openstreetmap.de/routed-foot/route/v1/foot";
        string url = string.Create(
            System.Globalization.CultureInfo.InvariantCulture,
            $"{osrmBase}/{fromLon:F6},{fromLat:F6};{toLon:F6},{toLat:F6}?overview=simplified&geometries=geojson");

        using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
        cts.CancelAfter(TimeSpan.FromSeconds(5));
        using HttpRequestMessage req = new(HttpMethod.Get, url);
        req.Headers.UserAgent.ParseAdd("OpenTransit/1.8 (+https://transit.open-blue.eu)");
        using HttpResponseMessage resp = await http.SendAsync(req, cts.Token);
        if (!resp.IsSuccessStatusCode) {
            return Results.Ok(fallback);
        }

        string json = await resp.Content.ReadAsStringAsync(cts.Token);
        using var doc = System.Text.Json.JsonDocument.Parse(json);
        if (!doc.RootElement.TryGetProperty("routes", out var routes) || routes.GetArrayLength() == 0) {
            return Results.Ok(fallback);
        }

        var route = routes[0];
        double distM = route.TryGetProperty("distance", out var dProp) ? dProp.GetDouble() : fallbackDist;
        double durS  = route.TryGetProperty("duration", out var tProp) ? tProp.GetDouble() : (distM / 1.25);

        List<double[]> coords = [];
        if (route.TryGetProperty("geometry", out var geom) &&
            geom.TryGetProperty("coordinates", out var arr)) {
            foreach (var pt in arr.EnumerateArray()) {
                if (pt.GetArrayLength() >= 2) {
                    // GeoJSON is [lon, lat]; Leaflet / Android expect [lat, lon]
                    coords.Add([ pt[1].GetDouble(), pt[0].GetDouble() ]);
                }
            }
        }
        if (coords.Count < 2) {
            coords = [ [ fromLat, fromLon ], [ toLat, toLon ] ];
        }

        WalkRouteResult result = new(
            DistanceMeters:  (int)Math.Round(distM),
            DurationSeconds: (int)Math.Round(durS),
            DurationMinutes: isBike
                ? Math.Max(2, (int)Math.Ceiling(durS / 60.0) + 2)
                : Math.Max(1, (int)Math.Ceiling(distM / 75.0)),
            IsMapRouted:     true,
            Coordinates:     coords
        );

        if (walkRouteCache.Count > 10_000) walkRouteCache.Clear();
        walkRouteCache[key] = result;
        return Results.Ok(result);
    } catch {
        return Results.Ok(fallback);
    }
});

app.MapGet("/api/geocode", async (
    string?                  q,
    double?                  lat,
    double?                  lon,
    string?                  country,
    CountryTimetableRegistry reg,
    NavigationService        navSvc,
    CancellationToken        ct
) => {
    if (string.IsNullOrWhiteSpace(q)) return Results.Ok(Array.Empty<NavPlaceResult>());
    CountryDataset ds = reg.Get(country);
    var results = await navSvc.SearchPlacesAsync(q, lat, lon, ds.StopIndex, ct);
    return Results.Ok(results);
});

app.MapGet("/api/public-toilets", async (
    double               lat,
    double               lon,
    int?                 radius,
    NavigationService    navSvc,
    CommunityToiletStore communityToilets,
    CancellationToken    ct
) => {
    if (lat == 0 && lon == 0) return Results.BadRequest(new { error = "lat and lon required" });
    int r = Math.Clamp(radius ?? 1500, 200, 5000);
    var osmItems = await navSvc.GetPublicToiletsAsync(lat, lon, r, ct);
    var commItems = communityToilets.GetNearby(lat, lon, r);
    // Merge: keep all community toilets + OSM toilets that are >20m away from a community entry
    List<PublicToiletItem> merged = [.. commItems];
    foreach (var o in osmItems) {
        if (!commItems.Any(c => SharedMobilityService.FastMeters(c.Lat, c.Lon, o.Lat, o.Lon) < 20.0)) {
            merged.Add(o);
        }
    }
    return Results.Ok(merged.OrderBy(t => t.DistanceMeters).ToList());
});

app.MapPost("/api/public-toilets", async (
    HttpRequest          req,
    CommunityToiletStore communityToilets
) => {
    string clientId = req.Headers["X-Client-Id"].FirstOrDefault() ?? "anon";
    using var doc = await System.Text.Json.JsonDocument.ParseAsync(req.Body);
    var root = doc.RootElement;
    double lat = root.TryGetProperty("lat", out var la) ? la.GetDouble() : 0;
    double lon = root.TryGetProperty("lon", out var lo) ? lo.GetDouble() : 0;
    if (lat == 0 && lon == 0) return Results.BadRequest(new { error = "lat and lon required" });
    string name = root.TryGetProperty("name", out var nEl) ? (nEl.GetString() ?? "Veřejné WC") : "Veřejné WC";
    string? fee = root.TryGetProperty("fee", out var fEl) && fEl.ValueKind == System.Text.Json.JsonValueKind.String ? fEl.GetString() : null;
    string? charge = root.TryGetProperty("charge", out var cEl) && cEl.ValueKind == System.Text.Json.JsonValueKind.String ? cEl.GetString() : null;
    string? wheelchair = root.TryGetProperty("wheelchair", out var wEl) && wEl.ValueKind == System.Text.Json.JsonValueKind.String ? wEl.GetString() : null;
    string? hours = root.TryGetProperty("openingHours", out var hEl) && hEl.ValueKind == System.Text.Json.JsonValueKind.String ? hEl.GetString() : null;
    bool changing = root.TryGetProperty("changingTable", out var ctEl) && ctEl.ValueKind == System.Text.Json.JsonValueKind.True;
    string? note = root.TryGetProperty("note", out var ntEl) && ntEl.ValueKind == System.Text.Json.JsonValueKind.String ? ntEl.GetString() : null;

    var item = communityToilets.Add(name, lat, lon, fee, charge, wheelchair, hours, changing, note, clientId);
    return Results.Ok(item);
});

app.MapPost("/api/public-toilets/{id}/vote", async (
    string               id,
    HttpRequest          req,
    CommunityToiletStore communityToilets
) => {
    string clientId = req.Headers["X-Client-Id"].FirstOrDefault() ?? "anon";
    using var doc = await System.Text.Json.JsonDocument.ParseAsync(req.Body);
    string action = doc.RootElement.TryGetProperty("action", out var aEl) ? (aEl.GetString() ?? "confirm") : "confirm";
    var (item, hidden) = communityToilets.Vote(id, action, clientId);
    if (item is null && !hidden) return Results.NotFound(new { error = "Not found" });
    return Results.Ok(new { item, hidden });
});

app.MapGet("/api/openwc/guess", async (
    double               lat,
    double               lon,
    int?                 radius,
    bool?                nouzovka,
    NavigationService    navSvc,
    CommunityToiletStore communityToilets,
    CancellationToken    ct
) => {
    if (lat == 0 && lon == 0) return Results.BadRequest(new { error = "lat and lon required" });
    int r = Math.Clamp(radius ?? 1500, 200, 3500);
    bool incNouzovka = nouzovka ?? false;
    // Single combined Overpass request (real WCs + smart guesses + optional Nouzovka houses)
    var osmAndGuessed = await navSvc.GetGuessedToiletsAsync(lat, lon, r, incNouzovka, ct);

    var commItems = communityToilets.GetNearby(lat, lon, r);
    List<PublicToiletItem> merged = [.. commItems];
    foreach (var g in osmAndGuessed) {
        if (!merged.Any(c => SharedMobilityService.FastMeters(c.Lat, c.Lon, g.Lat, g.Lon) < 18.0))
            merged.Add(g);
    }
    return Results.Ok(merged.OrderBy(t => t.DistanceMeters).ToList());
});

app.MapPost("/api/live-share", async (
    HttpRequest    req,
    LiveShareStore store
) => {
    using var doc = await System.Text.Json.JsonDocument.ParseAsync(req.Body);
    var r = doc.RootElement;
    string country = r.TryGetProperty("country", out var co) ? (co.GetString() ?? "cz") : "cz";
    long tripId = r.TryGetProperty("tripId", out var tid) ? tid.GetInt64() : -1;
    string date = r.TryGetProperty("date", out var dt) ? (dt.GetString() ?? GetPragueNow().ToString("yyyy-MM-dd")) : GetPragueNow().ToString("yyyy-MM-dd");
    string line = r.TryGetProperty("line", out var ln) ? (ln.GetString() ?? "Spoj") : "Spoj";
    string headsign = r.TryGetProperty("headsign", out var hs) ? (hs.GetString() ?? "") : "";
    string fromStop = r.TryGetProperty("fromStop", out var fs) ? (fs.GetString() ?? "") : "";
    string toStop = r.TryGetProperty("toStop", out var ts) ? (ts.GetString() ?? "") : "";
    string depTime = r.TryGetProperty("departureTime", out var dp) ? (dp.GetString() ?? "") : "";
    string arrTime = r.TryGetProperty("arrivalTime", out var ar) ? (ar.GetString() ?? "") : "";

    var rec = store.Create(country, tripId, date, line, headsign, fromStop, toStop, depTime, arrTime);
    return Results.Ok(new {
        code = rec.Code,
        url = $"https://transit.open-blue.eu/live/{rec.Code}",
        expiresAtUtc = rec.ExpiresAtUtc
    });
});

app.MapGet("/api/live-share/{code}", (
    string                   code,
    LiveShareStore           store,
    LiveDelayStore           liveDelays,
    CountryTimetableRegistry reg
) => {
    var rec = store.Get(code);
    if (rec is null) return Results.NotFound(new { error = "Sdílený spoj vypršel nebo neexistuje." });

    LiveDelayReport? live = rec.TripId >= 0 ? liveDelays.TryGet(rec.Date, (uint)rec.TripId, rec.Country) : null;
    int delayMin = live?.DelayMinutes ?? 0;
    string eta = rec.ArrivalTime;
    if (delayMin != 0 && rec.ArrivalTime.Contains(':')) {
        var parts = rec.ArrivalTime.Split(':');
        if (parts.Length >= 2 && int.TryParse(parts[0], out int hh) && int.TryParse(parts[1], out int mm)) {
            int tot = ((hh * 60 + mm + delayMin) % 1440 + 1440) % 1440;
            eta = $"{tot / 60:D2}:{tot % 60:D2}";
        }
    }

    return Results.Ok(new {
        code = rec.Code,
        line = rec.Line,
        headsign = rec.Headsign,
        fromStop = rec.FromStop,
        toStop = rec.ToStop,
        departureTime = rec.DepartureTime,
        arrivalTime = rec.ArrivalTime,
        estimatedArrivalTime = eta,
        liveDelayMinutes = live?.DelayMinutes,
        liveDelayStopName = live?.StopName,
        liveLatitude = live?.Latitude,
        liveLongitude = live?.Longitude,
        updatedAtUtc = DateTime.UtcNow
    });
});

app.MapGet("/live/{code}", (string code) => {
    string safeCode = System.Text.RegularExpressions.Regex.Replace(code, @"[^a-zA-Z0-9_-]", "");
    string html = $$"""
<!DOCTYPE html>
<html lang="cs">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>OpenTransit | Živý příjezd</title>
  <style>
    :root { color-scheme: dark; }
    body { margin:0; font-family: system-ui, -apple-system, sans-serif; background:#0F0F11; color:#F3F3F5; display:flex; align-items:center; justify-content:center; min-height:100vh; padding:18px; box-sizing:border-box; }
    .card { width:100%; max-width:440px; background:#161619; border:1px solid #2A2A31; border-radius:18px; padding:22px; box-shadow:0 20px 50px rgba(0,0,0,.45); }
    .brand { display:flex; align-items:center; justify-content:space-between; margin-bottom:18px; font-size:13px; color:#A9A9B3; }
    .live-dot { display:inline-flex; align-items:center; gap:6px; color:#34D399; font-weight:700; }
    .dot { width:8px; height:8px; border-radius:50%; background:#00FF66; box-shadow:0 0 8px #00FF66; }
    .line { display:inline-block; background:#0044FF; color:#fff; font-weight:800; font-size:18px; padding:6px 14px; border-radius:10px; margin-bottom:12px; }
    .route { font-size:17px; font-weight:700; margin-bottom:16px; line-height:1.35; }
    .eta-box { background:#1F1F24; border:1px solid #32323B; border-radius:14px; padding:16px; display:flex; align-items:center; justify-content:space-between; margin-bottom:14px; }
    .eta-label { font-size:12px; color:#A9A9B3; margin-bottom:4px; }
    .eta-time { font-size:32px; font-weight:900; letter-spacing:-0.02em; }
    .badge { padding:6px 10px; border-radius:9px; font-size:13px; font-weight:800; }
    .ok { background:#0E2A22; color:#34D399; border:1px solid #10B981; }
    .warn { background:#3B240C; color:#FBBF24; border:1px solid #F59E0B; }
    .late { background:#3F1219; color:#FCA5A5; border:1px solid #EF4444; }
    .meta { font-size:12.5px; color:#A9A9B3; line-height:1.5; }
    .foot { margin-top:16px; padding-top:12px; border-top:1px solid #2A2A31; font-size:11.5px; color:#7C7C87; display:flex; justify-content:space-between; }
    a { color:#5C8DFF; text-decoration:none; font-weight:600; }
  </style>
</head>
<body>
  <div class="card" id="card">
    <div class="brand">
      <span><strong>OpenTransit</strong> | Jedu za tebou</span>
      <span class="live-dot"><span class="dot"></span>ŽIVĚ</span>
    </div>
    <div id="content">Načítám živou polohu a příjezd…</div>
    <div class="foot">
      <span id="upd">Automatická aktualizace každých 15 s</span>
      <a href="https://transit.open-blue.eu">OpenTransit</a>
    </div>
  </div>
  <script>
    const code = "{{safeCode}}";
    async function load() {
      try {
        const r = await fetch("/api/live-share/" + encodeURIComponent(code));
        if (!r.ok) {
          document.getElementById("content").innerHTML = "<p>Tento sdílený odkaz už vypršel nebo neexistuje.</p>";
          return;
        }
        const d = await r.json();
        const del = d.liveDelayMinutes;
        let badgeCls = "ok", badgeTxt = "Včas";
        if (del !== null && del !== undefined) {
          if (del >= 5) { badgeCls = "late"; badgeTxt = "+" + del + " min"; }
          else if (del >= 1) { badgeCls = "warn"; badgeTxt = "+" + del + " min"; }
          else if (del < 0) { badgeCls = "ok"; badgeTxt = del + " min"; }
        } else {
          badgeTxt = "Dle JŘ";
        }
        const pos = d.liveDelayStopName ? ("Aktuálně u: <strong>" + d.liveDelayStopName + "</strong><br/>") : "";
        document.getElementById("content").innerHTML = `
          <div class="line">${d.line}</div>
          <div class="route">${d.fromStop} → ${d.toStop}</div>
          <div class="eta-box">
            <div>
              <div class="eta-label">Očekávaný příjezd (plán ${d.arrivalTime})</div>
              <div class="eta-time">${d.estimatedArrivalTime || d.arrivalTime}</div>
            </div>
            <div class="badge ${badgeCls}">${badgeTxt}</div>
          </div>
          <div class="meta">
            ${pos}Odjezd ze zastávky ${d.fromStop} v <strong>${d.departureTime}</strong>${d.headsign ? " (směr " + d.headsign + ")" : ""}.
          </div>`;
        document.getElementById("upd").textContent = "Aktualizováno " + new Date().toLocaleTimeString("cs-CZ", {hour:"2-digit",minute:"2-digit",second:"2-digit"});
      } catch {
        document.getElementById("upd").textContent = "Chyba připojení, zkouším znovu…";
      }
    }
    load();
    setInterval(load, 15000);
  </script>
</body>
</html>
""";
    return Results.Content(html, "text/html; charset=utf-8");
});

app.MapGet("/api/last-trip-home", (
    double?                  fromLat,
    double?                  fromLon,
    uint?                    fromStop,
    uint                     toStop,
    string?                  country,
    CountryTimetableRegistry reg
) => {
    CountryDataset ds = reg.Get(country);
    TimetableContext ctx = ds.Context;
    MetadataContext? meta = ctx.Metadata;
    if (meta is null) return Results.Problem("MetadataContext is not loaded.");

    IReadOnlyList<uint> toStopIds = ds.StopIndex.ResolveStopIds(toStop);
    if (toStopIds.Count == 0) return Results.NotFound(new { error = "Cílová zastávka Domov nebyla nalezena." });

    List<uint> fromStopIds = [];
    int walkMetersToStart = 0;
    if (fromStop.HasValue) {
        fromStopIds.AddRange(ds.StopIndex.ResolveStopIds(fromStop.Value));
    } else if (fromLat.HasValue && fromLon.HasValue && (fromLat.Value != 0 || fromLon.Value != 0)) {
        double lat = fromLat.Value, lon = fromLon.Value;
        double latSpan = 1500.0 / 111_320.0;
        double lonSpan = 1500.0 / (111_320.0 * Math.Cos(lat * Math.PI / 180.0));
        var nearby = meta.Stops
            .Where(s => (s.Latitude != 0 || s.Longitude != 0) && Math.Abs(s.Latitude - lat) <= latSpan && Math.Abs(s.Longitude - lon) <= lonSpan)
            .Select(s => (Stop: s, Dist: SharedMobilityService.FastMeters(lat, lon, s.Latitude, s.Longitude)))
            .Where(x => x.Dist <= 1500.0)
            .OrderBy(x => x.Dist)
            .Take(16)
            .ToList();
        if (nearby.Count > 0) {
            walkMetersToStart = (int)Math.Round(nearby[0].Dist);
            fromStopIds.AddRange(nearby.Select(x => x.Stop.Index));
        }
    }
    if (fromStopIds.Count == 0) return Results.NotFound(new { error = "V okolí 1,5 km není žádná zastávka." });

    DateTime now = GetPragueNow();
    // Search forward until 02:30 next morning to find the LAST departure home
    DateTime cutoff = now.Hour < 3 ? now.Date.AddHours(3) : now.Date.AddDays(1).AddHours(2).AddMinutes(30);
    DateTime cursor = now;
    var options = new OpenTransit.Core.RouteOptions(MaxWalkMinutes: 15, MinTransferMinutes: 2, MaxTransfers: 4);

    List<JourneyLeg>? lastValid = null;
    for (int step = 0; step < 30 && cursor < cutoff; step++) {
        var legs = ds.Router.FindEarliestArrival(fromStopIds, toStopIds, cursor, options);
        if (legs is null || legs.Count == 0) break;
        var transitLegs = legs.Where(l => !l.IsTransfer).ToList();
        if (transitLegs.Count == 0) break;

        DateTime depDt = cursor.Date.AddMinutes(transitLegs[0].DepartureTime);
        if (depDt > cutoff) break;

        lastValid = transitLegs;
        // Jump cursor forward (at least +20 min or after this departure) so we scan the whole evening fast
        DateTime nextCursor = depDt.AddMinutes(20);
        if (nextCursor <= cursor) nextCursor = cursor.AddMinutes(25);
        cursor = nextCursor;
    }

    if (lastValid is null) return Results.NotFound(new { error = "Do 02:30 už bohužel nejede žádný spoj domů." });

    // Refine right after lastValid's departure (+1 min steps up to +25 min) so we catch the EXACT last departure!
    DateTime refineBase = now.Hour < 3 ? now.Date : now.Date;
    DateTime refineCursor = refineBase.AddMinutes(lastValid[0].DepartureTime + 1);
    for (int rStep = 0; rStep < 12 && refineCursor < cutoff; rStep++) {
        var legs = ds.Router.FindEarliestArrival(fromStopIds, toStopIds, refineCursor, options);
        if (legs is null || legs.Count == 0) break;
        var tl = legs.Where(l => !l.IsTransfer).ToList();
        if (tl.Count == 0) break;
        DateTime depDt = refineCursor.Date.AddMinutes(tl[0].DepartureTime);
        if (depDt > cutoff) break;
        lastValid = tl;
        refineCursor = depDt.AddMinutes(1);
    }

    StopMetadata boardStop = meta.GetStop(lastValid[0].DepartureStopId);
    StopMetadata destStop  = meta.GetStop(lastValid[^1].ArrivalStopId);
    if (fromLat.HasValue && fromLon.HasValue && (boardStop.Latitude != 0 || boardStop.Longitude != 0)) {
        walkMetersToStart = (int)Math.Round(SharedMobilityService.FastMeters(fromLat.Value, fromLon.Value, boardStop.Latitude, boardStop.Longitude));
    }
    int walkMin = Math.Max(1, (int)Math.Ceiling(walkMetersToStart / 75.0));
    int depMin = lastValid[0].DepartureTime;
    int arrMin = lastValid[^1].ArrivalTime;
    int leaveMin = ((depMin - walkMin - 3) % 1440 + 1440) % 1440;

    List<string> lines = lastValid.Select(l => {
        TripMetadata tm = meta.GetTrip(l.TripId);
        return !string.IsNullOrWhiteSpace(tm.RouteShortName) ? tm.RouteShortName : tm.ShortName;
    }).Where(s => !string.IsNullOrWhiteSpace(s)).ToList();

    return Results.Ok(new {
        boardingStop = boardStop.Name,
        destinationStop = destStop.Name,
        departureTime = FormatMinutes((ushort)depMin),
        arrivalTime = FormatMinutes((ushort)arrMin),
        leaveByTime = FormatMinutes((ushort)leaveMin),
        walkMeters = walkMetersToStart,
        walkMinutes = walkMin,
        durationMinutes = Math.Max(1, arrMin - depMin),
        transfers = Math.Max(0, lastValid.Count - 1),
        lines
    });
});

app.MapGet("/api/navigate/plan", async (
    double                   fromLat,
    double                   fromLon,
    double                   toLat,
    double                   toLon,
    string?                  mode,
    string?                  country,
    bool?                    includeBikes,
    string?                  lang,
    CountryTimetableRegistry reg,
    SharedMobilityService    mobility,
    NavigationService        navSvc,
    CancellationToken        ct
) => {
    if ((fromLat == 0 && fromLon == 0) || (toLat == 0 && toLon == 0)) {
        return Results.BadRequest(new { error = "fromLat, fromLon, toLat, toLon are required" });
    }
    CountryDataset ds = reg.Get(country);
    DateTime nowLocal = GetPragueNow();
    var plan = await navSvc.PlanDoorToDoorAsync(
        fromLat, fromLon, toLat, toLon,
        mode ?? "transit",
        includeBikes ?? true,
        lang ?? "cs",
        nowLocal,
        ds,
        mobility,
        ct);
    if (plan is null) {
        // If transit found no nearby stop / connection, return 404 so client can show walk/bike
        return Results.NotFound(new { error = "No route found for selected mode" });
    }
    return Results.Ok(plan);
});

app.MapGet("/api/trips/{tripId:long}/passthrough-stops", (long tripId, string? country, CountryTimetableRegistry reg) => {
    CountryDataset dataset = reg.Get(country);
    TimetableContext ctx = dataset.Context;
    MetadataContext? meta = ctx.Metadata;
    if (meta is null || tripId < 0 || tripId >= ctx.Header.TripCount) {
        return Results.NotFound();
    }

    uint targetTripId = (uint)tripId;
    TripMetadata trMeta = meta.GetTrip(targetTripId);
    bool isRail = trMeta.RouteType == 2 || (trMeta.RouteType >= 100 && trMeta.RouteType <= 199);
    double maxPerpM = isRail ? 350.0 : 200.0;

    // 1. Collect scheduled stops of this trip in order
    List<(uint StopId, ushort TimeMin, StopMetadata Meta)> sched = [];
    ReadOnlySpan<Connection> conns = ctx.Connections.Span;
    for (int i = 0; i < conns.Length; i++) {
        if (conns[i].TripId != targetTripId) continue;
        if (sched.Count == 0) {
            StopMetadata s0 = meta.GetStop(conns[i].DepartureStopId);
            sched.Add((conns[i].DepartureStopId, conns[i].DepartureTime, s0));
        }
        StopMetadata s1 = meta.GetStop(conns[i].ArrivalStopId);
        sched.Add((conns[i].ArrivalStopId, conns[i].ArrivalTime, s1));
    }
    if (sched.Count < 2) return Results.Ok(Array.Empty<object>());

    HashSet<string> schedNames = new(sched.Select(s => s.Meta.Name), StringComparer.OrdinalIgnoreCase);
    List<object> anchors = [];

    // 2. For each scheduled segment A -> B, find intermediate stops along the corridor and compute virtual pass-through time
    for (int segIdx = 0; segIdx < sched.Count - 1; segIdx++) {
        var a = sched[segIdx];
        var b = sched[segIdx + 1];
        if ((a.Meta.Latitude == 0 && a.Meta.Longitude == 0) || (b.Meta.Latitude == 0 && b.Meta.Longitude == 0)) continue;
        int durMin = b.TimeMin - a.TimeMin;
        if (durMin < 2) continue;

        double segLenM = SharedMobilityService.FastMeters(a.Meta.Latitude, a.Meta.Longitude, b.Meta.Latitude, b.Meta.Longitude);
        if (segLenM < 500.0) continue;

        double minLat = Math.Min(a.Meta.Latitude, b.Meta.Latitude) - (maxPerpM / 111_320.0);
        double maxLat = Math.Max(a.Meta.Latitude, b.Meta.Latitude) + (maxPerpM / 111_320.0);
        double cosLat = Math.Cos((a.Meta.Latitude + b.Meta.Latitude) * 0.5 * Math.PI / 180.0);
        double lonPad = maxPerpM / (111_320.0 * Math.Max(0.2, cosLat));
        double minLon = Math.Min(a.Meta.Longitude, b.Meta.Longitude) - lonPad;
        double maxLon = Math.Max(a.Meta.Longitude, b.Meta.Longitude) + lonPad;

        double bx = (b.Meta.Longitude - a.Meta.Longitude) * 111_320.0 * cosLat;
        double by = (b.Meta.Latitude - a.Meta.Latitude) * 111_320.0;
        double segLenSq = bx * bx + by * by;
        if (segLenSq < 1.0) continue;

        List<(StopMetadata Stop, double T, double Perp)> candidates = [];
        foreach (StopMetadata st in meta.Stops) {
            if (st.Latitude < minLat || st.Latitude > maxLat || st.Longitude < minLon || st.Longitude > maxLon) continue;
            if (schedNames.Contains(st.Name)) continue;

            double px = (st.Longitude - a.Meta.Longitude) * 111_320.0 * cosLat;
            double py = (st.Latitude - a.Meta.Latitude) * 111_320.0;
            double t = (px * bx + py * by) / segLenSq;
            if (t < 0.08 || t > 0.92) continue;

            double cx = t * bx;
            double cy = t * by;
            double perp = Math.Sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy));
            if (perp <= maxPerpM) {
                candidates.Add((st, t, perp));
            }
        }

        // Deduplicate platforms of the same passed stop (keep closest to segment centerline) and sort along segment
        HashSet<string> seenSegNames = new(StringComparer.OrdinalIgnoreCase);
        var ordered = candidates.OrderBy(c => c.Perp).Where(c => seenSegNames.Add(c.Stop.Name)).OrderBy(c => c.T).ToList();
        double lastAddedT = -1.0;
        foreach (var cand in ordered) {
            if (lastAddedT >= 0 && (cand.T - lastAddedT) * segLenM < 250.0) continue;
            lastAddedT = cand.T;
            double virtualSecFromMidnight = (a.TimeMin * 60.0) + cand.T * (durMin * 60.0);
            anchors.Add(new {
                afterStopIndex = a.StopId,
                afterScheduledIdx = segIdx,
                name = cand.Stop.Name,
                latitude = cand.Stop.Latitude,
                longitude = cand.Stop.Longitude,
                fractionT = Math.Round(cand.T, 4),
                virtualSecondsFromMidnight = (int)Math.Round(virtualSecFromMidnight)
            });
        }
    }

    return Results.Ok(anchors);
});

app.MapGet("/api/trips/{tripId:long}/stops", (long tripId, string? country, CountryTimetableRegistry reg, CrowdsourcedShapeStore shapeStore) => {
    CountryDataset dataset = reg.Get(country);
    TimetableContext ctx = dataset.Context;
    MetadataContext? meta = ctx.Metadata;
    if (meta is null || tripId < 0 || tripId >= ctx.Header.TripCount) {
        return Results.NotFound();
    }

    uint targetTripId = (uint)tripId;
    ReadOnlySpan<Connection> connections = ctx.Connections.Span;
    List<Connection> tripConns = [ ];
    for (int i = 0; i < connections.Length; i++) {
        if (connections[i].TripId == targetTripId) {
            tripConns.Add(connections[i]);
        }
    }

    if (tripConns.Count == 0) {
        return Results.NotFound();
    }

    tripConns.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));

    List<object> stops = new(tripConns.Count + 1);
    List<(int Index, double Lat, double Lon)> stopCoords = new(tripConns.Count + 1);
    StopMetadata first = meta.GetStop(tripConns[0].DepartureStopId);
    dataset.StopFlags.TryGetValue((targetTripId, first.Index), out byte firstFlags);
    stops.Add(new {
        index = first.Index,
        name = first.Name,
        latitude = first.Latitude,
        longitude = first.Longitude,
        zoneId = first.ZoneId,
        platformCode = first.PlatformCode,
        time = FormatMinutes(tripConns[0].DepartureTime),
        stopFlags = (int)firstFlags
    });
    stopCoords.Add(((int)first.Index, (double)first.Latitude, (double)first.Longitude));

    for (int i = 0; i < tripConns.Count; i++) {
        Connection c = tripConns[i];
        StopMetadata s = meta.GetStop(c.ArrivalStopId);
        dataset.StopFlags.TryGetValue((targetTripId, s.Index), out byte sFlags);
        stops.Add(new {
            index = s.Index,
            name = s.Name,
            latitude = s.Latitude,
            longitude = s.Longitude,
            zoneId = s.ZoneId,
            platformCode = s.PlatformCode,
            time = FormatMinutes(c.ArrivalTime),
            stopFlags = (int)sFlags
        });
        stopCoords.Add(((int)s.Index, (double)s.Latitude, (double)s.Longitude));
    }

    TripMetadata tr = meta.GetTrip(targetTripId);
    var segmentShapes = shapeStore.BuildSegmentShapes(dataset.Code, tr.RouteType, stopCoords);
    return Results.Ok(new {
        tripId,
        shortName = tr.ShortName,
        routeShortName = tr.RouteShortName,
        routeType = tr.RouteType,
        headsign = tr.Headsign,
        stops,
        segmentShapes = segmentShapes.Select(s => new {
            fromIndex = s.FromIndex,
            toIndex = s.ToIndex,
            points = s.Points,
            mapMatched = s.MapMatched,
            samples = s.Samples
        })
    });
});

app.MapPost("/api/route-shapes/segment", async (
    HttpRequest            req,
    CrowdsourcedShapeStore shapeStore,
    CancellationToken      ct
) => {
    using var doc = await System.Text.Json.JsonDocument.ParseAsync(req.Body, cancellationToken: ct);
    var root = doc.RootElement;
    string country = root.TryGetProperty("country", out var cEl) ? (cEl.GetString() ?? "cz") : "cz";
    int routeType = root.TryGetProperty("routeType", out var rtEl) ? rtEl.GetInt32() : 3;
    double fromLat = root.TryGetProperty("fromLat", out var fla) ? fla.GetDouble() : 0;
    double fromLon = root.TryGetProperty("fromLon", out var flo) ? flo.GetDouble() : 0;
    double toLat = root.TryGetProperty("toLat", out var tla) ? tla.GetDouble() : 0;
    double toLon = root.TryGetProperty("toLon", out var tlo) ? tlo.GetDouble() : 0;

    List<double[]> pts = [];
    if (root.TryGetProperty("points", out var pArr) && pArr.ValueKind == System.Text.Json.JsonValueKind.Array) {
        foreach (var item in pArr.EnumerateArray()) {
            if (item.ValueKind == System.Text.Json.JsonValueKind.Array && item.GetArrayLength() >= 2) {
                pts.Add([item[0].GetDouble(), item[1].GetDouble()]);
            }
        }
    }

    var res = await shapeStore.SubmitSegmentAsync(country, routeType, fromLat, fromLon, toLat, toLon, pts, ct);
    return Results.Ok(new {
        accepted = res.Accepted,
        reason = res.Reason,
        mapMatched = res.MapMatched,
        pointCount = res.PointCount,
        samples = res.Samples
    });
});

app.MapGet("/api/route-shapes/stats", (CrowdsourcedShapeStore shapeStore) => {
    var (total, roadMatched, rail) = shapeStore.GetStats();
    return Results.Ok(new { totalSegments = total, roadMatchedSegments = roadMatched, railSegments = rail });
});

app.MapGet("/about", (IWebHostEnvironment env) => {
    string path = Path.Combine(env.WebRootPath ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"), "about.html");
    if (!File.Exists(path)) return Results.NotFound("About page not found.");
    return Results.File(path, "text/html; charset=utf-8");
});

app.MapGet("/compare", (IWebHostEnvironment env) => {
    string path = Path.Combine(env.WebRootPath ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"), "compare.html");
    if (!File.Exists(path)) return Results.NotFound("Compare page not found.");
    return Results.File(path, "text/html; charset=utf-8");
});

app.MapGet("/privacy", (IWebHostEnvironment env) => {
    string path = Path.Combine(env.WebRootPath ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"), "privacy.html");
    if (!File.Exists(path)) return Results.NotFound("Privacy policy not found.");
    return Results.File(path, "text/html; charset=utf-8");
});

app.MapGet("/admin", (IWebHostEnvironment env) => {
    string path = Path.Combine(env.WebRootPath ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"), "admin.html");
    if (!File.Exists(path)) return Results.NotFound("Admin dashboard not found.");
    return Results.File(path, "text/html; charset=utf-8");
});

app.MapPost("/api/telemetry/ping", async (HttpRequest req, AdminMetricsStore metrics, CancellationToken ct) => {
    try {
        using var doc = await System.Text.Json.JsonDocument.ParseAsync(req.Body, cancellationToken: ct);
        var root = doc.RootElement;
        string dayHash = root.TryGetProperty("dayHash", out var dh) ? (dh.GetString() ?? "") : "";
        string? weekHash = root.TryGetProperty("weekHash", out var wh) ? wh.GetString() : null;
        string? monthHash = root.TryGetProperty("monthHash", out var mh) ? mh.GetString() : null;
        string platform = root.TryGetProperty("platform", out var pf) ? (pf.GetString() ?? "android") : "android";
        string appVersion = root.TryGetProperty("appVersion", out var av) ? (av.GetString() ?? "unknown") : "unknown";
        string country = root.TryGetProperty("country", out var co) ? (co.GetString() ?? "cz") : "cz";
        metrics.RecordAnonymousPing(dayHash, weekHash, monthHash, platform, appVersion, country);
        return Results.Ok(new { ok = true });
    } catch {
        return Results.BadRequest(new { ok = false });
    }
});

// ── Admin Auth & Management API (Google OAuth + Allowlist) ─────────────────────
app.MapGet("/api/admin/auth-config", (AdminAuthService auth) => Results.Ok(new {
    googleConfigured = auth.IsGoogleConfigured,
    googleClientId = auth.PrimaryGoogleClientId
}));

app.MapPost("/api/admin/auth/google", async (HttpRequest req, HttpResponse resp, AdminAuthService auth, CancellationToken ct) => {
    using var doc = await System.Text.Json.JsonDocument.ParseAsync(req.Body, cancellationToken: ct);
    string idToken = doc.RootElement.TryGetProperty("idToken", out var tEl) ? (tEl.GetString() ?? "") : "";
    var res = await auth.VerifyGoogleIdTokenAsync(idToken, ct);
    if (!res.Ok || res.Session is null || res.Token is null) {
        return Results.Json(new { ok = false, error = res.Error ?? "Unauthorized" }, statusCode: res.StatusCode);
    }
    resp.Cookies.Append(AdminAuthService.CookieName, res.Token, new CookieOptions {
        HttpOnly = true,
        Secure = req.IsHttps || string.Equals(req.Headers["X-Forwarded-Proto"].FirstOrDefault(), "https", StringComparison.OrdinalIgnoreCase),
        SameSite = SameSiteMode.Strict,
        Expires = res.Session.ExpiresAtUtc,
        Path = "/"
    });
    return Results.Ok(new {
        ok = true,
        token = res.Token,
        email = res.Session.Email,
        name = res.Session.Name,
        picture = res.Session.Picture,
        expiresAtUtc = res.Session.ExpiresAtUtc
    });
});

app.MapPost("/api/admin/auth/logout", (HttpResponse resp) => {
    resp.Cookies.Delete(AdminAuthService.CookieName, new CookieOptions { Path = "/" });
    return Results.Ok(new { ok = true });
});

app.MapGet("/api/admin/me", (HttpRequest req, AdminAuthService auth) => {
    var session = auth.TryAuthenticateRequest(req);
    if (session is null) return Results.Unauthorized();
    return Results.Ok(new {
        authenticated = true,
        email = session.Email,
        name = session.Name,
        picture = session.Picture,
        expiresAtUtc = session.ExpiresAtUtc
    });
});

app.MapGet("/api/admin/overview", (
    HttpRequest              req,
    AdminAuthService         auth,
    AdminMetricsStore        metrics,
    TimetableContext         ctx,
    RealtimeFeedService      rtSvc,
    LiveDelayStore           liveDelays,
    DisruptionService        disruptionsSvc,
    CommunityToiletStore     toilets,
    TripReportStore          reports,
    CrowdsourcedShapeStore   shapes
) => {
    var session = auth.TryAuthenticateRequest(req);
    if (session is null) return Results.Unauthorized();

    var proc = System.Diagnostics.Process.GetCurrentProcess();
    var shapeStats = shapes.GetStats();
    return Results.Ok(new {
        admin = new { email = session.Email, name = session.Name, picture = session.Picture },
        metrics = metrics.BuildSummary(),
        server = new {
            startedAtUtc = metrics.StartedAtUtc,
            uptimeSeconds = (long)(DateTime.UtcNow - metrics.StartedAtUtc).TotalSeconds,
            memoryMb = Math.Round(proc.WorkingSet64 / (1024.0 * 1024.0), 1),
            gcHeapMb = Math.Round(GC.GetTotalMemory(false) / (1024.0 * 1024.0), 1),
            baseDate = new DateTime(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc).ToString("yyyy-MM-dd"),
            stops = ctx.Header.StopCount,
            trips = ctx.Header.TripCount,
            connections = ctx.Header.ConnectionCount,
            lastFeedPollUtc = rtSvc.LastPollUtc,
            feeds = new {
                activeTotal = liveDelays.ActiveCount,
                czptt = rtSvc.LastCzpttMatched,
                pid = rtSvc.LastPidMatched,
                jdf = rtSvc.LastJdfMatched,
                idzk = rtSvc.LastIdzkMatched,
                idsJmk = rtSvc.LastIdsJmkMatched,
                duk = rtSvc.LastDukMatched,
                nl = rtSvc.LastNlMatched,
                sk = rtSvc.LastSkMatched,
                ch = rtSvc.LastChMatched,
                ie = rtSvc.LastIeMatched,
                disruptions = disruptionsSvc.ActiveCount
            }
        },
        community = new {
            toiletsCount = toilets.Count,
            reportsCount = reports.ActiveCount,
            shapesTotal = shapeStats.TotalSegments,
            shapesRoadMatched = shapeStats.RoadMatchedSegments,
            shapesRail = shapeStats.RailSegments,
            liveDelaysCount = liveDelays.ActiveCount
        }
    });
});

app.MapPost("/api/admin/feeds/reload", async (
    HttpRequest         req,
    AdminAuthService    auth,
    RealtimeFeedService rtSvc,
    CancellationToken   ct
) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    await rtSvc.TriggerPollNowAsync(ct);
    return Results.Ok(new { ok = true, lastPollUtc = rtSvc.LastPollUtc });
});

app.MapGet("/api/admin/community/toilets", (HttpRequest req, AdminAuthService auth, CommunityToiletStore toilets) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    return Results.Ok(toilets.GetAllForAdmin());
});

app.MapPost("/api/admin/community/toilets", async (HttpRequest req, AdminAuthService auth, CommunityToiletStore toilets, CancellationToken ct) => {
    var session = auth.TryAuthenticateRequest(req);
    if (session is null) return Results.Unauthorized();
    using var doc = await System.Text.Json.JsonDocument.ParseAsync(req.Body, cancellationToken: ct);
    var root = doc.RootElement;
    double lat = root.TryGetProperty("lat", out var la) ? la.GetDouble() : 0;
    double lon = root.TryGetProperty("lon", out var lo) ? lo.GetDouble() : 0;
    if (lat == 0 && lon == 0) return Results.BadRequest(new { error = "lat and lon required" });
    string name = root.TryGetProperty("name", out var nEl) ? (nEl.GetString() ?? "Veřejné WC") : "Veřejné WC";
    string? fee = root.TryGetProperty("fee", out var fEl) ? fEl.GetString() : null;
    string? charge = root.TryGetProperty("charge", out var cEl) ? cEl.GetString() : null;
    string? wc = root.TryGetProperty("wheelchair", out var wEl) ? wEl.GetString() : null;
    string? hours = root.TryGetProperty("openingHours", out var hEl) ? hEl.GetString() : null;
    bool changing = root.TryGetProperty("changingTable", out var chEl) && chEl.ValueKind == System.Text.Json.JsonValueKind.True;
    string? note = root.TryGetProperty("note", out var noEl) ? noEl.GetString() : null;
    var item = toilets.Add(name, lat, lon, fee, charge, wc, hours, changing, note, "admin:" + session.Email);
    return Results.Ok(new { ok = true, item });
});

app.MapPut("/api/admin/community/toilets/{id}", async (string id, HttpRequest req, AdminAuthService auth, CommunityToiletStore toilets, CancellationToken ct) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    using var doc = await System.Text.Json.JsonDocument.ParseAsync(req.Body, cancellationToken: ct);
    var root = doc.RootElement;
    string? name = root.TryGetProperty("name", out var nEl) ? nEl.GetString() : null;
    string? fee = root.TryGetProperty("fee", out var fEl) ? fEl.GetString() : null;
    string? charge = root.TryGetProperty("charge", out var cEl) ? cEl.GetString() : null;
    string? wc = root.TryGetProperty("wheelchair", out var wEl) ? wEl.GetString() : null;
    string? hours = root.TryGetProperty("openingHours", out var hEl) ? hEl.GetString() : null;
    bool? changing = root.TryGetProperty("changingTable", out var chEl) && (chEl.ValueKind == System.Text.Json.JsonValueKind.True || chEl.ValueKind == System.Text.Json.JsonValueKind.False) ? chEl.GetBoolean() : null;
    string? note = root.TryGetProperty("note", out var noEl) ? noEl.GetString() : null;
    bool ok = toilets.UpdateAdmin(id, name, fee, charge, wc, hours, changing, note);
    return ok ? Results.Ok(new { ok = true }) : Results.NotFound();
});

app.MapDelete("/api/admin/community/toilets/{id}", (string id, HttpRequest req, AdminAuthService auth, CommunityToiletStore toilets) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    return toilets.DeleteAdmin(id) ? Results.Ok(new { ok = true }) : Results.NotFound();
});

app.MapGet("/api/admin/community/reports", (HttpRequest req, AdminAuthService auth, TripReportStore reports) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    return Results.Ok(reports.GetAllForAdmin());
});

app.MapDelete("/api/admin/community/reports/{id}", (string id, HttpRequest req, AdminAuthService auth, TripReportStore reports) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    return reports.DeleteAdmin(id) ? Results.Ok(new { ok = true }) : Results.NotFound();
});

app.MapGet("/api/admin/community/shapes", (HttpRequest req, AdminAuthService auth, CrowdsourcedShapeStore shapes) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    return Results.Ok(shapes.GetAllForAdmin());
});

app.MapDelete("/api/admin/community/shapes", (string key, HttpRequest req, AdminAuthService auth, CrowdsourcedShapeStore shapes) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    return shapes.DeleteAdmin(key) ? Results.Ok(new { ok = true }) : Results.NotFound();
});

app.MapGet("/api/admin/live-delays", (HttpRequest req, AdminAuthService auth, LiveDelayStore liveDelays) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    return Results.Ok(liveDelays.GetActive(null, null).Where(d => string.Equals(d.Source, "gps", StringComparison.OrdinalIgnoreCase)).Take(200).ToList());
});

app.MapDelete("/api/admin/live-delays", (string country, string date, long tripId, HttpRequest req, AdminAuthService auth, LiveDelayStore liveDelays) => {
    if (auth.TryAuthenticateRequest(req) is null) return Results.Unauthorized();
    return liveDelays.Remove(country, date, tripId) ? Results.Ok(new { ok = true }) : Results.NotFound();
});

app.MapGet("/terms", (IWebHostEnvironment env) => {
    string path = Path.Combine(env.WebRootPath ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"), "terms.html");
    if (!File.Exists(path)) return Results.NotFound("Terms of service not found.");
    return Results.File(path, "text/html; charset=utf-8");
});

app.MapGet("/edit-layout", (IWebHostEnvironment env) => {
    string path = Path.Combine(env.WebRootPath ?? Path.Combine(AppContext.BaseDirectory, "wwwroot"), "edit-layout.html");
    if (!File.Exists(path)) return Results.NotFound("Editor not found.");
    return Results.File(path, "text/html; charset=utf-8");
});

app.MapGet("/api/custom-layouts", (CustomLayoutStore store) => Results.Ok(store.GetAll()));

app.MapPost("/api/custom-layouts", (CustomVehicleLayout body, CustomLayoutStore store) => {
    CustomVehicleLayout saved = store.Upsert(body);
    return Results.Ok(saved);
});

app.MapDelete("/api/custom-layouts/{id}", (string id, CustomLayoutStore store) => {
    return store.Delete(id) ? Results.Ok(new { deleted = true, id }) : Results.NotFound();
});

app.MapPost("/api/shared-trips", (System.Text.Json.JsonElement body, PlannedTripStore store) => {
    string id = store.Save(body);
    return Results.Ok(new { id });
});

app.MapGet("/api/shared-trips/{id}", (string id, PlannedTripStore store) => {
    System.Text.Json.JsonElement? found = store.Get(id);
    return found.HasValue ? Results.Ok(found.Value) : Results.NotFound(new { error = "Shared trip not found." });
});

app.MapGet("/api/reports", (string? tripIds, string? country, string? date, TripReportStore store) => {
    string cc = string.IsNullOrWhiteSpace(country) ? "cz" : country.Trim().ToLowerInvariant();
    string d = string.IsNullOrWhiteSpace(date) ? DateTime.Now.ToString("yyyy-MM-dd") : date.Trim();
    if (string.IsNullOrWhiteSpace(tripIds)) return Results.Ok(new { reports = new Dictionary<int, List<TripReportDto>>() });
    List<int> ids = tripIds.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
        .Select(s => int.TryParse(s, out int v) ? v : -1)
        .Where(v => v > 0)
        .Distinct()
        .Take(80)
        .ToList();
    return Results.Ok(new { reports = store.GetBatch(cc, ids, d) });
});

app.MapPost("/api/reports", (HttpContext http, TripReportCreateRequest req, TripReportStore store, CountryTimetableRegistry reg) => {
    string cc = string.IsNullOrWhiteSpace(req.Country) ? "cz" : req.Country.Trim().ToLowerInvariant();
    string clientHint = http.Request.Headers["X-Client-Id"].FirstOrDefault()
        ?? http.Request.Headers["X-Forwarded-For"].FirstOrDefault()?.Split(',')[0].Trim()
        ?? http.Connection.RemoteIpAddress?.ToString()
        ?? "anon";
    string voterHash = TripReportStore.HashVoter(clientHint);

    bool verifiedOnSite = req.OnSite;
    int? ttlMin = req.TtlMinutes;
    if (req.TripId > 0) {
        CountryDataset dataset = reg.Get(cc);
        TimetableContext ctx = dataset.Context;
        MetadataContext? meta = ctx.Metadata;
        if (meta != null && req.TripId < ctx.Header.TripCount) {
            uint tidU = (uint)req.TripId;
            ushort maxArr = 0;
            ReadOnlySpan<Connection> conns = ctx.Connections.Span;
            double uLat = req.Lat ?? 0, uLon = req.Lon ?? 0;
            bool checkGps = !verifiedOnSite && req.Lat.HasValue && req.Lon.HasValue;
            double cosLat = checkGps ? Math.Cos(uLat * Math.PI / 180.0) : 1.0;

            for (int i = 0; i < conns.Length; i++) {
                if (conns[i].TripId != tidU) continue;
                if (conns[i].ArrivalTime > maxArr) maxArr = conns[i].ArrivalTime;
                if (checkGps && !verifiedOnSite) {
                    StopMetadata st = meta.GetStop(conns[i].ArrivalStopId);
                    double dLat = (st.Latitude - uLat) * 111_000.0;
                    double dLon = (st.Longitude - uLon) * 111_000.0 * cosLat;
                    if (dLat * dLat + dLon * dLon <= 900.0 * 900.0) verifiedOnSite = true;
                }
            }
            if (!ttlMin.HasValue && maxArr > 0) {
                int nowMin = (int)DateTime.Now.TimeOfDay.TotalMinutes;
                int rem = maxArr - nowMin;
                if (rem > 15 && rem <= 180) ttlMin = rem + 20;
            }
        }
    }

    var adjusted = req with { TtlMinutes = ttlMin };
    var (report, error, code) = store.Create(adjusted, voterHash, verifiedOnSite);
    if (error != null) return Results.Json(new { error }, statusCode: code);
    return Results.Ok(report);
});

app.MapPost("/api/reports/{id}/vote", (HttpContext http, string id, TripReportVoteRequest req, TripReportStore store) => {
    string clientHint = http.Request.Headers["X-Client-Id"].FirstOrDefault()
        ?? http.Request.Headers["X-Forwarded-For"].FirstOrDefault()?.Split(',')[0].Trim()
        ?? http.Connection.RemoteIpAddress?.ToString()
        ?? "anon";
    string voterHash = TripReportStore.HashVoter(clientHint);
    var (report, hidden, error, code) = store.Vote(id, req.Action, voterHash);
    if (error != null) return Results.Json(new { error }, statusCode: code);
    return Results.Ok(new { report, hidden });
});

app.MapGet("/.well-known/assetlinks.json", () => {
    const string json = """
        [
          {
            "relation": ["delegate_permission/common.handle_all_urls"],
            "target": {
              "namespace": "android_app",
              "package_name": "eu.openblue.transit",
              "sha256_cert_fingerprints": [
                "F6:FE:BA:D9:DB:77:98:2C:D8:A3:3F:CC:21:23:C3:69:49:91:27:65:C0:37:55:62:38:30:13:35:A6:BA:F9:4C"
              ]
            }
          }
        ]
        """;
    return Results.Content(json, "application/json");
});

app.MapGet("/api/custom-layouts/resolve", (
    string                   code,
    CountryTimetableRegistry reg,
    CustomLayoutStore        store
) => {
    string raw = (code ?? "").Trim().ToUpperInvariant();
    string countryCode = "cz";
    long tripId = -1;

    if (raw.StartsWith("OT-")) {
        string[] parts = raw.Split('-', StringSplitOptions.RemoveEmptyEntries);
        if (parts.Length == 3 && long.TryParse(parts[2], out long parsedId)) {
            countryCode = parts[1].ToLowerInvariant();
            tripId = parsedId;
        }
    } else if (long.TryParse(raw, out long directId)) {
        tripId = directId;
    }

    if (tripId < 0) {
        return Results.BadRequest(new { error = "Invalid connection code format. Expected OT-CZ-12345." });
    }

    CountryDataset dataset = reg.Get(countryCode);
    TimetableContext ctx = dataset.Context;
    MetadataContext? meta = ctx.Metadata;
    if (meta is null || tripId >= ctx.Header.TripCount) {
        return Results.NotFound(new { error = "Connection not found in current timetable." });
    }

    uint targetTid = (uint)tripId;
    TripMetadata tr = meta.GetTrip(targetTid);
    string routeLine = (tr.RouteShortName ?? "").Trim();

    // Single pass over connections to find departure/arrival of target trip + all sibling trips on same bus/route number
    Dictionary<uint, (ushort MinDep, ushort MaxArr, uint FirstStop, uint LastStop)> sameLineMap = new();
    HashSet<uint> sameLineIds = [ targetTid ];
    if (!string.IsNullOrEmpty(routeLine)) {
        for (uint tid = 0; tid < ctx.Header.TripCount; tid++) {
            TripMetadata tm = meta.GetTrip(tid);
            if (string.Equals(tm.RouteShortName, routeLine, StringComparison.OrdinalIgnoreCase) && tm.RouteType == tr.RouteType) {
                sameLineIds.Add(tid);
            }
        }
    }

    ReadOnlySpan<Connection> conns = ctx.Connections.Span;
    for (int i = 0; i < conns.Length; i++) {
        uint ctid = conns[i].TripId;
        if (!sameLineIds.Contains(ctid)) continue;
        if (!sameLineMap.TryGetValue(ctid, out var cur)) {
            sameLineMap[ctid] = (conns[i].DepartureTime, conns[i].ArrivalTime, conns[i].DepartureStopId, conns[i].ArrivalStopId);
        } else {
            ushort minD = cur.MinDep;
            ushort maxA = cur.MaxArr;
            uint fStop = cur.FirstStop;
            uint lStop = cur.LastStop;
            if (conns[i].DepartureTime < minD) { minD = conns[i].DepartureTime; fStop = conns[i].DepartureStopId; }
            if (conns[i].ArrivalTime > maxA) { maxA = conns[i].ArrivalTime; lStop = conns[i].ArrivalStopId; }
            sameLineMap[ctid] = (minD, maxA, fStop, lStop);
        }
    }

    string? firstDepStr = sameLineMap.TryGetValue(targetTid, out var targetSpan)
        ? FormatMinutes(targetSpan.MinDep)
        : null;
    string firstStopName = sameLineMap.ContainsKey(targetTid) ? meta.GetStop(targetSpan.FirstStop).Name : "";
    string lastStopName  = sameLineMap.ContainsKey(targetTid) ? meta.GetStop(targetSpan.LastStop).Name : "";

    DateTime baseDate = new DateTime(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc).Date;
    string FormatTripDays(uint tid) {
        ReadOnlySpan<ulong> masks = ctx.TripMasks.Span;
        ulong mask = tid < (uint)masks.Length ? masks[(int)tid] : 0UL;
        string[] dayNames = [ "Po", "Út", "St", "Čt", "Pá", "So", "Ne" ];
        bool[] activeDow = new bool[7];
        for (int off = 0; off < 14; off++) {
            if ((mask & (1UL << off)) != 0) {
                int dow = ((int)baseDate.AddDays(off).DayOfWeek + 6) % 7;
                activeDow[dow] = true;
            }
        }
        int cnt = activeDow.Count(b => b);
        if (cnt == 7) return "Denně";
        if (cnt == 5 && activeDow[0] && activeDow[1] && activeDow[2] && activeDow[3] && activeDow[4]) return "Po–Pá";
        if (cnt == 2 && activeDow[5] && activeDow[6]) return "So–Ne";
        List<string> labels = [ ];
        for (int d = 0; d < 7; d++) if (activeDow[d]) labels.Add(dayNames[d]);
        return labels.Count > 0 ? string.Join(", ", labels) : "Vybrané dny";
    }

    var siblingTrips = sameLineMap
        .Select(kv => {
            TripMetadata stm = meta.GetTrip(kv.Key);
            return new {
                tripId = (long)kv.Key,
                departureTime = FormatMinutes(kv.Value.MinDep),
                arrivalTime = FormatMinutes(kv.Value.MaxArr),
                firstStop = meta.GetStop(kv.Value.FirstStop).Name,
                lastStop = meta.GetStop(kv.Value.LastStop).Name,
                headsign = stm.Headsign,
                days = FormatTripDays(kv.Key),
                minDep = kv.Value.MinDep
            };
        })
        .OrderBy(x => x.minDep)
        .ThenBy(x => x.headsign)
        .Take(160)
        .Select(x => new { x.tripId, x.departureTime, x.arrivalTime, x.firstStop, x.lastStop, x.headsign, x.days })
        .ToList();

    CustomVehicleLayout? existing = store.FindForTrip(dataset.Code, tripId, tr, firstDepStr);

    return Results.Ok(new {
        code = $"OT-{dataset.Code.ToUpperInvariant()}-{tripId}",
        country = dataset.Code,
        tripId,
        routeShortName = routeLine,
        shortName = tr.ShortName,
        routeType = tr.RouteType,
        headsign = tr.Headsign,
        agencyName = tr.AgencyName,
        departureTime = firstDepStr ?? "",
        firstStop = firstStopName,
        lastStop = lastStopName,
        existingLayout = existing,
        siblingTrips
    });
});

app.MapGet("/api/trip-info", async (
    long                     tripId,
    string?                  country,
    string?                  date,
    CountryTimetableRegistry reg,
    TrainAmenitiesService    trainAmenities,
    TrainCompositionService  compSvc,
    DisruptionService        disruptionsSvc,
    CustomLayoutStore        customLayouts,
    TripReportStore          reportStore,
    CancellationToken        ct
) => {
    CountryDataset dataset = reg.Get(country);
    TimetableContext ctx = dataset.Context;
    MetadataContext? meta = ctx.Metadata;
    if (meta is null || tripId < 0 || tripId >= ctx.Header.TripCount) {
        return Results.NotFound();
    }

    TripMetadata tr = meta.GetTrip((uint)tripId);
    bool isCz = dataset.Code == "cz";
    List<TrainAmenityItem> amenities = isCz
        ? await trainAmenities.GetTrainAmenitiesAsync(tr.ShortName, tr.RouteShortName, tr.RouteType, ct)
        : [ ];
    List<DisruptionInfo> disruptions = isCz
        ? disruptionsSvc.GetForTrip(tr.RouteShortName, tr.ShortName, tr.AgencyName, tr.Index)
        : [ ];

    // Find first departure time + first & last stops of this trip
    string? firstDepStr = null;
    ushort minDep = ushort.MaxValue;
    ushort maxArr = 0;
    uint firstStopId = uint.MaxValue;
    uint lastStopId = uint.MaxValue;
    ReadOnlySpan<Connection> conns = ctx.Connections.Span;
    uint tidU = (uint)tripId;
    for (int i = 0; i < conns.Length; i++) {
        if (conns[i].TripId == tidU) {
            if (conns[i].DepartureTime < minDep) {
                minDep = conns[i].DepartureTime;
                firstStopId = conns[i].DepartureStopId;
            }
            if (conns[i].ArrivalTime >= maxArr) {
                maxArr = conns[i].ArrivalTime;
                lastStopId = conns[i].ArrivalStopId;
            }
        }
    }
    if (minDep != ushort.MaxValue) firstDepStr = FormatMinutes(minDep);
    string? lastArrStr = maxArr > 0 ? FormatMinutes(maxArr) : null;
    string? firstStopName = firstStopId != uint.MaxValue ? meta.GetStop(firstStopId).Name : null;
    string? lastStopName = lastStopId != uint.MaxValue ? meta.GetStop(lastStopId).Name : tr.Headsign;

    TrainCompositionInfo? composition = await compSvc.GetLiveCompositionAsync(tr, firstStopName, lastStopName, firstDepStr, lastArrStr, date, ct);
    CustomVehicleLayout? customLayout = customLayouts.FindForTrip(dataset.Code, tripId, tr, firstDepStr);
    List<TripReportDto> reports = reportStore.GetForTrip(dataset.Code, (int)tripId, date ?? DateTime.Now.ToString("yyyy-MM-dd"));

    return Results.Ok(new {
        tripId,
        connectionCode = $"OT-{dataset.Code.ToUpperInvariant()}-{tripId}",
        attributes = tr.Attributes,
        agencyName = tr.AgencyName,
        amenities = amenities.Select(a => new { icon = a.Icon, text = a.Text, isRestriction = a.IsRestriction }),
        disruptions = disruptions.Select(d => new { id = d.Id, title = d.Title, description = d.Description, severity = d.Severity, source = d.Source, url = d.Url, isNad = d.IsNad, nadSections = d.NadSections is null ? null : d.NadSections.Select(ns => new { from = ns.From, to = ns.To }).ToList() }),
        customLayout,
        reports,
        composition = composition is null ? null : new {
            unitName = composition.UnitName,
            direction = composition.Direction,
            hasLocomotive = composition.HasLocomotive,
            locomotiveLabel = composition.LocomotiveLabel,
            isEstimated = composition.IsEstimated,
            cars = composition.Cars.Select(c => new {
                number = c.Number,
                series = c.Series,
                classLabel = c.ClassLabel,
                classLevel = c.ClassLevel,
                accent = c.Accent,
                layoutType = c.LayoutType,
                zoneHighlight = c.ZoneHighlight,
                sector = c.Sector,
                seatCount = c.SeatCount,
                amenities = c.Amenities,
                seatNumbers = c.SeatNumbers,
                exactPlan = c.ExactPlan is null ? null : new {
                    viewW = c.ExactPlan.ViewW,
                    viewH = c.ExactPlan.ViewH,
                    seats = c.ExactPlan.Seats.Select(s => new { num = s.Num, label = s.Label, x = s.X, y = s.Y, w = s.W, h = s.H, isFree = s.IsFree, facing = s.Facing }),
                    facilities = c.ExactPlan.Facilities.Select(f => new { type = f.Type, x = f.X, y = f.Y, w = f.W, h = f.H, label = f.Label }),
                    dividers = c.ExactPlan.Dividers.Select(dv => new { x1 = dv.X1, y1 = dv.Y1, x2 = dv.X2, y2 = dv.Y2, dashed = dv.Dashed })
                }
            })
        }
    });
});

app.MapGet("/api/disruptions", (DisruptionService disruptionsSvc) => Results.Ok(new {
    count = disruptionsSvc.ActiveCount,
    lastPollUtc = disruptionsSvc.LastPollUtc,
    items = disruptionsSvc.GetAllActive()
}));

app.MapPost("/api/trips/match", (TripMatchRequest req, TimetableContext ctx, LiveDelayStore liveDelays) => {
    MetadataContext? meta = ctx.Metadata;
    if (meta is null) return Results.Problem("MetadataContext is not loaded.");

    DateTime queryTime = req.Time ?? GetPragueNow();
    int dayOffset = (queryTime.Date - new DateTime(ctx.Header.BaseDateUtcTicks, DateTimeKind.Utc).Date).Days;
    if (dayOffset is < 0 or >= 64) {
        return Results.Ok(new { candidates = Array.Empty<object>() });
    }

    double bLat = req.BoardingLat ?? req.CurrentLat;
    double bLon = req.BoardingLon ?? req.CurrentLon;
    double cLat = req.CurrentLat;
    double cLon = req.CurrentLon;
    double moveDist = HaversineMeters(bLat, bLon, cLat, cLon);

    // 1. Find all platform/stop IDs near the boarding anchor (<= 220m)
    Dictionary<uint, double> nearBoardStops = new();
    for (int i = 0; i < meta.Stops.Length; i++) {
        ref readonly StopMetadata s = ref meta.Stops[i];
        if (s.Latitude == 0 && s.Longitude == 0) continue;
        if (Math.Abs(s.Latitude - bLat) > 0.003 || Math.Abs(s.Longitude - bLon) > 0.005) continue;
        double d = HaversineMeters(bLat, bLon, s.Latitude, s.Longitude);
        if (d <= 220.0) {
            nearBoardStops[s.Index] = d;
        }
    }

    if (nearBoardStops.Count == 0) {
        return Results.Ok(new { candidates = Array.Empty<object>() });
    }

    // 2. Scan active connections departing from those stops in [now - 20 min, now + 6 min]
    ReadOnlySpan<Connection> connections = ctx.Connections.Span;
    ReadOnlySpan<ulong> tripMasks = ctx.TripMasks.Span;
    ulong dayBit = 1UL << dayOffset;
    int queryMin = queryTime.Hour * 60 + queryTime.Minute;
    string dayStr = queryTime.Date.ToString("yyyy-MM-dd");

    int minDep = Math.Max(0, queryMin - 20);
    int maxDep = queryMin + 6;
    int startIdx = FindFirstConnectionIdx(connections, (ushort)minDep);
    if (startIdx < 0) {
        return Results.Ok(new { candidates = Array.Empty<object>() });
    }

    double moveBearing = moveDist >= 30.0
        ? BearingDeg(bLat, bLon, cLat, cLon)
        : (req.BearingDeg ?? -1.0);

    Dictionary<uint, (double Score, Connection BoardConn, double BoardDist, double Align, int DeltaMin)> bestByTrip = new();

    for (int i = startIdx; i < connections.Length; i++) {
        ref readonly Connection c = ref connections[i];
        if (c.DepartureTime > maxDep) break;
        if (!nearBoardStops.TryGetValue(c.DepartureStopId, out double boardDist)) continue;
        if (c.TripId >= tripMasks.Length || (tripMasks[(int)c.TripId] & dayBit) == 0) continue;

        StopMetadata bs = meta.GetStop(c.DepartureStopId);
        StopMetadata ns = meta.GetStop(c.ArrivalStopId);
        if (ns.Latitude == 0 && ns.Longitude == 0) continue;

        double distBoardToNext = HaversineMeters(bs.Latitude, bs.Longitude, ns.Latitude, ns.Longitude);
        double distCurToNext   = HaversineMeters(cLat, cLon, ns.Latitude, ns.Longitude);
        double distCurToBoard  = HaversineMeters(cLat, cLon, bs.Latitude, bs.Longitude);
        double progress        = distBoardToNext - distCurToNext;

        double segBearing = BearingDeg(bs.Latitude, bs.Longitude, ns.Latitude, ns.Longitude);
        double cosAlign = 0.0;
        if (moveBearing >= 0.0) {
            double diffRad = (moveBearing - segBearing) * Math.PI / 180.0;
            cosAlign = Math.Cos(diffRad);
        }

        // Must be heading toward the next stop (not the opposite direction!)
        bool headingRight = (progress >= 45.0 && cosAlign >= 0.25) ||
                            (distCurToNext <= 160.0 && distCurToBoard >= 60.0) ||
                            (cosAlign >= 0.65 && progress >= 20.0);
        if (!headingRight) continue;

        // Account for live delay if already known
        LiveDelayReport? live = liveDelays.TryGet(dayStr, c.TripId);
        int expectedDepMin = c.DepartureTime + (live?.DelayMinutes ?? 0);
        int deltaMin = queryMin - expectedDepMin; // positive = departed recently or slightly late

        // Score (0..100)
        double score = 55.0;
        score += Math.Clamp(cosAlign, 0.0, 1.0) * 25.0;
        score += Math.Clamp(progress / Math.Max(150.0, distBoardToNext), 0.0, 1.0) * 15.0;
        score -= Math.Abs(deltaMin - 1.5) * 2.2;
        score -= (boardDist / 220.0) * 10.0;

        int clampedScore = (int)Math.Clamp(Math.Round(score), 0, 100);
        if (clampedScore < 35) continue;

        if (!bestByTrip.TryGetValue(c.TripId, out var prev) || clampedScore > prev.Score) {
            bestByTrip[c.TripId] = (clampedScore, c, boardDist, cosAlign, deltaMin);
        }
    }

    if (bestByTrip.Count == 0) {
        return Results.Ok(new { candidates = Array.Empty<object>() });
    }

    var top = bestByTrip
        .OrderByDescending(kv => kv.Value.Score)
        .Take(3)
        .ToList();

    // Build remaining stops for the top candidates so Android can start tracking immediately
    HashSet<uint> topTripIds = top.Select(kv => kv.Key).ToHashSet();
    Dictionary<uint, List<Connection>> tripConnsMap = new();
    for (int i = 0; i < connections.Length; i++) {
        uint tid = connections[i].TripId;
        if (!topTripIds.Contains(tid)) continue;
        if (!tripConnsMap.TryGetValue(tid, out var list)) {
            list = [ ];
            tripConnsMap[tid] = list;
        }
        list.Add(connections[i]);
    }

    List<object> candidates = new(top.Count);
    foreach (var kv in top) {
        uint tid = kv.Key;
        var info = kv.Value;
        TripMetadata tr = meta.GetTrip(tid);
        string lineLabel = !string.IsNullOrEmpty(tr.RouteShortName) ? tr.RouteShortName : tr.ShortName;
        StopMetadata bs = meta.GetStop(info.BoardConn.DepartureStopId);
        StopMetadata ns = meta.GetStop(info.BoardConn.ArrivalStopId);

        List<object> remStops = [ ];
        if (tripConnsMap.TryGetValue(tid, out var allConns)) {
            allConns.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));
            int bIdx = allConns.FindIndex(x => x.DepartureStopId == info.BoardConn.DepartureStopId && x.DepartureTime == info.BoardConn.DepartureTime);
            if (bIdx < 0) bIdx = 0;
            StopMetadata firstSt = meta.GetStop(allConns[bIdx].DepartureStopId);
            remStops.Add(new {
                index = firstSt.Index,
                name = firstSt.Name,
                latitude = firstSt.Latitude,
                longitude = firstSt.Longitude,
                zoneId = firstSt.ZoneId,
                platformCode = firstSt.PlatformCode,
                time = FormatMinutes(allConns[bIdx].DepartureTime)
            });
            for (int k = bIdx; k < allConns.Count; k++) {
                StopMetadata st = meta.GetStop(allConns[k].ArrivalStopId);
                remStops.Add(new {
                    index = st.Index,
                    name = st.Name,
                    latitude = st.Latitude,
                    longitude = st.Longitude,
                    zoneId = st.ZoneId,
                    platformCode = st.PlatformCode,
                    time = FormatMinutes(allConns[k].ArrivalTime)
                });
            }
        }

        LiveDelayReport? live = liveDelays.TryGet(dayStr, tid);
        candidates.Add(new {
            tripId = tid,
            date = dayStr,
            line = lineLabel,
            routeType = tr.RouteType,
            headsign = tr.Headsign,
            agencyName = tr.AgencyName,
            boardingStopIndex = bs.Index,
            boardingStopName = bs.Name,
            boardingTime = FormatMinutes(info.BoardConn.DepartureTime),
            nextStopName = ns.Name,
            nextStopTime = FormatMinutes(info.BoardConn.ArrivalTime),
            confidence = (int)info.Score,
            liveDelaySeconds = live?.DelaySeconds,
            stops = remStops
        });
    }

    return Results.Ok(new { candidates });
});

app.MapGet("/api/flixbus-tariff", async (
    string? from,
    string? to,
    string? date,
    string? depTime,
    string? country,
    FlixBusPriceService flixBus,
    CancellationToken ct
) => {
    if (string.IsNullOrWhiteSpace(from) || string.IsNullOrWhiteSpace(to)) {
        return Results.BadRequest(new { error = "Missing from/to" });
    }
    string dayStr = string.IsNullOrWhiteSpace(date) ? GetPragueNow().ToString("yyyy-MM-dd") : date.Trim();
    string cc = string.IsNullOrWhiteSpace(country) ? "cz" : country.Trim().ToLowerInvariant();
    FlixBusTariffResult? res = await flixBus.LookupAsync(from, to, dayStr, depTime ?? "", cc, ct);
    return res is null ? Results.NotFound() : Results.Ok(res);
});

app.MapGet("/api/routes", async (
    uint                     from,
    uint                     to,
    string?                  via,
    DateTime?                departure,
    string?                  mode,
    int?                     maxWalk,
    int?                     minTransfer,
    bool?                    wheelchair,
    int?                     count,
    string?                  country,
    string?                  modes,
    int?                     maxTransfers,
    double?                  walkSpeed,
    bool?                    includeBikes,
    bool?                    includeRunning,
    CountryTimetableRegistry reg,
    IredoTariffClient        iredo,
    IdolTariffClient         idol,
    RegioJetTariffClient     rj,
    FlixBusPriceService      flixBus,
    LiveDelayStore           liveDelays,
    SharedMobilityService    mobility,
    DisruptionService        disruptionsSvc,
    CancellationToken        ct
) => {
    CountryDataset       ds        = reg.Get(country);
    string               dsCode    = ds.Code;
    ConnectionScanRouter router    = ds.Router;
    StopSearchIndex      stopIndex = ds.StopIndex;
    TimetableContext     ctx       = ds.Context;
    bool                 isCz      = dsCode == "cz";
    MetadataContext?     meta      = ctx.Metadata;
    if (meta is null) {
        return Results.Problem("MetadataContext is not loaded.");
    }

    IReadOnlyList<uint> fromStopIds = stopIndex.ResolveStopIds(from);
    IReadOnlyList<uint> toStopIds   = stopIndex.ResolveStopIds(to);

    List<uint> viaStops = [ ];
    if (!string.IsNullOrWhiteSpace(via)) {
        foreach (string part in via.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)) {
            if (uint.TryParse(part, out uint vid)) viaStops.Add(vid);
        }
    }

    bool         arriveBy          = string.Equals(mode, "arrive", StringComparison.OrdinalIgnoreCase);
    DateTime     initialSearchTime = departure ?? GetPragueNow();
    DateTime     searchTime        = initialSearchTime;
    int          maxResults = Math.Clamp(count ?? 3, 1, 5);
    OpenTransit.Core.TransportModeMask allowedModes = OpenTransit.Core.TransportModeMask.All;
    if (!string.IsNullOrWhiteSpace(modes)) {
        OpenTransit.Core.TransportModeMask parsed = OpenTransit.Core.TransportModeMask.None;
        foreach (string m in modes.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)) {
            switch (m.ToLowerInvariant()) {
                case "train": parsed |= OpenTransit.Core.TransportModeMask.Train; break;
                case "bus":   parsed |= OpenTransit.Core.TransportModeMask.Bus; break;
                case "tram":  parsed |= OpenTransit.Core.TransportModeMask.Tram; break;
                case "metro": parsed |= OpenTransit.Core.TransportModeMask.Metro; break;
                case "other": parsed |= OpenTransit.Core.TransportModeMask.Other; break;
            }
        }
        if (parsed != OpenTransit.Core.TransportModeMask.None) allowedModes = parsed;
    }
    int clampedMaxTransfers = maxTransfers is >= 0 ? Math.Clamp(maxTransfers.Value, 0, 5) : -1;
    double clampedWalkSpeed = walkSpeed is > 0 ? Math.Clamp(walkSpeed.Value, 0.5, 2.0) : 1.0;
    bool allowBikes   = includeBikes ?? true;
    bool allowRunning = includeRunning ?? true;

    OpenTransit.Core.RouteOptions options = new(
        MaxWalkMinutes:           Math.Clamp(maxWalk ?? 15, 2, 30),
        MinTransferMinutes:       Math.Clamp(minTransfer ?? 2, 0, 30),
        WheelchairAccessibleOnly: wheelchair ?? false,
        WalkSpeedFactor:          clampedWalkSpeed,
        AllowedModes:             allowedModes,
        MaxTransfers:             clampedMaxTransfers);

    List<object> journeys = [ ];
    List<(ushort Dep, ushort Arr, int Transfers)> journeyMeta = [ ];

    async Task<FlixBusTariffResult?> LookupFlixForLegsAsync(IReadOnlyList<JourneyLeg> legsToCheck, DateTime refDate) {
        foreach (JourneyLeg tl in legsToCheck) {
            TripMetadata trM = meta.GetTrip(tl.TripId);
            if (trM.AgencyName.Contains("Flix", StringComparison.OrdinalIgnoreCase)
                || trM.RouteShortName.Contains("Flix", StringComparison.OrdinalIgnoreCase)) {
                StopMetadata fDep = meta.GetStop(tl.DepartureStopId);
                StopMetadata fArr = meta.GetStop(tl.ArrivalStopId);
                string fDate = refDate.Date.AddDays(tl.DepartureTime / 1440).ToString("yyyy-MM-dd");
                string fDepStr = FormatMinutes((ushort)(tl.DepartureTime % 1440));
                using CancellationTokenSource flixCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
                flixCts.CancelAfter(TimeSpan.FromMilliseconds(5000));
                FlixBusTariffResult? live = await flixBus.LookupAsync(fDep.Name, fArr.Name, fDate, fDepStr, dsCode, flixCts.Token);
                if (live is not null) return live;
                return new FlixBusTariffResult(
                    FromCity:      fDep.Name,
                    ToCity:        fArr.Name,
                    DepartureDate: fDate,
                    DepartureTime: fDepStr,
                    ArrivalTime:   FormatMinutes((ushort)(tl.ArrivalTime % 1440)),
                    Price:         0m,
                    PriceWithFee:  0m,
                    Currency:      dsCode == "cz" ? "CZK" : "EUR",
                    DisplayPrice:  "flixbus.cz",
                    Status:        "check_price",
                    BookingUrl:    "https://shop.flixbus.cz/"
                );
            }
        }
        return null;
    }
    Stopwatch sw = Stopwatch.StartNew();

    int maxAttempts = maxResults * 3;
    for (int attempt = 0; attempt < maxAttempts && journeys.Count < maxResults; attempt++) {
        List<JourneyLeg>? rawLegs = viaStops.Count == 0
            ? (arriveBy
                ? router.FindLatestDeparture(fromStopIds, toStopIds, searchTime, options)
                : router.FindEarliestArrival(fromStopIds, toStopIds, searchTime, options))
            : RouteWithVias(from, to, viaStops, searchTime, arriveBy, options, router, stopIndex, meta);

        if (rawLegs is null || rawLegs.Count == 0) {
            // Some feeds (e.g. OVapi NL) leave wheelchair_accessible as 0/unknown on trains; fall back if strict filter returns 0 journeys
            if (journeys.Count == 0 && options.WheelchairAccessibleOnly && !isCz) {
                options = options with { WheelchairAccessibleOnly = false };
                continue;
            }
            break;
        }

        List<JourneyLeg> trimmed = TrimBoundaryStationWalks(rawLegs, meta);
        List<JourneyLeg> tripLegs = trimmed.Where(l => !l.IsTransfer).ToList();
        if (tripLegs.Count == 0) break;

        ushort depMinutes = tripLegs[0].DepartureTime;
        ushort arrMinutes = tripLegs[^1].ArrivalTime;
        int    transfers  = Math.Max(0, tripLegs.Count - 1);

        // If this journey arrives at the exact same minute as the previous one, replace it if strictly tighter (or skip if dominated)
        bool replaceLast = false;
        if (!arriveBy && journeyMeta.Count > 0 && journeyMeta[^1].Arr == arrMinutes) {
            if (depMinutes > journeyMeta[^1].Dep && transfers <= journeyMeta[^1].Transfers) {
                replaceLast = true;
            } else {
                searchTime = searchTime.Date.AddMinutes(depMinutes + 1);
                continue;
            }
        }

        (
            string? iredoFromZone,
            string? iredoToZone,
            string? iredoVisitedZones,
            int iredoDurationMinutes,
            IredoTariffResult? iredoTariff,
            IReadOnlyList<IredoTariffResult>? iredoTickets,
            string? iredoSplitStop,
            PidTariffResult? pidTariff,
            IdsJmkTariffResult? idsJmkTariff,
            string? idolFromZone,
            string? idolToZone,
            IReadOnlyList<string>? idolZones,
            IdolTariffResult? idolTariff,
            CdTariffResult? cdTariff,
            RegioJetQuerySpec? regioJetQuery,
            RegioJetTariffResult? regioJetTariff,
            string? tariffSplitStop
        ) = isCz
            ? ResolveTariffsFast(tripLegs, searchTime, ctx, meta, iredo, idol, rj)
            : (null, null, null, 0, null, null, null, null, null, null, null, null, null, null, null, null, null);

        object? delayWarning = BuildDelayTransferWarning(trimmed, searchTime, toStopIds, router, meta, liveDelays, options, ds.Code);
        FlixBusTariffResult? flixBusTariff = await LookupFlixForLegsAsync(tripLegs, searchTime);
        MhdTrutnovTariffResult? mhdTrutnovTariff = isCz ? MhdTrutnovTariffCalculator.Calculate(tripLegs, ctx, meta) : null;

        int searchDayDeltaMin = Math.Max(0, (searchTime.Date - initialSearchTime.Date).Days) * 1440;
        object journeyObj = new {
            departureTime = FormatMinutes((ushort)(depMinutes + searchDayDeltaMin)),
            arrivalTime = FormatMinutes((ushort)(arrMinutes + searchDayDeltaMin)),
            durationMinutes = arrMinutes - depMinutes,
            transfers,
            requiresRunning = false,
            requiresBike = false,
            delayWarning,
            iredoFromZone,
            iredoToZone,
            iredoVisitedZones,
            iredoDurationMinutes,
            iredoTariff,
            iredoTickets,
            iredoSplitStop,
            pidTariff,
            idsJmkTariff,
            idolFromZone,
            idolToZone,
            idolZones,
            idolTariff,
            cdTariff,
            regioJetQuery,
            regioJetTariff,
            flixBusTariff,
            mhdTrutnovTariff,
            tariffSplitStop,
            legs = trimmed.Select(leg => {
                StopMetadata ds = meta.GetStop(leg.DepartureStopId);
                StopMetadata as_ = meta.GetStop(leg.ArrivalStopId);
                TripMetadata? tr = leg.IsTransfer ? null : meta.GetTrip(leg.TripId);
                string legDateStr = searchTime.Date.AddDays(leg.DepartureTime / 1440).ToString("yyyy-MM-dd");
                LiveDelayReport? liveDelay = leg.IsTransfer ? null : liveDelays.TryGet(legDateStr, leg.TripId, dsCode);

                return new {
                    isTransfer = leg.IsTransfer,
                    isRunning = false,
                    isBike = false,
                    bikeInfo = (object?)null,
                    departureTime = FormatMinutes(leg.DepartureTime),
                    arrivalTime = FormatMinutes(leg.ArrivalTime),
                    durationMinutes = leg.ArrivalTime - leg.DepartureTime,
                    departureStop = new { index = ds.Index, name = ds.Name, latitude = ds.Latitude, longitude = ds.Longitude, zoneId = ds.ZoneId, platformCode = ds.PlatformCode },
                    arrivalStop = new { index = as_.Index, name = as_.Name, latitude = as_.Latitude, longitude = as_.Longitude, zoneId = as_.ZoneId, platformCode = as_.PlatformCode },
                    trip = tr is null ? null : new {
                        tripId = leg.TripId,
                        shortName = tr.Value.ShortName,
                        routeShortName = tr.Value.RouteShortName,
                        routeType = tr.Value.RouteType,
                        agencyName = tr.Value.AgencyName,
                        wheelchairAccessible = tr.Value.WheelchairAccessible,
                        attributes = tr.Value.Attributes,
                        headsign = tr.Value.Headsign,
                        routeId = tr.Value.RouteId,
                        liveDelaySeconds = liveDelay?.DelaySeconds,
                        liveDelayStopName = liveDelay?.StopName,
                        liveLatitude = liveDelay?.Latitude,
                        liveLongitude = liveDelay?.Longitude,
                        liveUpdatedAtUtc = liveDelay?.UpdatedAtUtc,
                        disruptions = isCz
                            ? disruptionsSvc.GetForTrip(tr.Value.RouteShortName, tr.Value.ShortName, tr.Value.AgencyName, tr.Value.Index)
                                .Select(d => new { id = d.Id, title = d.Title, description = d.Description, severity = d.Severity, source = d.Source, url = d.Url, isNad = d.IsNad, nadSections = d.NadSections is null ? null : d.NadSections.Select(ns => new { from = ns.From, to = ns.To }).ToList() })
                                .ToList()
                            : []
                    }
                };
            })
        };

        if (replaceLast) {
            journeys[^1]    = journeyObj;
            journeyMeta[^1] = (depMinutes, arrMinutes, transfers);
        } else {
            journeys.Add(journeyObj);
            journeyMeta.Add((depMinutes, arrMinutes, transfers));
        }

        if (arriveBy) {
            if (arrMinutes == 0) break;
            searchTime = searchTime.Date.AddMinutes(arrMinutes - 1);
        } else {
            searchTime = searchTime.Date.AddMinutes(depMinutes + 1);
        }
    }

    // Fewest-transfers / direct alternative: if all earliest-arrival results require >= 1 transfer,
    // also search for a direct (0-transfer) or strictly fewer-transfer journey and surface it alongside them.
    if (!arriveBy && viaStops.Count == 0 && journeyMeta.Count > 0) {
        int minTransfers = journeyMeta.Min(m => m.Transfers);
        if (minTransfers > 0) {
            List<JourneyLeg>? fewRaw = router.FindFewestTransfers(fromStopIds, toStopIds, initialSearchTime, minTransfers - 1, options);
            if (fewRaw is { Count: > 0 }) {
                List<JourneyLeg> fewTrimmed  = TrimBoundaryStationWalks(fewRaw, meta);
                List<JourneyLeg> fewTripLegs = fewTrimmed.Where(l => !l.IsTransfer).ToList();
                if (fewTripLegs.Count > 0) {
                    ushort fewDep = fewTripLegs[0].DepartureTime;
                    ushort fewArr = fewTripLegs[^1].ArrivalTime;
                    int    fewTr  = Math.Max(0, fewTripLegs.Count - 1);
                    bool   alreadyPresent = journeyMeta.Any(m => m.Dep == fewDep && m.Arr == fewArr && m.Transfers == fewTr);
                    if (fewTr < minTransfers && !alreadyPresent) {
                        (
                            string? fIredoFromZone, string? fIredoToZone, string? fIredoVisitedZones, int fIredoDurationMinutes,
                            IredoTariffResult? fIredoTariff, IReadOnlyList<IredoTariffResult>? fIredoTickets, string? fIredoSplitStop,
                            PidTariffResult? fPidTariff, IdsJmkTariffResult? fIdsJmkTariff,
                            string? fIdolFromZone, string? fIdolToZone, IReadOnlyList<string>? fIdolZones, IdolTariffResult? fIdolTariff,
                            CdTariffResult? fCdTariff, RegioJetQuerySpec? fRegioJetQuery, RegioJetTariffResult? fRegioJetTariff, string? fTariffSplitStop
                        ) = isCz
                            ? ResolveTariffsFast(fewTripLegs, initialSearchTime, ctx, meta, iredo, idol, rj)
                            : (null, null, null, 0, null, null, null, null, null, null, null, null, null, null, null, null, null);

                        object? fewDelayWarning = BuildDelayTransferWarning(fewTrimmed, initialSearchTime, toStopIds, router, meta, liveDelays, options, ds.Code);
                        FlixBusTariffResult? fFlixBusTariff = await LookupFlixForLegsAsync(fewTripLegs, initialSearchTime);
                        MhdTrutnovTariffResult? fMhdTrutnovTariff = isCz ? MhdTrutnovTariffCalculator.Calculate(fewTripLegs, ctx, meta) : null;

                        object fewJourneyObj = new {
                            departureTime = FormatMinutes(fewDep),
                            arrivalTime = FormatMinutes(fewArr),
                            durationMinutes = fewArr - fewDep,
                            transfers = fewTr,
                            requiresRunning = false,
                            requiresBike = false,
                            delayWarning = fewDelayWarning,
                            iredoFromZone = fIredoFromZone,
                            iredoToZone = fIredoToZone,
                            iredoVisitedZones = fIredoVisitedZones,
                            iredoDurationMinutes = fIredoDurationMinutes,
                            iredoTariff = fIredoTariff,
                            iredoTickets = fIredoTickets,
                            iredoSplitStop = fIredoSplitStop,
                            pidTariff = fPidTariff,
                            idsJmkTariff = fIdsJmkTariff,
                            idolFromZone = fIdolFromZone,
                            idolToZone = fIdolToZone,
                            idolZones = fIdolZones,
                            idolTariff = fIdolTariff,
                            cdTariff = fCdTariff,
                            regioJetQuery = fRegioJetQuery,
                            regioJetTariff = fRegioJetTariff,
                            flixBusTariff = fFlixBusTariff,
                            mhdTrutnovTariff = fMhdTrutnovTariff,
                            tariffSplitStop = fTariffSplitStop,
                            legs = fewTrimmed.Select(leg => {
                                StopMetadata ds = meta.GetStop(leg.DepartureStopId);
                                StopMetadata as_ = meta.GetStop(leg.ArrivalStopId);
                                TripMetadata? tr = leg.IsTransfer ? null : meta.GetTrip(leg.TripId);
                                string legDateStr = initialSearchTime.Date.AddDays(leg.DepartureTime / 1440).ToString("yyyy-MM-dd");
                                LiveDelayReport? liveDelay = leg.IsTransfer ? null : liveDelays.TryGet(legDateStr, leg.TripId, dsCode);

                                return new {
                                    isTransfer = leg.IsTransfer,
                                    isRunning = false,
                                    isBike = false,
                                    bikeInfo = (object?)null,
                                    departureTime = FormatMinutes(leg.DepartureTime),
                                    arrivalTime = FormatMinutes(leg.ArrivalTime),
                                    durationMinutes = leg.ArrivalTime - leg.DepartureTime,
                                    departureStop = new { index = ds.Index, name = ds.Name, latitude = ds.Latitude, longitude = ds.Longitude, zoneId = ds.ZoneId, platformCode = ds.PlatformCode },
                                    arrivalStop = new { index = as_.Index, name = as_.Name, latitude = as_.Latitude, longitude = as_.Longitude, zoneId = as_.ZoneId, platformCode = as_.PlatformCode },
                                    trip = tr is null ? null : new {
                                        tripId = tr.Value.Index,
                                        shortName = tr.Value.ShortName,
                                        routeShortName = tr.Value.RouteShortName,
                                        routeType = tr.Value.RouteType,
                                        agencyName = tr.Value.AgencyName,
                                        wheelchairAccessible = tr.Value.WheelchairAccessible,
                                        attributes = tr.Value.Attributes,
                                        headsign = tr.Value.Headsign,
                                        routeId = tr.Value.RouteId,
                                        liveDelaySeconds = liveDelay?.DelaySeconds,
                                        liveDelayStopName = liveDelay?.StopName,
                                        liveLatitude = liveDelay?.Latitude,
                                        liveLongitude = liveDelay?.Longitude,
                                        disruptions = isCz
                                            ? disruptionsSvc.GetForTrip(tr.Value.RouteShortName, tr.Value.ShortName, tr.Value.AgencyName, tr.Value.Index)
                                                .Select(d => new { id = d.Id, title = d.Title, description = d.Description, severity = d.Severity, source = d.Source, url = d.Url, isNad = d.IsNad, nadSections = d.NadSections is null ? null : d.NadSections.Select(ns => new { from = ns.From, to = ns.To }).ToList() })
                                                .ToList()
                                            : []
                                    }
                                };
                            })
                        };

                        int insertIdx = journeyMeta.FindIndex(m => m.Dep > fewDep);
                        if (insertIdx < 0) {
                            journeys.Add(fewJourneyObj);
                            journeyMeta.Add((fewDep, fewArr, fewTr));
                        } else {
                            journeys.Insert(insertIdx, fewJourneyObj);
                            journeyMeta.Insert(insertIdx, (fewDep, fewArr, fewTr));
                        }
                    }
                }
            }
        }
    }

    // "Během to stihneš": after normal walking speed, try normal jogging speed (~9 km/h, WalkSpeedFactor = 0.5)
    // and surface it at the top ONLY if running lets you arrive strictly earlier than walking.
    if (allowRunning && !arriveBy && viaStops.Count == 0 && !options.WheelchairAccessibleOnly && journeyMeta.Count > 0) {
        OpenTransit.Core.RouteOptions runOptions = options with {
            WalkSpeedFactor    = 0.5,
            MinTransferMinutes = Math.Min(options.MinTransferMinutes, 1)
        };
        List<JourneyLeg>? runRaw = router.FindEarliestArrival(fromStopIds, toStopIds, initialSearchTime, runOptions);
        if (runRaw is { Count: > 0 }) {
            List<JourneyLeg> runTrimmed  = TrimBoundaryStationWalks(runRaw, meta);
            List<JourneyLeg> runTripLegs = runTrimmed.Where(l => !l.IsTransfer).ToList();
            if (runTripLegs.Count > 0 && runTrimmed.Any(l => l.IsTransfer)) {
                ushort runDep = runTripLegs[0].DepartureTime;
                ushort runArr = runTripLegs[^1].ArrivalTime;
                int    runTr  = Math.Max(0, runTripLegs.Count - 1);
                if (runArr < journeyMeta.Min(m => m.Arr)) {
                    (
                        string? rIredoFromZone, string? rIredoToZone, string? rIredoVisitedZones, int rIredoDurationMinutes,
                        IredoTariffResult? rIredoTariff, IReadOnlyList<IredoTariffResult>? rIredoTickets, string? rIredoSplitStop,
                        PidTariffResult? rPidTariff, IdsJmkTariffResult? rIdsJmkTariff,
                        string? rIdolFromZone, string? rIdolToZone, IReadOnlyList<string>? rIdolZones, IdolTariffResult? rIdolTariff,
                        CdTariffResult? rCdTariff, RegioJetQuerySpec? rRegioJetQuery, RegioJetTariffResult? rRegioJetTariff, string? rTariffSplitStop
                    ) = isCz
                        ? ResolveTariffsFast(runTripLegs, initialSearchTime, ctx, meta, iredo, idol, rj)
                        : (null, null, null, 0, null, null, null, null, null, null, null, null, null, null, null, null, null);

                    var runLegsResolved = new List<(JourneyLeg Leg, bool NeedsRun, int DisplayDurationMin, ushort DisplayArrivalTime)>(runTrimmed.Count);
                    bool anyLegNeedsRun = false;
                    ReadOnlySpan<Stop> allStopsSpan = ctx.Stops.Span;
                    ReadOnlySpan<Transfer> allTransfersSpan = ctx.Transfers.Span;

                    for (int ri = 0; ri < runTrimmed.Count; ri++) {
                        JourneyLeg rLeg = runTrimmed[ri];
                        if (!rLeg.IsTransfer) {
                            runLegsResolved.Add((rLeg, false, rLeg.ArrivalTime - rLeg.DepartureTime, rLeg.ArrivalTime));
                            continue;
                        }

                        int runDur = Math.Max(1, rLeg.ArrivalTime - rLeg.DepartureTime);
                        int normalWalkMin = runDur * 2;
                        if (rLeg.DepartureStopId < allStopsSpan.Length) {
                            Stop st = allStopsSpan[(int)rLeg.DepartureStopId];
                            int endOff = (int)st.TransferOffset + st.TransferCount;
                            for (int ti = (int)st.TransferOffset; ti < endOff && ti < allTransfersSpan.Length; ti++) {
                                if (allTransfersSpan[ti].TargetStopId == rLeg.ArrivalStopId) {
                                    normalWalkMin = allTransfersSpan[ti].DurationMinutes;
                                    break;
                                }
                            }
                        }

                        int availableMin = (ri + 1 < runTrimmed.Count)
                            ? (runTrimmed[ri + 1].DepartureTime - rLeg.DepartureTime)
                            : int.MaxValue;

                        // Only require running on THIS transfer if normal walking genuinely misses the next departure
                        bool needsRun = normalWalkMin > availableMin;
                        if (needsRun) {
                            anyLegNeedsRun = true;
                            runLegsResolved.Add((rLeg, true, runDur, rLeg.ArrivalTime));
                        } else {
                            ushort normArr = (ushort)Math.Min(ushort.MaxValue, rLeg.DepartureTime + normalWalkMin);
                            runLegsResolved.Add((rLeg, false, normalWalkMin, normArr));
                        }
                    }

                    FlixBusTariffResult? rFlixBusTariff = await LookupFlixForLegsAsync(runTripLegs, initialSearchTime);
                    MhdTrutnovTariffResult? rMhdTrutnovTariff = isCz ? MhdTrutnovTariffCalculator.Calculate(runTripLegs, ctx, meta) : null;

                    object runJourneyObj = new {
                        departureTime = FormatMinutes(runDep),
                        arrivalTime = FormatMinutes(runArr),
                        durationMinutes = runArr - runDep,
                        transfers = runTr,
                        requiresRunning = anyLegNeedsRun,
                        requiresBike = false,
                        iredoFromZone = rIredoFromZone,
                        iredoToZone = rIredoToZone,
                        iredoVisitedZones = rIredoVisitedZones,
                        iredoDurationMinutes = rIredoDurationMinutes,
                        iredoTariff = rIredoTariff,
                        iredoTickets = rIredoTickets,
                        iredoSplitStop = rIredoSplitStop,
                        pidTariff = rPidTariff,
                        idsJmkTariff = rIdsJmkTariff,
                        idolFromZone = rIdolFromZone,
                        idolToZone = rIdolToZone,
                        idolZones = rIdolZones,
                        idolTariff = rIdolTariff,
                        cdTariff = rCdTariff,
                        regioJetQuery = rRegioJetQuery,
                        regioJetTariff = rRegioJetTariff,
                        flixBusTariff = rFlixBusTariff,
                        mhdTrutnovTariff = rMhdTrutnovTariff,
                        tariffSplitStop = rTariffSplitStop,
                        legs = runLegsResolved.Select(entry => {
                            JourneyLeg leg = entry.Leg;
                            StopMetadata ds = meta.GetStop(leg.DepartureStopId);
                            StopMetadata as_ = meta.GetStop(leg.ArrivalStopId);
                            TripMetadata? tr = leg.IsTransfer ? null : meta.GetTrip(leg.TripId);
                            string legDateStr = initialSearchTime.Date.AddDays(leg.DepartureTime / 1440).ToString("yyyy-MM-dd");
                            LiveDelayReport? liveDelay = leg.IsTransfer ? null : liveDelays.TryGet(legDateStr, leg.TripId, dsCode);

                            return new {
                                isTransfer = leg.IsTransfer,
                                isRunning = entry.NeedsRun,
                                isBike = false,
                                bikeInfo = (object?)null,
                                departureTime = FormatMinutes(leg.DepartureTime),
                                arrivalTime = FormatMinutes(entry.DisplayArrivalTime),
                                durationMinutes = entry.DisplayDurationMin,
                                departureStop = new { index = ds.Index, name = ds.Name, latitude = ds.Latitude, longitude = ds.Longitude, zoneId = ds.ZoneId, platformCode = ds.PlatformCode },
                                arrivalStop = new { index = as_.Index, name = as_.Name, latitude = as_.Latitude, longitude = as_.Longitude, zoneId = as_.ZoneId, platformCode = as_.PlatformCode },
                                trip = tr is null ? null : new {
                                    tripId = leg.TripId,
                                    shortName = tr.Value.ShortName,
                                    routeShortName = tr.Value.RouteShortName,
                                    routeType = tr.Value.RouteType,
                                    agencyName = tr.Value.AgencyName,
                                    wheelchairAccessible = tr.Value.WheelchairAccessible,
                                    attributes = tr.Value.Attributes,
                                    headsign = tr.Value.Headsign,
                                    routeId = tr.Value.RouteId,
                                    liveDelaySeconds = liveDelay?.DelaySeconds,
                                    liveDelayStopName = liveDelay?.StopName,
                                    liveLatitude = liveDelay?.Latitude,
                                    liveLongitude = liveDelay?.Longitude,
                                    liveUpdatedAtUtc = liveDelay?.UpdatedAtUtc,
                                    disruptions = isCz
                                        ? disruptionsSvc.GetForTrip(tr.Value.RouteShortName, tr.Value.ShortName, tr.Value.AgencyName, tr.Value.Index)
                                            .Select(d => new { id = d.Id, title = d.Title, description = d.Description, severity = d.Severity, source = d.Source, url = d.Url, isNad = d.IsNad, nadSections = d.NadSections is null ? null : d.NadSections.Select(ns => new { from = ns.From, to = ns.To }).ToList() })
                                            .ToList()
                                        : []
                                }
                            };
                        })
                    };
                    journeys.Insert(0, runJourneyObj);
                }
            }
        }
    }

    // Shared bike / scooter pass (Nextbike, Lime, Voi, Velospot, Vel'OH!, Donkey Republic, Dott, Dublinbikes, Check):
    // check if riding a public bike/scooter (up to 4.5 km) across a transfer hub catches a strictly earlier arrival.
    if (allowBikes && !arriveBy && !options.WheelchairAccessibleOnly && mobility.StationCount > 0 && journeyMeta.Count > 0) {
        ushort bestArrSoFar = journeyMeta[0].Arr;
        BikeAssistedResult? bikeRes = BikeTransferHelper.FindBikeAssistedJourney(
            from, to, viaStops, fromStopIds, toStopIds,
            initialSearchTime, bestArrSoFar, options,
            router, stopIndex, meta, mobility,
            legs => TrimBoundaryStationWalks(legs, meta));
        if (bikeRes is not null) {
            List<JourneyLeg> bikeTripLegs = bikeRes.Legs.Where(l => !l.IsTransfer).ToList();
            if (bikeTripLegs.Count > 0) {
                ushort bDep = bikeTripLegs[0].DepartureTime;
                ushort bArr = bikeTripLegs[^1].ArrivalTime;
                int    bTr  = Math.Max(0, bikeTripLegs.Count - 1);
                (
                    string? bIredoFromZone, string? bIredoToZone, string? bIredoVisitedZones, int bIredoDurationMinutes,
                    IredoTariffResult? bIredoTariff, IReadOnlyList<IredoTariffResult>? bIredoTickets, string? bIredoSplitStop,
                    PidTariffResult? bPidTariff, IdsJmkTariffResult? bIdsJmkTariff,
                    string? bIdolFromZone, string? bIdolToZone, IReadOnlyList<string>? bIdolZones, IdolTariffResult? bIdolTariff,
                    CdTariffResult? bCdTariff, RegioJetQuerySpec? bRegioJetQuery, RegioJetTariffResult? bRegioJetTariff, string? bTariffSplitStop
                ) = ResolveTariffsFast(bikeTripLegs, initialSearchTime, ctx, meta, iredo, idol, rj);

                FlixBusTariffResult? bFlixBusTariff = await LookupFlixForLegsAsync(bikeTripLegs, initialSearchTime);
                MhdTrutnovTariffResult? bMhdTrutnovTariff = isCz ? MhdTrutnovTariffCalculator.Calculate(bikeTripLegs, ctx, meta) : null;

                object bikeJourneyObj = new {
                    departureTime = FormatMinutes(bDep),
                    arrivalTime = FormatMinutes(bArr),
                    durationMinutes = bArr - bDep,
                    transfers = bTr,
                    requiresRunning = false,
                    requiresBike = true,
                    iredoFromZone = bIredoFromZone,
                    iredoToZone = bIredoToZone,
                    iredoVisitedZones = bIredoVisitedZones,
                    iredoDurationMinutes = bIredoDurationMinutes,
                    iredoTariff = bIredoTariff,
                    iredoTickets = bIredoTickets,
                    iredoSplitStop = bIredoSplitStop,
                    pidTariff = bPidTariff,
                    idsJmkTariff = bIdsJmkTariff,
                    idolFromZone = bIdolFromZone,
                    idolToZone = bIdolToZone,
                    idolZones = bIdolZones,
                    idolTariff = bIdolTariff,
                    cdTariff = bCdTariff,
                    regioJetQuery = bRegioJetQuery,
                    regioJetTariff = bRegioJetTariff,
                    flixBusTariff = bFlixBusTariff,
                    mhdTrutnovTariff = bMhdTrutnovTariff,
                    tariffSplitStop = bTariffSplitStop,
                    legs = bikeRes.Legs.Select((leg, legIdx) => {
                        StopMetadata ds = meta.GetStop(leg.DepartureStopId);
                        StopMetadata as_ = meta.GetStop(leg.ArrivalStopId);
                        TripMetadata? tr = leg.IsTransfer ? null : meta.GetTrip(leg.TripId);
                        string legDateStr = initialSearchTime.Date.AddDays(leg.DepartureTime / 1440).ToString("yyyy-MM-dd");
                        LiveDelayReport? liveDelay = leg.IsTransfer ? null : liveDelays.TryGet(legDateStr, leg.TripId, dsCode);
                        bool isBikeLeg = legIdx == bikeRes.BikeLegIndex;

                        return new {
                            isTransfer = leg.IsTransfer,
                            isRunning = false,
                            isBike = isBikeLeg,
                            bikeInfo = isBikeLeg ? new {
                                provider = bikeRes.Provider,
                                startStation = bikeRes.StartStation,
                                startStationMeters = bikeRes.StartStationMeters,
                                bikesAvailable = bikeRes.BikesAvailable,
                                endStation = bikeRes.EndStation,
                                endStationMeters = bikeRes.EndStationMeters,
                                distanceMeters = bikeRes.DistanceMeters
                            } : (object?)null,
                            departureTime = FormatMinutes(leg.DepartureTime),
                            arrivalTime = FormatMinutes(leg.ArrivalTime),
                            durationMinutes = leg.ArrivalTime - leg.DepartureTime,
                            departureStop = new { index = ds.Index, name = ds.Name, latitude = ds.Latitude, longitude = ds.Longitude, zoneId = ds.ZoneId, platformCode = ds.PlatformCode },
                            arrivalStop = new { index = as_.Index, name = as_.Name, latitude = as_.Latitude, longitude = as_.Longitude, zoneId = as_.ZoneId, platformCode = as_.PlatformCode },
                            trip = tr is null ? null : new {
                                tripId = leg.TripId,
                                shortName = tr.Value.ShortName,
                                routeShortName = tr.Value.RouteShortName,
                                routeType = tr.Value.RouteType,
                                agencyName = tr.Value.AgencyName,
                                wheelchairAccessible = tr.Value.WheelchairAccessible,
                                attributes = tr.Value.Attributes,
                                headsign = tr.Value.Headsign,
                                routeId = tr.Value.RouteId,
                                liveDelaySeconds = liveDelay?.DelaySeconds,
                                liveDelayStopName = liveDelay?.StopName,
                                liveLatitude = liveDelay?.Latitude,
                                liveLongitude = liveDelay?.Longitude,
                                liveUpdatedAtUtc = liveDelay?.UpdatedAtUtc
                            }
                        };
                    })
                };
                journeys.Insert(0, bikeJourneyObj);
            }
        }
    }

    sw.Stop();
    string originName = stopIndex.GetDisplayName(from);
    string targetName = stopIndex.GetDisplayName(to);

    return Results.Ok(new {
        origin = new { index = from, name = originName },
        target = new { index = to, name = targetName },
        queryMs = Math.Round(sw.Elapsed.TotalMilliseconds, 2),
        journeys
    });
});

app.Run();

static List<JourneyLeg>? RouteWithVias(
    uint                          from,
    uint                          to,
    List<uint>                    viaStops,
    DateTime                      anchorTime,
    bool                          arriveBy,
    OpenTransit.Core.RouteOptions options,
    ConnectionScanRouter          router,
    StopSearchIndex               stopIndex,
    MetadataContext               meta
) {
    List<uint> waypoints = new(viaStops.Count + 2) { from };
    waypoints.AddRange(viaStops);
    waypoints.Add(to);

    if (!arriveBy) {
        List<JourneyLeg> combined = [ ];
        DateTime         curTime  = anchorTime;

        for (int i = 0; i < waypoints.Count - 1; i++) {
            IReadOnlyList<uint> segOrigins = combined.Count > 0
                ? [ combined[^1].ArrivalStopId ]
                : stopIndex.ResolveStopIds(waypoints[i]);
            List<JourneyLeg>? seg = router.FindEarliestArrival(
                segOrigins,
                stopIndex.ResolveStopIds(waypoints[i + 1]),
                curTime, options);
            if (seg is null || seg.Count == 0) return null;

            List<JourneyLeg> trimmed = TrimBoundaryStationWalks(seg, meta);
            if (trimmed.Count == 0) continue;

            if (combined.Count > 0) {
                ushort prevArr  = combined[^1].ArrivalTime;
                ushort nextDep  = trimmed[0].DepartureTime;
                uint   prevStop = combined[^1].ArrivalStopId;
                uint   nextStop = trimmed[0].DepartureStopId;
                if (nextDep > prevArr && prevStop != nextStop && !trimmed[0].IsTransfer) {
                    combined.Add(new(prevStop, nextStop, prevArr, nextDep, uint.MaxValue, IsTransfer: true));
                }
            }

            combined.AddRange(trimmed);
            ushort segArr = trimmed[^1].ArrivalTime;
            curTime = anchorTime.Date.AddMinutes(segArr + options.MinTransferMinutes);
        }

        return combined;
    }
    else {
        List<List<JourneyLeg>> segments = [ ];
        DateTime               curTime  = anchorTime;

        for (int i = waypoints.Count - 2; i >= 0; i--) {
            IReadOnlyList<uint> segTargets = segments.Count > 0
                ? [ segments[^1][0].DepartureStopId ]
                : stopIndex.ResolveStopIds(waypoints[i + 1]);
            List<JourneyLeg>? seg = router.FindLatestDeparture(
                stopIndex.ResolveStopIds(waypoints[i]),
                segTargets,
                curTime, options);
            if (seg is null || seg.Count == 0) return null;

            List<JourneyLeg> trimmed = TrimBoundaryStationWalks(seg, meta);
            if (trimmed.Count == 0) continue;

            segments.Add(trimmed);
            ushort segDep = trimmed[0].DepartureTime;
            int    nextMin = Math.Max(0, segDep - options.MinTransferMinutes);
            curTime = anchorTime.Date.AddMinutes(nextMin);
        }

        segments.Reverse();
        List<JourneyLeg> combined = [ ];
        foreach (List<JourneyLeg> seg in segments) {
            if (combined.Count > 0) {
                ushort prevArr  = combined[^1].ArrivalTime;
                ushort nextDep  = seg[0].DepartureTime;
                uint   prevStop = combined[^1].ArrivalStopId;
                uint   nextStop = seg[0].DepartureStopId;
                if (nextDep > prevArr && prevStop != nextStop && !seg[0].IsTransfer) {
                    combined.Add(new(prevStop, nextStop, prevArr, nextDep, uint.MaxValue, IsTransfer: true));
                }
            }
            combined.AddRange(seg);
        }

        return combined;
    }
}

static string FormatMinutes(ushort totalMinutes) {
    int mins = totalMinutes % 1440;
    int days = totalMinutes / 1440;
    return days > 0 ? $"{mins / 60:D2}:{mins % 60:D2} (+{days}d)" : $"{mins / 60:D2}:{mins % 60:D2}";
}

static DateTime GetPragueNow() {
    TimeZoneInfo tz = TimeZoneInfo.TryFindSystemTimeZoneById("Europe/Prague", out TimeZoneInfo? prague)
        ? prague
        : (TimeZoneInfo.TryFindSystemTimeZoneById("Central Europe Standard Time", out TimeZoneInfo? cest) ? cest : TimeZoneInfo.Local);
    return TimeZoneInfo.ConvertTimeFromUtc(DateTime.UtcNow, tz);
}

static List<JourneyLeg> TrimBoundaryStationWalks(List<JourneyLeg> legs, MetadataContext meta) {
    int start = 0;
    int end   = legs.Count - 1;

    if (start <= end && legs[start].IsTransfer) {
        StopMetadata a = meta.GetStop(legs[start].DepartureStopId);
        StopMetadata b = meta.GetStop(legs[start].ArrivalStopId);
        if (a.Name == b.Name) start++;
    }

    if (end >= start && legs[end].IsTransfer) {
        StopMetadata a = meta.GetStop(legs[end].DepartureStopId);
        StopMetadata b = meta.GetStop(legs[end].ArrivalStopId);
        if (a.Name == b.Name) end--;
    }

    return start > end ? [ ] : legs.GetRange(start, end - start + 1);
}

static object? BuildDelayTransferWarning(
    List<JourneyLeg>     legs,
    DateTime             searchTime,
    IReadOnlyList<uint>  toStopIds,
    ConnectionScanRouter router,
    MetadataContext      meta,
    LiveDelayStore       liveDelays,
    OpenTransit.Core.RouteOptions options,
    string               countryCode = "cz"
) {
    // Walk through consecutive transit legs and check if live delay on leg i breaks transfer to leg i+1
    for (int i = 0; i < legs.Count; i++) {
        if (legs[i].IsTransfer) continue;
        JourneyLeg curr = legs[i];
        string currDate = searchTime.Date.AddDays(curr.DepartureTime / 1440).ToString("yyyy-MM-dd");
        LiveDelayReport? currDelay = liveDelays.TryGet(currDate, curr.TripId, countryCode);
        int currDelayMin = currDelay is not null ? (int)Math.Round(currDelay.DelaySeconds / 60.0) : 0;
        if (currDelayMin <= 0) continue;

        // Find next transit leg and any intervening walk duration
        int walkMin = 0;
        int nextIdx = -1;
        for (int j = i + 1; j < legs.Count; j++) {
            if (legs[j].IsTransfer) {
                walkMin += Math.Max(0, legs[j].ArrivalTime - legs[j].DepartureTime);
            } else {
                nextIdx = j;
                break;
            }
        }
        if (nextIdx < 0) continue;

        JourneyLeg next = legs[nextIdx];
        string nextDate = searchTime.Date.AddDays(next.DepartureTime / 1440).ToString("yyyy-MM-dd");
        LiveDelayReport? nextDelay = liveDelays.TryGet(nextDate, next.TripId, countryCode);
        int nextDelayMin = nextDelay is not null ? (int)Math.Round(nextDelay.DelaySeconds / 60.0) : 0;

        int adjArr = curr.ArrivalTime + currDelayMin;
        int adjDep = next.DepartureTime + Math.Max(0, nextDelayMin);
        int reqMargin = Math.Max(walkMin, 1);

        if (adjArr + reqMargin > adjDep) {
            TripMetadata currTr = meta.GetTrip(curr.TripId);
            TripMetadata nextTr = meta.GetTrip(next.TripId);
            StopMetadata xferStop = meta.GetStop(curr.ArrivalStopId);
            string currLine = !string.IsNullOrWhiteSpace(currTr.RouteShortName) ? currTr.RouteShortName : currTr.ShortName;
            string nextLine = !string.IsNullOrWhiteSpace(nextTr.RouteShortName) ? nextTr.RouteShortName : nextTr.ShortName;

            // Compute next reachable alternative from transfer stop at delayed arrival time
            object? altObj = null;
            try {
                DateTime altStart = searchTime.Date.AddMinutes(adjArr + Math.Max(1, options.MinTransferMinutes));
                List<JourneyLeg>? altLegs = router.FindEarliestArrival([ curr.ArrivalStopId ], toStopIds, altStart, options);
                if (altLegs is { Count: > 0 }) {
                    List<JourneyLeg> altTrimmed = TrimBoundaryStationWalks(altLegs, meta);
                    JourneyLeg? firstAltTrip = altTrimmed.FirstOrDefault(l => !l.IsTransfer);
                    if (altTrimmed.Count > 0 && firstAltTrip is { TripId: > 0 } || altTrimmed.Any(l => !l.IsTransfer)) {
                        JourneyLeg ft = altTrimmed.First(l => !l.IsTransfer);
                        TripMetadata ftMeta = meta.GetTrip(ft.TripId);
                        string altLine = !string.IsNullOrWhiteSpace(ftMeta.RouteShortName) ? ftMeta.RouteShortName : ftMeta.ShortName;
                        altObj = new {
                            line = altLine,
                            headsign = ftMeta.Headsign,
                            departureTime = FormatMinutes(altTrimmed[0].DepartureTime),
                            arrivalTime = FormatMinutes(altTrimmed[^1].ArrivalTime),
                            durationMinutes = altTrimmed[^1].ArrivalTime - altTrimmed[0].DepartureTime
                        };
                    }
                }
            } catch { }

            return new {
                missedLine = currLine,
                nextLine,
                delayMinutes = currDelayMin,
                transferStop = xferStop.Name,
                message = $"Ohrožený přestup v {xferStop.Name}: {currLine} má +{currDelayMin} min zpoždění (návazný spoj {nextLine} pravděpodobně ujede).",
                alternative = altObj
            };
        }
    }
    return null;
}

static List<(StopMetadata Stop, ushort Time)> ExpandJourneyStops(
    List<JourneyLeg> tripLegs,
    TimetableContext ctx,
    MetadataContext  meta
) {
    HashSet<uint> neededTrips = tripLegs.Select(l => l.TripId).ToHashSet();
    Dictionary<uint, List<Connection>> byTrip = new();
    ReadOnlySpan<Connection> connections = ctx.Connections.Span;

    for (int i = 0; i < connections.Length; i++) {
        uint tid = connections[i].TripId;
        if (!neededTrips.Contains(tid)) continue;
        if (!byTrip.TryGetValue(tid, out List<Connection>? list)) {
            list = [ ];
            byTrip[tid] = list;
        }
        list.Add(connections[i]);
    }

    foreach (List<Connection> list in byTrip.Values) {
        list.Sort((a, b) => a.DepartureTime.CompareTo(b.DepartureTime));
    }

    List<(StopMetadata Stop, ushort Time)> result = [ ];
    foreach (JourneyLeg leg in tripLegs) {
        if (!byTrip.TryGetValue(leg.TripId, out List<Connection>? conns)) {
            result.Add((meta.GetStop(leg.DepartureStopId), leg.DepartureTime));
            result.Add((meta.GetStop(leg.ArrivalStopId), leg.ArrivalTime));
            continue;
        }

        int startIdx = conns.FindIndex(c => c.DepartureStopId == leg.DepartureStopId && c.DepartureTime == leg.DepartureTime);
        int endIdx   = startIdx >= 0
            ? conns.FindIndex(startIdx, c => c.ArrivalStopId == leg.ArrivalStopId && c.ArrivalTime == leg.ArrivalTime)
            : -1;

        if (startIdx >= 0 && endIdx >= startIdx) {
            result.Add((meta.GetStop(conns[startIdx].DepartureStopId), conns[startIdx].DepartureTime));
            for (int i = startIdx; i <= endIdx; i++) {
                result.Add((meta.GetStop(conns[i].ArrivalStopId), conns[i].ArrivalTime));
            }
        } else {
            result.Add((meta.GetStop(leg.DepartureStopId), leg.DepartureTime));
            result.Add((meta.GetStop(leg.ArrivalStopId), leg.ArrivalTime));
        }
    }

    return result;
}

static (
    string?                           IredoFromZone,
    string?                           IredoToZone,
    string?                           IredoVisitedZones,
    int                               IredoDurationMinutes,
    IredoTariffResult?                IredoTariff,
    IReadOnlyList<IredoTariffResult>? IredoTickets,
    string?                           IredoSplitStop,
    PidTariffResult?                  PidTariff,
    IdsJmkTariffResult?               IdsJmkTariff,
    string?                           IdolFromZone,
    string?                           IdolToZone,
    IReadOnlyList<string>?            IdolZones,
    IdolTariffResult?                 IdolTariff,
    CdTariffResult?                   CdTariff,
    RegioJetQuerySpec?                RegioJetQuery,
    RegioJetTariffResult?             RegioJetTariff,
    string?                           SplitStopName
) ResolveTariffsFast(
    List<JourneyLeg>     tripLegs,
    DateTime             searchDate,
    TimetableContext     ctx,
    MetadataContext      meta,
    IredoTariffClient    iredo,
    IdolTariffClient     idol,
    RegioJetTariffClient rj
) {
    List<(StopMetadata Stop, ushort Time)> stops = ExpandJourneyStops(tripLegs, ctx, meta);
    if (stops.Count < 2) return (null, null, null, 0, null, null, null, null, null, null, null, null, null, null, null, null, null);

    IdsJmkTariffResult? idsJmk = IdsJmkTariffCalculator.CalculateForStops(stops);
    CdTariffResult?     cdRes  = CdTariffCalculator.CalculateForJourney(tripLegs, stops, meta);

    RegioJetQuerySpec?    rjQuery = null;
    RegioJetTariffResult? rjRes   = null;
    foreach (JourneyLeg leg in tripLegs) {
        TripMetadata tr = meta.GetTrip(leg.TripId);
        if (tr.AgencyName.Contains("RegioJet", StringComparison.OrdinalIgnoreCase)) {
            StopMetadata rjFrom  = meta.GetStop(leg.DepartureStopId);
            StopMetadata rjTo    = meta.GetStop(leg.ArrivalStopId);
            DateTime     legDate = searchDate.Date.AddDays(leg.DepartureTime / 1440);
            string       dateStr = legDate.ToString("yyyy-MM-dd");
            string       timeStr = FormatMinutes(leg.DepartureTime);
            rjQuery = new(rjFrom.Index, rjTo.Index, rjFrom.Name, rjTo.Name, dateStr, timeStr);
            rjRes   = rj.TryGetCached(rjFrom, rjTo, dateStr, timeStr);
            break;
        }
    }
    List<string> idolTraversed = stops
        .Select(s => IdolTariffClient.ExtractIdolZoneCode(s.Stop))
        .Where(z => z is not null)
        .Select(z => z!)
        .Distinct()
        .ToList();
    string? idolFrom   = idolTraversed.Count >= 1 ? idolTraversed[0] : null;
    string? idolTo     = idolTraversed.Count >= 1 ? idolTraversed[^1] : null;
    IdolTariffResult? cachedIdol = (idolFrom is not null && idolTo is not null)
        ? idol.TryGetCachedTariff(idolFrom, idolTo)
        : null;

    var stopZones = stops.Select(s => (
        s.Stop,
        s.Time,
        Iredo: IredoTariffClient.ExtractIredoZoneCode(s.Stop),
        Pid: PidTariffCalculator.ExtractPidZones(s.Stop)
    )).ToList();

    bool hasIredoOnly = stopZones.Any(x => x.Iredo is not null && x.Pid.Count == 0);
    bool hasPidOnly   = stopZones.Any(x => x.Iredo is null && x.Pid.Count > 0);
    var  overlaps     = stopZones.Select((x, idx) => (x, idx))
                                 .Where(t => t.x.Iredo is not null && t.x.Pid.Count > 0)
                                 .ToList();

    // Dual-system journey (e.g. IREDO -> overlap -> PID) — 0 ms cache-only, never blocks /api/routes!
    if (hasIredoOnly && hasPidOnly && overlaps.Count > 0) {
        int firstIredoIdx = stopZones.FindIndex(x => x.Iredo is not null);
        int firstPidIdx   = stopZones.FindIndex(x => x.Pid.Count > 0);
        bool iredoFirst   = firstIredoIdx <= firstPidIdx;

        string? fixedIredoZone = iredoFirst
            ? stopZones[firstIredoIdx].Iredo
            : stopZones.LastOrDefault(x => x.Iredo is not null).Iredo;

        if (fixedIredoZone is not null) {
            var bestOv = overlaps.Select(ov => {
                string fromIr = iredoFirst ? fixedIredoZone : ov.x.Iredo!;
                string toIr   = iredoFirst ? ov.x.Iredo! : fixedIredoZone;
                IredoTariffResult? cachedIr = iredo.TryGetCachedTariff(fromIr, toIr);
                var pidSlice = iredoFirst ? stops.Skip(ov.idx).ToList() : stops.Take(ov.idx + 1).ToList();
                PidTariffResult? pid = CalculatePidFromStops(pidSlice);
                decimal pidP = pid?.Fares.FirstOrDefault().AppPriceCzk ?? decimal.MaxValue;
                decimal irP  = cachedIr?.Fares.FirstOrDefault().CardPriceCzk ?? 0m;
                return (ov.x.Stop.Name, fromIr, toIr, cachedIr, pid, score: pidP + irP);
            }).OrderBy(x => x.score).First();

            if (bestOv.cachedIr is null) {
                string f = bestOv.fromIr, t = bestOv.toIr;
                _ = Task.Run(async () => { try { await iredo.GetTariffByZoneCodesAsync(f, t, CancellationToken.None); } catch { } });
            }
            IReadOnlyList<IredoTariffResult>? dualTickets = bestOv.cachedIr is not null ? [ bestOv.cachedIr ] : null;
            return (bestOv.fromIr, bestOv.toIr, null, 0, bestOv.cachedIr, dualTickets, null, bestOv.pid, idsJmk, idolFrom, idolTo, idolTraversed, cachedIdol, cdRes, rjQuery, rjRes, bestOv.Name);
        }
    }

    // Single-system or independent spans — 0 ms cache-only!
    // Exclude MHD Trutnov legs from IREDO single-ticket calculation so pure MHD Trutnov rides show MHD Trutnov (8/10 Kč) instead of IREDO 400→400.
    List<JourneyLeg> nonMhdTrutnovLegs = tripLegs.Where(l => !MhdTrutnovTariffCalculator.IsMhdTrutnovLeg(l, meta)).ToList();
    List<(StopMetadata Stop, ushort Time)> iredoSourceStops = nonMhdTrutnovLegs.Count == tripLegs.Count
        ? stops
        : (nonMhdTrutnovLegs.Count > 0 ? ExpandJourneyStops(nonMhdTrutnovLegs, ctx, meta) : [ ]);
    var iredoStops = iredoSourceStops
        .Select(s => (s.Stop, s.Time, Zone: IredoTariffClient.ExtractIredoZoneCode(s.Stop)))
        .Where(x => x.Zone is not null)
        .Select(x => (x.Stop, x.Time, Zone: x.Zone!))
        .ToList();
    string? iredoFrom = iredoStops.Count > 0 ? iredoStops[0].Zone : null;
    string? iredoTo   = iredoStops.Count > 0 ? iredoStops[^1].Zone : null;
    int iredoDurMin   = iredoStops.Count >= 2 ? Math.Max(0, iredoStops[^1].Time - iredoStops[0].Time) : 0;
    List<string> iredoZoneSeq = CompressConsecutiveZones(iredoStops.Select(s => s.Zone));
    string? iredoVisited = iredoZoneSeq.Count > 2 ? string.Join(',', iredoZoneSeq) : null;

    IredoTariffResult? iredoPrimary = null;
    IReadOnlyList<IredoTariffResult>? iredoTickets = null;
    string? iredoSplitStop = null;
    if (iredoFrom is not null && iredoTo is not null) {
        string splitCacheKey = $"{iredoFrom}:{iredoTo}:{iredoVisited ?? ""}:{iredoDurMin / 30}";
        if (IredoSplitCache.TryGetValue(splitCacheKey, out var cachedSplit, out bool isSplitStale)) {
            iredoPrimary   = cachedSplit.Primary;
            iredoTickets   = cachedSplit.Tickets;
            iredoSplitStop = cachedSplit.SplitStop;
            if (isSplitStale && IredoSplitCache.TryStartRefresh(splitCacheKey)) {
                var stopsCopy = iredoStops.ToList();
                _ = Task.Run(async () => {
                    try {
                        IredoTariffClient bgIredo = new();
                        var res = await ResolveIredoTicketsAsync(stopsCopy, bgIredo, CancellationToken.None, forceRefresh: true);
                        if (res.Primary is not null && res.AllZonesResolved) {
                            IredoSplitCache.Set(splitCacheKey, (res.Primary, res.Tickets, res.SplitStopName));
                        }
                    } catch { } finally {
                        IredoSplitCache.EndRefresh(splitCacheKey);
                    }
                });
            }
        } else {
            // Only return cached single tariff if no split check is needed; otherwise let client fetch async & warm in background
            IredoTariffResult? cachedSingle = iredo.TryGetCachedTariff(iredoFrom, iredoTo);
            bool mightNeedSplit = iredoZoneSeq.Count > 2 || iredoDurMin > 60;
            if (cachedSingle is not null && !mightNeedSplit) {
                iredoPrimary = cachedSingle;
                iredoTickets = [ cachedSingle ];
            } else {
                // Fire-and-forget background warmup so async /api/iredo-tariff returns fast!
                var stopsCopy = iredoStops.ToList();
                _ = Task.Run(async () => {
                    try {
                        IredoTariffClient bgIredo = new();
                        var res = await ResolveIredoTicketsAsync(stopsCopy, bgIredo, CancellationToken.None);
                        if (res.Primary is not null && res.AllZonesResolved) {
                            IredoSplitCache.Set(splitCacheKey, (res.Primary, res.Tickets, res.SplitStopName));
                        }
                    } catch { }
                });
            }
        }
    }

    PidTariffResult? pidRes = CalculatePidFromStops(stops);
    return (iredoFrom, iredoTo, iredoVisited, iredoDurMin, iredoPrimary, iredoTickets, iredoSplitStop, pidRes, idsJmk, idolFrom, idolTo, idolTraversed, cachedIdol, cdRes, rjQuery, rjRes, null);
}

static List<string> CompressConsecutiveZones(IEnumerable<string> zones) {
    List<string> seq = [ ];
    foreach (string z in zones) {
        if (seq.Count == 0 || !string.Equals(seq[^1], z, StringComparison.OrdinalIgnoreCase)) {
            seq.Add(z);
        }
    }
    return seq;
}

static bool CoversZoneRange(
    IredoTariffResult tariff,
    IReadOnlyList<string> zoneSeq,
    int startIdx,
    int endIdx,
    Dictionary<string, int?> oredoIds
) {
    HashSet<int> allowed = IredoTariffClient.GetAllowedOredoZoneIds(tariff);
    for (int i = startIdx; i <= endIdx; i++) {
        string z = zoneSeq[i];
        if (string.Equals(z, tariff.FromZoneCode, StringComparison.OrdinalIgnoreCase) ||
            string.Equals(z, tariff.ToZoneCode, StringComparison.OrdinalIgnoreCase)) {
            continue;
        }
        if (oredoIds.TryGetValue(z, out int? oid) && oid.HasValue && !allowed.Contains(oid.Value)) {
            return false;
        }
    }
    return true;
}

static async Task<(IredoTariffResult? Primary, IReadOnlyList<IredoTariffResult>? Tickets, string? SplitStopName, bool AllZonesResolved)> ResolveIredoCoreAsync(
    List<string>      zoneSeq,
    List<string>?     stopNames,
    List<int>?        timesMin,
    int               fallbackTotalDurMin,
    IredoTariffClient iredo,
    CancellationToken ct,
    bool              forceRefresh = false
) {
    if (zoneSeq.Count == 0) return (null, null, null, true);
    string firstZone = zoneSeq[0];
    string lastZone  = zoneSeq[^1];

    IredoTariffResult? single = null;
    try {
        single = await iredo.GetTariffByZoneCodesAsync(firstZone, lastZone, ct, forceRefresh);
    } catch {
        return (null, null, null, false);
    }
    if (single is null) return (null, null, null, false);

    // Load all 774 IREDO zone -> OREDO ID mappings in 1 single cached call so no zone ever times out!
    await iredo.EnsureAllOverzoneIdsLoadedAsync(ct);

    List<string> distinctZones = zoneSeq.Distinct(StringComparer.OrdinalIgnoreCase).ToList();
    Dictionary<string, int?> oredoIds = new(StringComparer.OrdinalIgnoreCase);
    bool allResolved = true;
    if (distinctZones.Count > 2) {
        var resolved = await Task.WhenAll(distinctZones.Select(async z => {
            int? id = null;
            try { id = await iredo.GetOverzoneIdAsync(z, ct); } catch { }
            return (Zone: z, Id: id);
        }));
        foreach (var r in resolved) {
            oredoIds[r.Zone] = r.Id;
            if (!r.Id.HasValue) allResolved = false;
        }
    }

    int SegmentDuration(int a, int b) {
        if (timesMin is not null && a >= 0 && b < timesMin.Count && b > a) {
            return Math.Max(0, timesMin[b] - timesMin[a]);
        }
        if (a == 0 && b == zoneSeq.Count - 1) return fallbackTotalDurMin;
        return 0;
    }

    bool CoversSegment(IredoTariffResult t, int a, int b) {
        if (!CoversZoneRange(t, zoneSeq, a, b, oredoIds)) return false;
        int valMin = IredoTariffClient.ParseValidityMinutes(t.Fares.FirstOrDefault().Validity);
        int durMin = SegmentDuration(a, b);
        if (valMin > 0 && durMin > valMin && (b - a) >= 2) return false;
        return true;
    }

    if (CoversSegment(single, 0, zoneSeq.Count - 1)) {
        return (single, [ single ], null, allResolved);
    }

    // 1) Try optimal 2-ticket split first (cheapest full-coverage pair).
    HashSet<int> singleAllowed = IredoTariffClient.GetAllowedOredoZoneIds(single);
    List<int> candIndices = [ ];
    HashSet<string> seenCandZones = new(StringComparer.OrdinalIgnoreCase);

    // Prioritize uncovered indices first (and last occurrence of each uncovered zone, e.g. transfer/turnaround stop).
    for (int i = zoneSeq.Count - 2; i >= 1; i--) {
        string z = zoneSeq[i];
        bool isUncovered = oredoIds.TryGetValue(z, out int? oid) && oid.HasValue && !singleAllowed.Contains(oid.Value);
        if (isUncovered && seenCandZones.Add(z)) {
            candIndices.Add(i);
        }
    }
    // Also add middle / big-gap indices if we need a time-validity split or extra candidates.
    for (int i = 1; i < zoneSeq.Count - 1; i++) {
        string z = zoneSeq[i];
        if (seenCandZones.Add(z)) {
            candIndices.Add(i);
        }
    }

    var evals = await Task.WhenAll(candIndices.Take(8).Select(async idx => {
        string splitZone = zoneSeq[idx];
        IredoTariffResult? t1 = null;
        IredoTariffResult? t2 = null;
        try {
            var task1 = iredo.GetTariffByZoneCodesAsync(firstZone, splitZone, ct);
            var task2 = iredo.GetTariffByZoneCodesAsync(splitZone, lastZone, ct);
            await Task.WhenAll(task1, task2);
            t1 = await task1;
            t2 = await task2;
        } catch { }

        if (t1 is null || t2 is null) {
            return (Valid: false, FullCover: false, Price: decimal.MaxValue, T1: t1, T2: t2, SplitName: splitZone);
        }

        bool full = CoversSegment(t1, 0, idx) && CoversSegment(t2, idx, zoneSeq.Count - 1);
        decimal price = t1.Fares.FirstOrDefault().CardPriceCzk + t2.Fares.FirstOrDefault().CardPriceCzk;
        string sName = stopNames is not null && idx < stopNames.Count && !string.IsNullOrWhiteSpace(stopNames[idx])
            ? stopNames[idx]
            : t1.ToZoneName;
        return (Valid: true, FullCover: full, Price: price, T1: t1, T2: t2, SplitName: sName);
    }));

    var bestFull2 = evals
        .Where(e => e.Valid && e.FullCover)
        .OrderBy(e => e.Price)
        .FirstOrDefault();

    if (bestFull2.Valid && bestFull2.T1 is not null && bestFull2.T2 is not null) {
        return (bestFull2.T1, [ bestFull2.T1, bestFull2.T2 ], bestFull2.SplitName, allResolved);
    }

    // 2) 2 tickets weren't enough -> greedy multi-ticket split (3, 4, ... tickets) so EVERY visited zone is covered!
    List<IredoTariffResult> multiTickets = [ ];
    List<string> multiSplitNames = [ ];
    int cur = 0;
    const int maxTickets = 6;
    while (cur < zoneSeq.Count - 1 && multiTickets.Count < maxTickets) {
        int chosenNext = -1;
        IredoTariffResult? chosenTariff = null;

        // Try furthest reachable index first (fewest tickets)
        for (int next = zoneSeq.Count - 1; next > cur; next--) {
            IredoTariffResult? cand = null;
            try { cand = await iredo.GetTariffByZoneCodesAsync(zoneSeq[cur], zoneSeq[next], ct); } catch { }
            if (cand is not null && CoversSegment(cand, cur, next)) {
                chosenNext = next;
                chosenTariff = cand;
                break;
            }
        }

        // Fallback to immediate next step if even that had an issue
        if (chosenTariff is null) {
            int next = Math.Min(cur + 1, zoneSeq.Count - 1);
            try { chosenTariff = await iredo.GetTariffByZoneCodesAsync(zoneSeq[cur], zoneSeq[next], ct); } catch { }
            if (chosenTariff is null) break;
            chosenNext = next;
        }

        multiTickets.Add(chosenTariff);
        if (chosenNext < zoneSeq.Count - 1) {
            string sName = stopNames is not null && chosenNext < stopNames.Count && !string.IsNullOrWhiteSpace(stopNames[chosenNext])
                ? stopNames[chosenNext]
                : chosenTariff.ToZoneName;
            multiSplitNames.Add(sName);
        }
        cur = chosenNext;
    }

    if (cur == zoneSeq.Count - 1 && multiTickets.Count >= 2) {
        return (multiTickets[0], multiTickets, string.Join(" • ", multiSplitNames), allResolved);
    }

    // Fallback to best 2-ticket split if greedy didn't finish, else single
    var bestAny2 = evals.Where(e => e.Valid).OrderBy(e => e.Price).FirstOrDefault();
    if (bestAny2.Valid && bestAny2.T1 is not null && bestAny2.T2 is not null) {
        return (bestAny2.T1, [ bestAny2.T1, bestAny2.T2 ], bestAny2.SplitName, allResolved);
    }

    return (single, [ single ], null, allResolved);
}

static async Task<(IredoTariffResult? Primary, IReadOnlyList<IredoTariffResult>? Tickets, string? SplitStopName)> ResolveIredoByZonesAsync(
    string            firstZone,
    string            lastZone,
    List<string>      zoneSeq,
    int               durationMin,
    IredoTariffClient iredo,
    CancellationToken ct,
    bool              forceRefresh = false
) {
    List<string> normalized = CompressConsecutiveZones(zoneSeq);
    if (normalized.Count == 0 || !string.Equals(normalized[0], firstZone, StringComparison.OrdinalIgnoreCase)) {
        normalized.Insert(0, firstZone);
    }
    if (!string.Equals(normalized[^1], lastZone, StringComparison.OrdinalIgnoreCase)) {
        normalized.Add(lastZone);
    }

    string visitedKey = normalized.Count > 2 ? string.Join(',', normalized) : "";
    string splitCacheKey = $"{firstZone}:{lastZone}:{visitedKey}:{durationMin / 30}";
    if (!forceRefresh && IredoSplitCache.TryGetValue(splitCacheKey, out var cached, out bool isStale)) {
        if (isStale && IredoSplitCache.TryStartRefresh(splitCacheKey)) {
            List<string> zCopy = normalized.ToList();
            _ = Task.Run(async () => {
                try {
                    await ResolveIredoByZonesAsync(firstZone, lastZone, zCopy, durationMin, new IredoTariffClient(), CancellationToken.None, forceRefresh: true);
                } catch { } finally {
                    IredoSplitCache.EndRefresh(splitCacheKey);
                }
            });
        }
        return (cached.Primary, cached.Tickets, cached.SplitStop);
    }

    var res = await ResolveIredoCoreAsync(normalized, null, null, durationMin, iredo, ct, forceRefresh);
    if (res.Primary is not null && res.AllZonesResolved) {
        IredoSplitCache.Set(splitCacheKey, (res.Primary, res.Tickets, res.SplitStopName));
    }
    return (res.Primary, res.Tickets, res.SplitStopName);
}

static async Task<(IredoTariffResult? Primary, IReadOnlyList<IredoTariffResult>? Tickets, string? SplitStopName, bool AllZonesResolved)> ResolveIredoTicketsAsync(
    List<(StopMetadata Stop, ushort Time, string Zone)> iredoStops,
    IredoTariffClient iredo,
    CancellationToken ct,
    bool              forceRefresh = false
) {
    if (iredoStops.Count == 0) return (null, null, null, true);

    List<string> zoneSeq = [ ];
    List<string> stopNames = [ ];
    List<int> timesMin = [ ];
    foreach (var s in iredoStops) {
        if (zoneSeq.Count == 0 || !string.Equals(zoneSeq[^1], s.Zone, StringComparison.OrdinalIgnoreCase)) {
            zoneSeq.Add(s.Zone);
            stopNames.Add(s.Stop.Name);
            timesMin.Add(s.Time);
        } else {
            // Update to latest stop/time in the same consecutive zone (e.g. transfer stop at exit of zone)
            stopNames[^1] = s.Stop.Name;
            timesMin[^1] = s.Time;
        }
    }

    int totalDurMin = iredoStops.Count >= 2 ? Math.Max(0, iredoStops[^1].Time - iredoStops[0].Time) : 0;
    return await ResolveIredoCoreAsync(zoneSeq, stopNames, timesMin, totalDurMin, iredo, ct, forceRefresh);
}

static PidTariffResult? CalculatePidFromStops(List<(StopMetadata Stop, ushort Time)> stops) {
    if (stops.Count < 2) return null;
    List<JourneyLeg> pseudoLegs = new(stops.Count - 1);
    for (int i = 0; i < stops.Count - 1; i++) {
        pseudoLegs.Add(new((uint)i, (uint)(i + 1), stops[i].Time, stops[i + 1].Time, 0, false));
    }

    int firstPidIdx = stops.FindIndex(s => PidTariffCalculator.ExtractPidZones(s.Stop).Count > 0);
    int lastPidIdx  = stops.FindLastIndex(s => PidTariffCalculator.ExtractPidZones(s.Stop).Count > 0);
    if (firstPidIdx < 0 || lastPidIdx <= firstPidIdx) return null;

    int pidDuration = Math.Max(1, stops[lastPidIdx].Time - stops[firstPidIdx].Time);
    return PidTariffCalculator.CalculateForJourney(pseudoLegs, new MetadataContext(stops.Select(s => s.Stop).ToArray(), []), pidDuration);
}

static string ResolveTimetablePath() {
    string? envPath = Environment.GetEnvironmentVariable("OPENTRANSIT_TIMETABLE_PATH");
    if (!string.IsNullOrWhiteSpace(envPath) && File.Exists(envPath)) return envPath;

    string[] candidates = [
        Path.Combine(Directory.GetCurrentDirectory(), "cache", "timetable.bin"),
        Path.Combine(Directory.GetCurrentDirectory(), "..", "..", "cache", "timetable.bin"),
    ];

    foreach (string candidate in candidates) {
        string full = Path.GetFullPath(candidate);
        if (File.Exists(full)) return full;
    }

    DirectoryInfo? dir = new(AppContext.BaseDirectory);
    while (dir is not null) {
        string probe = Path.Combine(dir.FullName, "cache", "timetable.bin");
        if (File.Exists(probe)) return probe;
        dir = dir.Parent;
    }

    throw new FileNotFoundException("Could not locate cache/timetable.bin. Run OpenTransit.Compiler first.");
}

static string EnsureGzipped(string sourcePath) {
    string gzPath = sourcePath + ".gz";
    FileInfo srcFi = new(sourcePath);
    FileInfo gzFi  = new(gzPath);
    if (gzFi.Exists && gzFi.LastWriteTimeUtc >= srcFi.LastWriteTimeUtc && gzFi.Length > 0) {
        return gzPath;
    }
    string tmpPath = gzPath + ".tmp";
    using (FileStream input = File.OpenRead(sourcePath))
    using (FileStream output = File.Create(tmpPath))
    using (System.IO.Compression.GZipStream gzip = new(output, System.IO.Compression.CompressionLevel.Fastest)) {
        input.CopyTo(gzip);
    }
    File.Move(tmpPath, gzPath, overwrite: true);
    return gzPath;
}

static double HaversineMeters(double lat1, double lon1, double lat2, double lon2) {
    const double R = 6371000.0;
    double dLat = (lat2 - lat1) * Math.PI / 180.0;
    double dLon = (lon2 - lon1) * Math.PI / 180.0;
    double a = Math.Sin(dLat / 2) * Math.Sin(dLat / 2) +
               Math.Cos(lat1 * Math.PI / 180.0) * Math.Cos(lat2 * Math.PI / 180.0) *
               Math.Sin(dLon / 2) * Math.Sin(dLon / 2);
    return 2.0 * R * Math.Atan2(Math.Sqrt(a), Math.Sqrt(1.0 - a));
}

static int FindFirstConnectionIdx(ReadOnlySpan<Connection> connections, ushort minDeparture) {
    int lo = 0, hi = connections.Length - 1, ans = -1;
    while (lo <= hi) {
        int mid = lo + ((hi - lo) >> 1);
        if (connections[mid].DepartureTime >= minDeparture) {
            ans = mid;
            hi = mid - 1;
        } else {
            lo = mid + 1;
        }
    }
    return ans;
}

static double BearingDeg(double lat1, double lon1, double lat2, double lon2) {
    double phi1 = lat1 * Math.PI / 180.0;
    double phi2 = lat2 * Math.PI / 180.0;
    double dLon = (lon2 - lon1) * Math.PI / 180.0;
    double y = Math.Sin(dLon) * Math.Cos(phi2);
    double x = Math.Cos(phi1) * Math.Sin(phi2) - Math.Sin(phi1) * Math.Cos(phi2) * Math.Cos(dLon);
    double brng = Math.Atan2(y, x) * 180.0 / Math.PI;
    return (brng + 360.0) % 360.0;
}

static class IredoSplitCache {
    static readonly TimeSpan StaleAfter = TimeSpan.FromHours(12);
    static readonly System.Text.Json.JsonSerializerOptions JsonOpts = new() { PropertyNameCaseInsensitive = true };

    private sealed record SplitEntry(
        IredoTariffResult Primary,
        IReadOnlyList<IredoTariffResult>? Tickets,
        string? SplitStop,
        DateTime FetchedUtc);

    static readonly ConcurrentDictionary<string, SplitEntry> _map = new(StringComparer.OrdinalIgnoreCase);
    static readonly ConcurrentDictionary<string, byte> _inflight = new(StringComparer.OrdinalIgnoreCase);
    static readonly object _saveLock = new();
    static Timer? _saveTimer;
    static string? _filePath;

    public static void ConfigurePersistence(string cacheDirectory) {
        try {
            Directory.CreateDirectory(cacheDirectory);
            _filePath = Path.Combine(cacheDirectory, "iredo-split-cache.json");
            if (!File.Exists(_filePath)) return;
            var loaded = System.Text.Json.JsonSerializer.Deserialize<Dictionary<string, SplitEntry>>(File.ReadAllText(_filePath), JsonOpts);
            if (loaded is null) return;
            foreach (var kv in loaded) {
                if (kv.Value?.Primary is not null) _map[kv.Key] = kv.Value;
            }
            Console.WriteLine($"[IredoSplitCache] Loaded {_map.Count} cached split IREDO tariffs from disk.");
        } catch (Exception ex) {
            Console.WriteLine($"[IredoSplitCache] Load warning: {ex.Message}");
        }
    }

    public static bool TryGetValue(
        string key,
        out (IredoTariffResult Primary, IReadOnlyList<IredoTariffResult>? Tickets, string? SplitStop) val,
        out bool isStale
    ) {
        if (_map.TryGetValue(key, out SplitEntry? entry)) {
            val = (entry.Primary, entry.Tickets, entry.SplitStop);
            isStale = DateTime.UtcNow - entry.FetchedUtc > StaleAfter;
            return true;
        }
        val = default;
        isStale = false;
        return false;
    }

    public static bool TryStartRefresh(string key) => _inflight.TryAdd(key, 1);
    public static void EndRefresh(string key) => _inflight.TryRemove(key, out _);

    public static void Set(string key, (IredoTariffResult Primary, IReadOnlyList<IredoTariffResult>? Tickets, string? SplitStop) val) {
        _map[key] = new SplitEntry(val.Primary, val.Tickets, val.SplitStop, DateTime.UtcNow);
        ScheduleSave();
    }

    static void ScheduleSave() {
        if (_filePath is null) return;
        lock (_saveLock) {
            _saveTimer ??= new Timer(_ => Flush(), null, Timeout.Infinite, Timeout.Infinite);
            _saveTimer.Change(1500, Timeout.Infinite);
        }
    }

    static void Flush() {
        string? path = _filePath;
        if (path is null) return;
        try {
            var snapshot = new Dictionary<string, SplitEntry>(_map, StringComparer.OrdinalIgnoreCase);
            string tmp = path + ".tmp";
            File.WriteAllText(tmp, System.Text.Json.JsonSerializer.Serialize(snapshot));
            File.Move(tmp, path, overwrite: true);
        } catch (Exception ex) {
            Console.WriteLine($"[IredoSplitCache] Save warning: {ex.Message}");
        }
    }
}

sealed record TripMatchRequest(
    double    CurrentLat,
    double    CurrentLon,
    double?   BoardingLat = null,
    double?   BoardingLon = null,
    double?   SpeedMps    = null,
    double?   BearingDeg  = null,
    DateTime? Time        = null
);

sealed record LiveDelaySubmission(
    long    TripId,
    string  Date,
    string? LineLabel,
    long    StopIndex,
    string? StopName,
    int     DelaySeconds,
    double? Latitude,
    double? Longitude,
    string? EventType = null,
    string? Country = null
);

public sealed record LiveDelayReport(
    long     TripId,
    string   Date,
    string   LineLabel,
    long     StopIndex,
    string   StopName,
    string   EventType,
    int      DelaySeconds,
    int      DelayMinutes,
    double?  Latitude,
    double?  Longitude,
    DateTime UpdatedAtUtc,
    string   Source = "gps",
    string   Country = "cz"
);

public sealed class LiveDelayStore {
    static readonly TimeSpan GpsTtl  = TimeSpan.FromMinutes(45);
    static readonly TimeSpan FeedTtl = TimeSpan.FromMinutes(10);
    static readonly TimeSpan GpsPriorityWindow = TimeSpan.FromMinutes(15);
    const int MaxEvents = 500;
    readonly ConcurrentDictionary<(string Country, string Date, long TripId), LiveDelayReport> _items = new();
    readonly ConcurrentQueue<LiveDelayReport> _events = new();

    public int ActiveCount => _items.Count;

    public LiveDelayReport Upsert(LiveDelayReport report) {
        string cc = string.IsNullOrWhiteSpace(report.Country) ? "cz" : report.Country.Trim().ToLowerInvariant();
        _items[(cc, report.Date, report.TripId)] = report;
        _events.Enqueue(report);
        while (_events.Count > MaxEvents) {
            _events.TryDequeue(out _);
        }
        PruneExpired();
        return report;
    }

    public void UpsertFeed(LiveDelayReport report) {
        string cc = string.IsNullOrWhiteSpace(report.Country) ? "cz" : report.Country.Trim().ToLowerInvariant();
        var key = (cc, report.Date, report.TripId);
        if (_items.TryGetValue(key, out LiveDelayReport? existing) &&
            string.Equals(existing.Source, "gps", StringComparison.OrdinalIgnoreCase) &&
            DateTime.UtcNow - existing.UpdatedAtUtc < GpsPriorityWindow) {
            // Crowdsourced onboard OpenTransit GPS report takes priority over external feed
            return;
        }
        _items[key] = report;
    }

    public LiveDelayReport? TryGet(string date, long tripId, string country = "cz") {
        string cc = string.IsNullOrWhiteSpace(country) ? "cz" : country.Trim().ToLowerInvariant();
        if (!_items.TryGetValue((cc, date, tripId), out LiveDelayReport? report)) return null;
        TimeSpan ttl = string.Equals(report.Source, "gps", StringComparison.OrdinalIgnoreCase) ? GpsTtl : FeedTtl;
        if (DateTime.UtcNow - report.UpdatedAtUtc > ttl) {
            _items.TryRemove((cc, date, tripId), out _);
            return null;
        }
        return report;
    }

    public IReadOnlyList<LiveDelayReport> GetActive(string? date, string? country = null) {
        DateTime now = DateTime.UtcNow;
        List<LiveDelayReport> list = [ ];
        foreach (KeyValuePair<(string Country, string Date, long TripId), LiveDelayReport> kv in _items) {
            TimeSpan ttl = string.Equals(kv.Value.Source, "gps", StringComparison.OrdinalIgnoreCase) ? GpsTtl : FeedTtl;
            if (now - kv.Value.UpdatedAtUtc > ttl) {
                _items.TryRemove(kv.Key, out _);
                continue;
            }
            if ((date is null || string.Equals(kv.Value.Date, date, StringComparison.Ordinal)) &&
                (country is null || string.Equals(kv.Key.Country, country, StringComparison.OrdinalIgnoreCase))) {
                list.Add(kv.Value);
            }
        }
        return list.OrderByDescending(x => x.UpdatedAtUtc).ToList();
    }

    public IReadOnlyList<LiveDelayReport> GetEvents(string? date, long? tripId) {
        PruneExpired();
        DateTime now = DateTime.UtcNow;
        return _events
            .Where(e => now - e.UpdatedAtUtc <= GpsTtl
                     && (date is null || string.Equals(e.Date, date, StringComparison.Ordinal))
                     && (tripId is null || e.TripId == tripId.Value))
            .OrderByDescending(e => e.UpdatedAtUtc)
            .Select(e => e with { Latitude = null, Longitude = null })
            .ToList();
    }

    public bool Remove(string country, string date, long tripId) {
        string cc = string.IsNullOrWhiteSpace(country) ? "cz" : country.Trim().ToLowerInvariant();
        return _items.TryRemove((cc, date, tripId), out _);
    }

    void PruneExpired() {
        DateTime now = DateTime.UtcNow;
        foreach (KeyValuePair<(string Country, string Date, long TripId), LiveDelayReport> kv in _items) {
            TimeSpan ttl = string.Equals(kv.Value.Source, "gps", StringComparison.OrdinalIgnoreCase) ? GpsTtl : FeedTtl;
            if (now - kv.Value.UpdatedAtUtc > ttl) _items.TryRemove(kv.Key, out _);
        }
        while (_events.TryPeek(out LiveDelayReport? head) && now - head.UpdatedAtUtc > GpsTtl) {
            _events.TryDequeue(out _);
        }
    }
}


sealed record WalkRouteResult(
    int             DistanceMeters,
    int             DurationSeconds,
    int             DurationMinutes,
    bool            IsMapRouted,
    List<double[]>  Coordinates
);


sealed record BikeAssistedResult(
    List<JourneyLeg> Legs,
    int              BikeLegIndex,
    string           Provider,
    string           StartStation,
    int              StartStationMeters,
    int              BikesAvailable,
    string           EndStation,
    int              EndStationMeters,
    int              DistanceMeters
);

static class BikeTransferHelper {
    public static BikeAssistedResult? FindBikeAssistedJourney(
    uint                          from,
    uint                          to,
    List<uint>                    viaStops,
    IReadOnlyList<uint>           fromStopIds,
    IReadOnlyList<uint>           toStopIds,
    DateTime                      anchorTime,
    ushort                        bestArrSoFar,
    OpenTransit.Core.RouteOptions options,
    ConnectionScanRouter          router,
    StopSearchIndex               stopIndex,
    MetadataContext               meta,
    SharedMobilityService         mobility,
    Func<List<JourneyLeg>, List<JourneyLeg>> trimWalks
) {
    const double MinBikeMeters    = 400.0;
    const double MaxBikeMeters    = 4500.0;
    const double MaxStationMeters = 450.0;
    const double BikeCurvature    = 1.28;
    const double BikeMetersPerMin = 260.0; // ~15.6 km/h city bike/scooter

    static int EstimateBikeMinutes(double straightMeters) =>
        Math.Max(4, (int)Math.Ceiling((straightMeters * BikeCurvature) / BikeMetersPerMin) + 2);

    // Case 1: Via-stop route (e.g. Liberec -> Mladá Boleslav -> Praha)
    if (viaStops.Count == 1) {
        IReadOnlyList<uint> viaIds = stopIndex.ResolveStopIds(viaStops[0]);
        List<JourneyLeg>? seg1Raw = router.FindEarliestArrival(fromStopIds, viaIds, anchorTime, options);
        if (seg1Raw is null || seg1Raw.Count == 0) return null;
        List<JourneyLeg> seg1 = trimWalks(seg1Raw);
        if (seg1.Count == 0) return null;

        ushort arrTime = seg1[^1].ArrivalTime;
        StopMetadata arrStop = meta.GetStop(seg1[^1].ArrivalStopId);
        NearbyMobilityMatch? startMob = mobility.FindNearestStation(arrStop.Latitude, arrStop.Longitude, MaxStationMeters);
        if (startMob is null) return null;
        bool freeFloating = mobility.IsFreeFloatingCity(startMob.Station.City);

        // Collect via stops reachable by shared bike/scooter (400m - 4.5km).
        // In free-floating cities (e.g. Mladá Boleslav), you can leave the bike right at any stop;
        // in dock-only cities, require a return station within 450m.
        Dictionary<uint, (double StraightDist, int BikeMin, NearbyMobilityMatch? EndMob)> candidates = new();
        int minBikeMin = int.MaxValue;
        foreach (uint sid in viaIds) {
            if (sid == arrStop.Index) continue;
            StopMetadata s = meta.GetStop(sid);
            if (s.Latitude == 0 && s.Longitude == 0) continue;
            double d = SharedMobilityService.FastMeters(arrStop.Latitude, arrStop.Longitude, s.Latitude, s.Longitude);
            if (d < MinBikeMeters || d > MaxBikeMeters) continue;

            NearbyMobilityMatch? endMob = mobility.FindNearestStation(s.Latitude, s.Longitude, MaxStationMeters, preferAvailable: false);
            if (!freeFloating && endMob is null) continue;

            int bm = EstimateBikeMinutes(d);
            candidates[sid] = (d, bm, endMob);
            if (bm < minBikeMin) minBikeMin = bm;
        }
        if (candidates.Count == 0) return null;

        List<uint> activeCands = [.. candidates.Keys];
        DateTime curSeg2Start = anchorTime.Date.AddMinutes(arrTime + minBikeMin);
        for (int attempt = 0; attempt < 6 && activeCands.Count > 0; attempt++) {
            List<JourneyLeg>? seg2Raw = router.FindEarliestArrival(activeCands, toStopIds, curSeg2Start, options);
            if (seg2Raw is null || seg2Raw.Count == 0) break;
            List<JourneyLeg> seg2 = trimWalks(seg2Raw);
            if (seg2.Count == 0) break;

            ushort seg2Dep = seg2[0].DepartureTime;
            ushort seg2Arr = seg2[^1].ArrivalTime;
            if (seg2Arr >= bestArrSoFar) break;

            uint depStopId = seg2[0].DepartureStopId;
            if (!candidates.TryGetValue(depStopId, out var chosen)) {
                // seg2 may have boarded at a child platform reached via 2m walk from a candidate stop
                StopMetadata depMeta = meta.GetStop(depStopId);
                double d = SharedMobilityService.FastMeters(arrStop.Latitude, arrStop.Longitude, depMeta.Latitude, depMeta.Longitude);
                if (d < MinBikeMeters || d > MaxBikeMeters) {
                    curSeg2Start = anchorTime.Date.AddMinutes(seg2Dep + 1);
                    continue;
                }
                NearbyMobilityMatch? endMob = mobility.FindNearestStation(depMeta.Latitude, depMeta.Longitude, MaxStationMeters, preferAvailable: false);
                if (!freeFloating && endMob is null) {
                    curSeg2Start = anchorTime.Date.AddMinutes(seg2Dep + 1);
                    continue;
                }
                chosen = (d, EstimateBikeMinutes(d), endMob);
            }
            if (arrTime + chosen.BikeMin > seg2Dep) {
                // This departure was too early for the bike ride to depStopId — advance past it and retry
                curSeg2Start = anchorTime.Date.AddMinutes(seg2Dep + 1);
                continue;
            }

            List<JourneyLeg> combined = [.. seg1];
            int bikeLegIdx = combined.Count;
            ushort bikeArrTime = (ushort)(arrTime + chosen.BikeMin);
            combined.Add(new(arrStop.Index, depStopId, arrTime, bikeArrTime, uint.MaxValue, IsTransfer: true));
            combined.AddRange(seg2);

            string endStationName = freeFloating
                ? "Volné vrácení u zastávky"
                : (chosen.EndMob?.Station.Name ?? "Stanice Nextbike");

            return new BikeAssistedResult(
                Legs:               combined,
                BikeLegIndex:       bikeLegIdx,
                Provider:           startMob.Station.Provider,
                StartStation:       startMob.Station.Name,
                StartStationMeters: startMob.DistanceMeters,
                BikesAvailable:     startMob.Station.BikesAvailable,
                EndStation:         endStationName,
                EndStationMeters:   freeFloating ? 0 : (chosen.EndMob?.DistanceMeters ?? 0),
                DistanceMeters:     (int)Math.Round(chosen.StraightDist * BikeCurvature)
            );
        }
        return null;
    }

    // Case 2: Direct route (check if biking from origin stop to a nearby hub catches an earlier arrival)
    if (viaStops.Count == 0 && fromStopIds.Count == 1) {
        StopMetadata origStop = meta.GetStop(fromStopIds[0]);
        NearbyMobilityMatch? startMob = mobility.FindNearestStation(origStop.Latitude, origStop.Longitude, MaxStationMeters);
        if (startMob is null) return null;
        bool freeFloating = mobility.IsFreeFloatingCity(startMob.Station.City);

        ushort origDepMin = (ushort)(anchorTime.Hour * 60 + anchorTime.Minute);
        StopMetadata[] allStops = meta.Stops;
        Dictionary<uint, (double StraightDist, int BikeMin, NearbyMobilityMatch? EndMob)> candidates = new();
        int minBikeMin = int.MaxValue;

        for (int i = 0; i < allStops.Length; i++) {
            ref readonly StopMetadata s = ref allStops[i];
            if (s.Index == origStop.Index || s.Latitude == 0 || s.Longitude == 0) continue;
            if (Math.Abs(s.Latitude - origStop.Latitude) > 0.045 || Math.Abs(s.Longitude - origStop.Longitude) > 0.065) continue;

            double d = SharedMobilityService.FastMeters(origStop.Latitude, origStop.Longitude, s.Latitude, s.Longitude);
            if (d < MinBikeMeters || d > 3500.0) continue;

            NearbyMobilityMatch? endMob = mobility.FindNearestStation(s.Latitude, s.Longitude, MaxStationMeters, preferAvailable: false);
            if (!freeFloating && endMob is null) continue;

            int bm = EstimateBikeMinutes(d);
            candidates[s.Index] = (d, bm, endMob);
            if (bm < minBikeMin) minBikeMin = bm;
            if (candidates.Count >= 60) break;
        }
        if (candidates.Count == 0) return null;

        DateTime rideStart = anchorTime.Date.AddMinutes(origDepMin + minBikeMin);
        List<JourneyLeg>? segRaw = router.FindEarliestArrival([.. candidates.Keys], toStopIds, rideStart, options);
        if (segRaw is null || segRaw.Count == 0) return null;
        List<JourneyLeg> seg = trimWalks(segRaw);
        if (seg.Count == 0) return null;

        ushort segDep = seg[0].DepartureTime;
        ushort segArr = seg[^1].ArrivalTime;
        if (segArr + 3 >= bestArrSoFar) return null; // Require at least 4 min earlier arrival to justify biking

        uint depStopId = seg[0].DepartureStopId;
        if (!candidates.TryGetValue(depStopId, out var chosen)) return null;
        if (origDepMin + chosen.BikeMin > segDep) return null;

        ushort bikeDep = (ushort)Math.Max(origDepMin, segDep - chosen.BikeMin);
        List<JourneyLeg> combined = [
            new(origStop.Index, depStopId, bikeDep, segDep, uint.MaxValue, IsTransfer: true),
            .. seg
        ];

        return new BikeAssistedResult(
            Legs:               combined,
            BikeLegIndex:       0,
            Provider:           startMob.Station.Provider,
            StartStation:       startMob.Station.Name,
            StartStationMeters: startMob.DistanceMeters,
            BikesAvailable:     startMob.Station.BikesAvailable,
            EndStation:         freeFloating ? "Volné vrácení u zastávky" : (chosen.EndMob?.Station.Name ?? "Stanice Nextbike"),
            EndStationMeters:   freeFloating ? 0 : (chosen.EndMob?.DistanceMeters ?? 0),
            DistanceMeters:     (int)Math.Round(chosen.StraightDist * BikeCurvature)
        );
    }

    return null;
    }
}
