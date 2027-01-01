using System.Collections.Concurrent;
using System.Globalization;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace OpenTransit.Api;

public sealed record FlixBusTariffResult(
    string  FromCity,
    string  ToCity,
    string  DepartureDate,
    string  DepartureTime,
    string  ArrivalTime,
    decimal Price,
    decimal PriceWithFee,
    string  Currency,
    string  DisplayPrice,
    string  Status,
    string  BookingUrl
);

/// <summary>
/// Fetches and caches live dynamic FlixBus / FlixTrain ticket prices from FlixBus's public
/// search API (global.api.flixbus.com) across all supported European countries.
/// </summary>
public sealed class FlixBusPriceService {
    private sealed record CityCacheEntry(string? CityId, string? CityName, DateTime FetchedUtc);
    private sealed record RideOption(string DepHHMM, string ArrHHMM, int DepMin, decimal Price, decimal PriceWithFee, string Status);
    private sealed record SearchCacheEntry(List<RideOption> Rides, DateTime FetchedUtc);

    readonly HttpClient _http;
    readonly ConcurrentDictionary<string, CityCacheEntry> _cityCache = new(StringComparer.OrdinalIgnoreCase);
    readonly ConcurrentDictionary<string, SearchCacheEntry> _searchCache = new(StringComparer.OrdinalIgnoreCase);

    public FlixBusPriceService() {
        _http = new HttpClient { Timeout = TimeSpan.FromSeconds(6) };
        _http.DefaultRequestHeaders.UserAgent.ParseAdd("Mozilla/5.0");
        _http.DefaultRequestHeaders.Accept.ParseAdd("application/json");
    }

    public async Task<FlixBusTariffResult?> LookupAsync(
        string fromStopName,
        string toStopName,
        string dateYmd,
        string depTimeHHMM,
        string countryCode,
        CancellationToken ct = default
    ) {
        try {
            string fromCityQuery = ExtractCityName(fromStopName);
            string toCityQuery   = ExtractCityName(toStopName);
            if (string.IsNullOrWhiteSpace(fromCityQuery) || string.IsNullOrWhiteSpace(toCityQuery)) return null;
            if (string.Equals(fromCityQuery, toCityQuery, StringComparison.OrdinalIgnoreCase)) return null;

            string currency = CurrencyForCountry(countryCode);

            var tFrom = ResolveCityAsync(fromCityQuery, countryCode, ct);
            var tTo   = ResolveCityAsync(toCityQuery,   countryCode, ct);
            await Task.WhenAll(tFrom, tTo);

            var fromCity = await tFrom;
            var toCity   = await tTo;
            if (string.IsNullOrEmpty(fromCity.CityId) || string.IsNullOrEmpty(toCity.CityId)) return null;

            if (!DateTime.TryParseExact(dateYmd, "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out DateTime dt)) {
                dt = DateTime.UtcNow.Date;
            }
            string flixDate = dt.ToString("dd.MM.yyyy", CultureInfo.InvariantCulture);

            List<RideOption> rides = await SearchRidesAsync(fromCity.CityId!, toCity.CityId!, flixDate, currency, ct);
            if (rides.Count == 0) return null;

            int targetMin = ParseHHMM(depTimeHHMM);
            RideOption? best = null;
            int bestDiff = int.MaxValue;

            foreach (RideOption r in rides) {
                int diff = targetMin >= 0 ? Math.Abs(r.DepMin - targetMin) : 0;
                if (diff > 720) diff = 1440 - diff;
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = r;
                }
            }

            if (best is null || (targetMin >= 0 && bestDiff > 20)) return null;

            string displayPrice = FormatPrice(best.Price, currency);
            string bookingUrl = $"https://shop.flixbus.cz/search?departureCity={Uri.EscapeDataString(fromCity.CityId!)}&arrivalCity={Uri.EscapeDataString(toCity.CityId!)}&rideDate={Uri.EscapeDataString(flixDate)}&adult=1&_locale=cs";

            return new FlixBusTariffResult(
                FromCity:      fromCity.CityName ?? fromCityQuery,
                ToCity:        toCity.CityName ?? toCityQuery,
                DepartureDate: dateYmd,
                DepartureTime: best.DepHHMM,
                ArrivalTime:   best.ArrHHMM,
                Price:         best.Price,
                PriceWithFee:  best.PriceWithFee,
                Currency:      currency,
                DisplayPrice:  displayPrice,
                Status:        best.Status,
                BookingUrl:    bookingUrl
            );
        } catch {
            return null;
        }
    }

    async Task<(string? CityId, string? CityName)> ResolveCityAsync(string cityQuery, string countryCode, CancellationToken ct) {
        string key = $"{cityQuery.ToLowerInvariant()}";
        if (_cityCache.TryGetValue(key, out CityCacheEntry? cached) && DateTime.UtcNow - cached.FetchedUtc < TimeSpan.FromHours(24)) {
            return (cached.CityId, cached.CityName);
        }

        string url = $"https://global.api.flixbus.com/search/autocomplete/cities?q={Uri.EscapeDataString(cityQuery)}&lang=cs&country={Uri.EscapeDataString(countryCode)}&flixbus_cities_only=false";
        using HttpResponseMessage resp = await _http.GetAsync(url, ct);
        if (!resp.IsSuccessStatusCode) return (null, null);

        string json = await resp.Content.ReadAsStringAsync(ct);
        using JsonDocument doc = JsonDocument.Parse(json);
        if (doc.RootElement.ValueKind != JsonValueKind.Array || doc.RootElement.GetArrayLength() == 0) {
            _cityCache[key] = new CityCacheEntry(null, null, DateTime.UtcNow);
            return (null, null);
        }

        JsonElement first = doc.RootElement[0];
        string? id = first.TryGetProperty("id", out var idEl) && idEl.ValueKind == JsonValueKind.String ? idEl.GetString() : null;
        string? name = first.TryGetProperty("name", out var nEl) && nEl.ValueKind == JsonValueKind.String ? nEl.GetString() : cityQuery;
        _cityCache[key] = new CityCacheEntry(id, name, DateTime.UtcNow);
        return (id, name);
    }

