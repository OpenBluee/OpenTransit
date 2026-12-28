using System.Collections.Concurrent;
using System.Globalization;
using System.Text.Json;

namespace OpenTransit.Core;

public sealed record RegioJetClassOption(
    string  Key,
    string  Name,
    decimal PriceCzk);

public sealed record RegioJetTariffResult(
    string                             FromStation,
    string                             ToStation,
    string                             DepartureTime,
    string                             ArrivalTime,
    decimal                            PriceFromCzk,
    decimal                            PriceToCzk,
    IReadOnlyList<RegioJetClassOption> Classes,
    string                             BookingUrl = "");

public sealed record RegioJetQuerySpec(
    uint   FromStopIndex,
    uint   ToStopIndex,
    string FromName,
    string ToName,
    string Date,
    string Time);

public sealed class RegioJetTariffClient(HttpClient? httpClient = null) {
    const string BaseUrl = "https://brn-ybus-pubapi.sa.cz/restapi";

    readonly record struct RjStation(long StationId, long CityId, string Name, double Lat, double Lon);
    readonly record struct RjRouteEntry(long RouteId, long FromStationId, long ToStationId, string DepHm, string ArrHm, decimal PriceFrom, decimal PriceTo);

    static readonly SemaphoreSlim                                                                    _locLock    = new(1, 1);
    static List<RjStation>?                                                                          _stations;
    static readonly ConcurrentDictionary<(long, long, string, string), List<RjRouteEntry>>           _routeCache = new();
    static readonly ConcurrentDictionary<(long, long, long, string), List<RegioJetClassOption>>      _classCache = new();

    static readonly HashSet<string> AllowedTariffs = new(StringComparer.Ordinal) {
        "REGULAR",
        "ATTENDED_CHILD",
        "CHILD_UNDER_12",
        "CZECH_STUDENT_PASS_15",
        "CZECH_STUDENT_PASS_26",
        "ISIC"
    };

    static string NormalizeTariff(string? tariff) =>
        !string.IsNullOrWhiteSpace(tariff) && AllowedTariffs.Contains(tariff) ? tariff : "REGULAR";

    static string BuildBookingUrl(long fromCityId, long toCityId, string date, string tariff) =>
        $"https://regiojet.cz/?departureDate={Uri.EscapeDataString(date)}&tariffs={Uri.EscapeDataString(tariff)}&fromLocationId={fromCityId}&fromLocationType=CITY&toLocationId={toCityId}&toLocationType=CITY";

    readonly HttpClient _http = httpClient ?? new HttpClient();

    async Task EnsureLocationsAsync(CancellationToken ct) {
        if (_stations is not null) return;

        await _locLock.WaitAsync(ct);
        try {
            if (_stations is not null) return;

            await using Stream stream = await _http.GetStreamAsync($"{BaseUrl}/consts/locations", ct);
            using JsonDocument doc    = await JsonDocument.ParseAsync(stream, cancellationToken: ct);

            List<RjStation> list = [ ];
            foreach (JsonElement country in doc.RootElement.EnumerateArray()) {
                if (!country.TryGetProperty("cities", out JsonElement citiesEl)) continue;
                foreach (JsonElement city in citiesEl.EnumerateArray()) {
                    if (!city.TryGetProperty("id", out JsonElement cidEl) ||
                        !city.TryGetProperty("stations", out JsonElement stsEl)) continue;

                    long   cityId   = cidEl.GetInt64();
                    string cityName = city.TryGetProperty("name", out JsonElement cnEl) ? (cnEl.GetString() ?? "") : "";

                    foreach (JsonElement st in stsEl.EnumerateArray()) {
                        if (!st.TryGetProperty("id", out JsonElement sidEl)) continue;
                        if (!st.TryGetProperty("latitude", out JsonElement latEl) || latEl.ValueKind != JsonValueKind.Number) continue;
                        if (!st.TryGetProperty("longitude", out JsonElement lonEl) || lonEl.ValueKind != JsonValueKind.Number) continue;

                        long   sid  = sidEl.GetInt64();
                        string name = st.TryGetProperty("fullname", out JsonElement fnEl) ? (fnEl.GetString() ?? cityName) : cityName;
                        list.Add(new(sid, cityId, name, latEl.GetDouble(), lonEl.GetDouble()));
                    }
                }
            }

            _stations = list;
        }
        finally {
            _locLock.Release();
        }
    }