    async Task<List<RideOption>> SearchRidesAsync(string fromCityId, string toCityId, string flixDate, string currency, CancellationToken ct) {
        string key = $"{fromCityId}|{toCityId}|{flixDate}|{currency}";
        if (_searchCache.TryGetValue(key, out SearchCacheEntry? cached) && DateTime.UtcNow - cached.FetchedUtc < TimeSpan.FromMinutes(15)) {
            return cached.Rides;
        }

        string url = $"https://global.api.flixbus.com/search/service/v4/search?from_city_id={Uri.EscapeDataString(fromCityId)}&to_city_id={Uri.EscapeDataString(toCityId)}&departure_date={Uri.EscapeDataString(flixDate)}&products=%7B%22adult%22%3A1%7D&currency={currency}&locale=cs&search_by=cities&include_after_midnight_rides=1";
        using HttpResponseMessage resp = await _http.GetAsync(url, ct);
        if (!resp.IsSuccessStatusCode) return [ ];

        string json = await resp.Content.ReadAsStringAsync(ct);
        using JsonDocument doc = JsonDocument.Parse(json);
        List<RideOption> rides = [ ];

        if (doc.RootElement.TryGetProperty("trips", out var trips) && trips.ValueKind == JsonValueKind.Array && trips.GetArrayLength() > 0) {
            if (trips[0].TryGetProperty("results", out var results) && results.ValueKind == JsonValueKind.Object) {
                foreach (JsonProperty prop in results.EnumerateObject()) {
                    JsonElement r = prop.Value;
                    string depIso = r.TryGetProperty("departure", out var depObj) && depObj.TryGetProperty("date", out var dd) ? (dd.GetString() ?? "") : "";
                    string arrIso = r.TryGetProperty("arrival", out var arrObj) && arrObj.TryGetProperty("date", out var ad) ? (ad.GetString() ?? "") : "";
                    string depHHMM = ExtractIsoHHMM(depIso);
                    string arrHHMM = ExtractIsoHHMM(arrIso);
                    int depMin = ParseHHMM(depHHMM);
                    if (depMin < 0) continue;

                    decimal total = 0m, withFee = 0m;
                    if (r.TryGetProperty("price", out var pObj) && pObj.ValueKind == JsonValueKind.Object) {
                        if (pObj.TryGetProperty("total", out var tEl) && tEl.ValueKind == JsonValueKind.Number) total = tEl.GetDecimal();
                        if (pObj.TryGetProperty("total_with_platform_fee", out var fEl) && fEl.ValueKind == JsonValueKind.Number) withFee = fEl.GetDecimal();
                    }
                    if (withFee <= 0m) withFee = total;
                    string status = r.TryGetProperty("status", out var stEl) && stEl.ValueKind == JsonValueKind.String ? (stEl.GetString() ?? "available") : "available";
                    rides.Add(new RideOption(depHHMM, arrHHMM, depMin, total, withFee, status));
                }
            }
        }

        _searchCache[key] = new SearchCacheEntry(rides, DateTime.UtcNow);
        return rides;
    }

    static string ExtractCityName(string stopName) {
        if (string.IsNullOrWhiteSpace(stopName)) return "";
        string s = stopName.Trim();
        // Strip parenthetical qualifiers like "Praha (ÚAN Florenc)" or "Bratislava (bus station Mlynské Nivy)"
        int paren = s.IndexOf('(');
        if (paren > 1) s = s[..paren].Trim();
        // Strip comma suffix like "Praha, ÚAN Florenc" or "Brno, ÚAN Zvonařka"
        int comma = s.IndexOf(',');
        if (comma > 1) s = s[..comma].Trim();
        // Strip common station suffixes
        s = Regex.Replace(s, @"\s+(?:hl\.?\s*n\.?|hl\.?\s*st\.?|hlavní nádraží|hlavná stanica|AS|ÚAN|AN|Hbf|central.*|bus station.*|train station.*|Flughafen|Airport)$", "", RegexOptions.IgnoreCase).Trim();
        return s;
    }

    static string ExtractIsoHHMM(string iso) {
        int t = iso.IndexOf('T');
        if (t >= 0 && t + 6 <= iso.Length) return iso.Substring(t + 1, 5);
        return "";
    }

    static int ParseHHMM(string s) {
        if (string.IsNullOrWhiteSpace(s) || s.Length < 5) return -1;
        if (int.TryParse(s[0..2], out int h) && int.TryParse(s[3..5], out int m)) return h * 60 + m;
        return -1;
    }

    static string CurrencyForCountry(string cc) => cc.ToLowerInvariant() switch {
        "cz" => "CZK",
        "ch" => "CHF",
        "dk" => "DKK",
        _    => "EUR"
    };

    static string FormatPrice(decimal amount, string currency) => currency switch {
        "CZK" => $"{Math.Round(amount):0} Kč",
        "CHF" => $"CHF {amount:0.00}",
        "DKK" => $"{Math.Round(amount):0} kr",
        _     => $"{amount:0.00} €".Replace('.', ',')
    };
}