    static RjStation? FindNearestStation(StopMetadata stop, List<RjStation> stations) {
        RjStation? best     = null;
        double     bestDist = double.MaxValue;

        foreach (RjStation st in stations) {
            double avgLat = (stop.Latitude + st.Lat) * 0.5 * (Math.PI / 180.0);
            double dLat   = (st.Lat - stop.Latitude) * 111320.0;
            double dLon   = (st.Lon - stop.Longitude) * 111320.0 * Math.Cos(avgLat);
            double dist   = dLat * dLat + dLon * dLon;
            if (dist < bestDist) {
                bestDist = dist;
                best     = st;
            }
        }

        // Within 3 km
        return bestDist <= 3000.0 * 3000.0 ? best : null;
    }

    public RegioJetTariffResult? TryGetCached(
        StopMetadata fromStop,
        StopMetadata toStop,
        string       date,
        string       timeHm,
        string?      tariff = null
    ) {
        if (_stations is null) return null;
        RjStation? fromRj = FindNearestStation(fromStop, _stations);
        RjStation? toRj   = FindNearestStation(toStop, _stations);
        if (fromRj is null || toRj is null) return null;

        string cleanTariff = NormalizeTariff(tariff);
        if (!_routeCache.TryGetValue((fromRj.Value.CityId, toRj.Value.CityId, date, cleanTariff), out List<RjRouteEntry>? routes)) {
            return null;
        }

        RjRouteEntry? chosen = SelectRoute(timeHm, routes, exactOnly: false);
        if (chosen is not { } e) return null;
        _classCache.TryGetValue((e.RouteId, e.FromStationId, e.ToStationId, cleanTariff), out List<RegioJetClassOption>? classes);
        string bookingUrl = BuildBookingUrl(fromRj.Value.CityId, toRj.Value.CityId, date, cleanTariff);
        return new(fromStop.Name, toStop.Name, e.DepHm, e.ArrHm, e.PriceFrom, e.PriceTo, classes ?? [ ], bookingUrl);
    }

    public async Task<RegioJetTariffResult?> GetTariffAsync(
        StopMetadata      fromStop,
        StopMetadata      toStop,
        string            date,
        string            timeHm,
        string?           tariff = null,
        CancellationToken ct     = default
    ) {
        await EnsureLocationsAsync(ct);
        if (_stations is null) return null;

        RjStation? fromRj = FindNearestStation(fromStop, _stations);
        RjStation? toRj   = FindNearestStation(toStop, _stations);
        if (fromRj is null || toRj is null || fromRj.Value.CityId == toRj.Value.CityId) return null;

        string cleanTariff = NormalizeTariff(tariff);
        List<RjRouteEntry> routes = await FetchRoutesAsync(fromRj.Value.CityId, toRj.Value.CityId, date, cleanTariff, ct);
        RjRouteEntry? chosen = SelectRoute(timeHm, routes, exactOnly: true);

        if (chosen is null && DateOnly.TryParseExact(date, "yyyy-MM-dd", out DateOnly parsedDate)) {
            string nextWeekDate = parsedDate.AddDays(7).ToString("yyyy-MM-dd");
            List<RjRouteEntry> nextWeekRoutes = await FetchRoutesAsync(fromRj.Value.CityId, toRj.Value.CityId, nextWeekDate, cleanTariff, ct);
            chosen = SelectRoute(timeHm, nextWeekRoutes, exactOnly: true);
            if (chosen is null) {
                chosen = SelectRoute(timeHm, routes.Count > 0 ? routes : nextWeekRoutes, exactOnly: false);
            }
        } else if (chosen is null) {
            chosen = SelectRoute(timeHm, routes, exactOnly: false);
        }

        if (chosen is not { } e) return null;

        List<RegioJetClassOption> classes = await FetchRouteClassesAsync(e.RouteId, e.FromStationId, e.ToStationId, cleanTariff, ct);
        decimal priceFrom = classes.Count > 0 ? classes[0].PriceCzk : e.PriceFrom;
        decimal priceTo   = classes.Count > 0 ? classes[^1].PriceCzk : e.PriceTo;
        string bookingUrl = BuildBookingUrl(fromRj.Value.CityId, toRj.Value.CityId, date, cleanTariff);
        return new(fromStop.Name, toStop.Name, e.DepHm, e.ArrHm, priceFrom, priceTo, classes, bookingUrl);
    }

    async Task<List<RjRouteEntry>> FetchRoutesAsync(
        long              fromCityId,
        long              toCityId,
        string            date,
        string            tariff,
        CancellationToken ct
    ) {
        var cacheKey = (fromCityId, toCityId, date, tariff);
        if (_routeCache.TryGetValue(cacheKey, out List<RjRouteEntry>? cached)) {
            return cached;
        }

        string url = $"{BaseUrl}/routes/search/simple?fromLocationId={fromCityId}&fromLocationType=CITY&toLocationId={toCityId}&toLocationType=CITY&departureDate={Uri.EscapeDataString(date)}&tariffs={Uri.EscapeDataString(tariff)}";
        using HttpRequestMessage req = new(HttpMethod.Get, url);
        req.Headers.TryAddWithoutValidation("X-Currency", "CZK");

        using HttpResponseMessage resp = await _http.SendAsync(req, ct);
        resp.EnsureSuccessStatusCode();

        await using Stream stream = await resp.Content.ReadAsStreamAsync(ct);
        using JsonDocument doc    = await JsonDocument.ParseAsync(stream, cancellationToken: ct);

        List<RjRouteEntry> routes = [ ];
        if (doc.RootElement.TryGetProperty("routes", out JsonElement routesEl)) {
            foreach (JsonElement r in routesEl.EnumerateArray()) {
                if (!r.TryGetProperty("priceFrom", out JsonElement pfEl) || pfEl.ValueKind != JsonValueKind.Number) continue;
                string idStr  = r.TryGetProperty("id", out JsonElement idEl) ? (idEl.GetString() ?? "") : "";
                if (!long.TryParse(idStr, out long routeId)) continue;
                long fromStId = r.TryGetProperty("departureStationId", out JsonElement fsEl) && fsEl.ValueKind == JsonValueKind.Number ? fsEl.GetInt64() : 0;
                long toStId   = r.TryGetProperty("arrivalStationId", out JsonElement tsEl) && tsEl.ValueKind == JsonValueKind.Number ? tsEl.GetInt64() : 0;
                string depStr = r.TryGetProperty("departureTime", out JsonElement dEl) ? (dEl.GetString() ?? "") : "";
                string arrStr = r.TryGetProperty("arrivalTime", out JsonElement aEl) ? (aEl.GetString() ?? "") : "";
                decimal pf    = pfEl.GetDecimal();
                decimal pt    = r.TryGetProperty("priceTo", out JsonElement ptEl) && ptEl.ValueKind == JsonValueKind.Number ? ptEl.GetDecimal() : pf;

                string depHm = depStr.Length >= 16 ? depStr.Substring(11, 5) : "";
                string arrHm = arrStr.Length >= 16 ? arrStr.Substring(11, 5) : "";
                if (!string.IsNullOrEmpty(depHm)) {
                    routes.Add(new(routeId, fromStId, toStId, depHm, arrHm, pf, pt));
                }
            }
        }

        _routeCache[cacheKey] = routes;
        return routes;
    }

    async Task<List<RegioJetClassOption>> FetchRouteClassesAsync(
        long              routeId,
        long              fromStationId,
        long              toStationId,
        string            tariff,
        CancellationToken ct
    ) {
        if (routeId <= 0 || fromStationId <= 0 || toStationId <= 0) return [ ];
        var cacheKey = (routeId, fromStationId, toStationId, tariff);
        if (_classCache.TryGetValue(cacheKey, out List<RegioJetClassOption>? cached)) {
            return cached;
        }

        List<RegioJetClassOption> list = [ ];
        try {
            string url = $"{BaseUrl}/routes/{routeId}/simple?fromStationId={fromStationId}&toStationId={toStationId}&tariffs={Uri.EscapeDataString(tariff)}";
            using HttpRequestMessage req = new(HttpMethod.Get, url);
            req.Headers.TryAddWithoutValidation("X-Currency", "CZK");

            using HttpResponseMessage resp = await _http.SendAsync(req, ct);
            if (!resp.IsSuccessStatusCode) return list;

            await using Stream stream = await resp.Content.ReadAsStreamAsync(ct);
            using JsonDocument doc    = await JsonDocument.ParseAsync(stream, cancellationToken: ct);

            if (doc.RootElement.TryGetProperty("priceClasses", out JsonElement pcEl)) {
                foreach (JsonElement c in pcEl.EnumerateArray()) {
                    if (!c.TryGetProperty("price", out JsonElement pEl) || pEl.ValueKind != JsonValueKind.Number) continue;
                    if (c.TryGetProperty("bookable", out JsonElement bEl) && bEl.ValueKind == JsonValueKind.False) continue;
                    string key   = c.TryGetProperty("seatClassKey", out JsonElement kEl) ? (kEl.GetString() ?? "") : "";
                    decimal price = pEl.GetDecimal();
                    if (string.IsNullOrEmpty(key)) continue;
                    list.Add(new(key, MapSeatClassName(key), price));
                }
            }

            list = list.OrderBy(x => x.PriceCzk).ToList();
            _classCache[cacheKey] = list;
        } catch {
            // Fallback to summary priceFrom/priceTo if route detail call fails
        }

        return list;
    }

    static string MapSeatClassName(string key) => key switch {
        "TRAIN_LOW_COST" or "TRAIN_2ND_CLASS" or "TRAIN_ECONOMY" or "TRAIN_R23_LOW_COST" => "Low-cost (2. třída)",
        "C0" or "TRAIN_STANDARD_PL" or "TRAIN_R23_STANDARD" or "TRAIN_R8_STANDARD"        => "Standard (2. třída)",
        "TRAIN_STANDARD_PLUS"                                                             => "Standard PLUS (2. třída)",
        "C1" or "TRAIN_R23_RELAX"                                                         => "Relax (2. třída)",
        "C2" or "TRAIN_1ST_CLASS" or "TRAIN_R23_BUSINESS"                                 => "Business (1. třída)",
        "BUS_STANDARD"                                                                    => "Standard (bus)",
        "BUS_RELAX"                                                                       => "Relax (bus)",
        _                                                                                 => key
    };

    static int ParseHmMinutes(string hm) {
        if (hm.Length >= 5 && int.TryParse(hm.AsSpan(0, 2), out int h) && int.TryParse(hm.AsSpan(3, 2), out int m)) {
            return h * 60 + m;
        }
        return -1;
    }

    static RjRouteEntry? SelectRoute(
        string             timeHm,
        List<RjRouteEntry> routes,
        bool               exactOnly = false
    ) {
        if (routes.Count == 0) return null;

        string cleanHm = timeHm.Length >= 5 ? timeHm[..5] : timeHm;
        RjRouteEntry? exact = routes.FirstOrDefault(r => r.DepHm == cleanHm);
        if (exact is { } e && !string.IsNullOrEmpty(e.DepHm)) {
            return e;
        }

        if (exactOnly) return null;

        int targetMin = ParseHmMinutes(cleanHm);
        return targetMin >= 0
            ? routes.OrderBy(r => {
                int rm = ParseHmMinutes(r.DepHm);
                return rm >= 0 ? Math.Abs(rm - targetMin) : int.MaxValue;
            }).First()
            : routes[0];
    }
}
