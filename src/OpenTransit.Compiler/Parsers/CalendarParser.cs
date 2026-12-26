using System.Globalization;
using System.IO.Compression;
using CsvHelper;
using CsvHelper.Configuration;

namespace OpenTransit.Compiler.Parsers;

public static class CalendarParser {
    public static Dictionary<string, ulong> Parse(
        ZipArchive       archive,
        DateTime         baseDate,
        CsvConfiguration conf
    ) {
        Console.WriteLine("Resolving calendar masks");
        Dictionary<string, ulong> masks = new();
        List<(string ServiceId, bool[] Runs, DateTime End)> calendarEntries = [];

        ZipArchiveEntry? calendarFile = archive.GetEntry("calendar.txt");
        if (calendarFile is not null) {
            using Stream       stream = calendarFile.Open();
            using StreamReader reader = new(stream);
            using CsvReader    csv    = new(reader, conf);

            csv.Read();
            csv.ReadHeader();

            while (csv.Read()) {
                string? serviceId = csv.GetField("service_id");
                if (string.IsNullOrEmpty(serviceId)) continue;

                bool[] runs = [
                    csv.GetField<int>("sunday")    == 1,
                    csv.GetField<int>("monday")    == 1,
                    csv.GetField<int>("tuesday")   == 1,
                    csv.GetField<int>("wednesday") == 1,
                    csv.GetField<int>("thursday")  == 1,
                    csv.GetField<int>("friday")    == 1,
                    csv.GetField<int>("saturday")  == 1
                ];

                string strStart = csv.GetField("start_date") ?? "";
                string strEnd   = csv.GetField("end_date")   ?? "";

                if (!DateTime.TryParseExact(strStart, "yyyyMMdd", CultureInfo.InvariantCulture,
                                            DateTimeStyles.None, out DateTime start) ||
                    !DateTime.TryParseExact(strEnd, "yyyyMMdd", CultureInfo.InvariantCulture,
                                            DateTimeStyles.None, out DateTime end)) continue;

                calendarEntries.Add((serviceId, runs, end));

                ulong mask = 0;
                for (int d = 0; d < 64; d++) {
                    DateTime target = baseDate.AddDays(d);
                    if (target >= start && target <= end &&
                        runs[(int)target.DayOfWeek]) {
                        mask |= 1UL << d;
                    }
                }

                masks[serviceId] = mask;
            }
        }

        ZipArchiveEntry? datesFile = archive.GetEntry("calendar_dates.txt");
        if (datesFile is not null) {
            using Stream       stream = datesFile.Open();
            using StreamReader reader = new(stream);
            using CsvReader    csv    = new(reader, conf);

            csv.Read();
            csv.ReadHeader();

            while (csv.Read()) {
                string? serviceId        = csv.GetField("service_id");
                string? strDate          = csv.GetField("date");
                string? strExceptionType = csv.GetField("exception_type");

                if (string.IsNullOrEmpty(serviceId) || string.IsNullOrEmpty(strDate)) continue;
                if (!int.TryParse(strExceptionType, out int exceptionType)) continue;

                if (!DateTime.TryParseExact(strDate, "yyyyMMdd", CultureInfo.InvariantCulture,
                                            DateTimeStyles.None, out DateTime target)) continue;

                int dayOffset = (target.Date - baseDate.Date).Days;
                if (dayOffset is >= 0 and < 64) {
                    masks.TryGetValue(serviceId, out ulong mask);
                    if (exceptionType      == 1) mask |= 1UL << dayOffset;
                    else if (exceptionType == 2) mask &= ~(1UL << dayOffset);

                    masks[serviceId] = mask;
                }
            }
        }

        // If an entire feed recently expired (e.g. GVD rollover awaiting new ZIP), project its latest active
        // weekday/weekend schedule forward so routing keeps working until the operator publishes the new file.
        if (calendarEntries.Count > 0 && !masks.Values.Any(m => m != 0)) {
            DateTime maxEnd = calendarEntries.Max(e => e.End);
            if (maxEnd < baseDate) {
                DateTime cutoff = maxEnd.AddDays(-7);
                int projected = 0;
                foreach (var (serviceId, runs, end) in calendarEntries) {
                    if (end < cutoff) continue;
                    ulong mask = 0;
                    for (int d = 0; d < 64; d++) {
                        if (runs[(int)baseDate.AddDays(d).DayOfWeek]) mask |= 1UL << d;
                    }
                    if (mask != 0) {
                        masks[serviceId] = mask;
                        projected++;
                    }
                }
                Console.WriteLine($"[Calendar] Feed expired on {maxEnd:yyyy-MM-dd} — projected {projected:N0} active weekday services forward.");
            }
        }

        Console.WriteLine($"Resolved {masks.Count:N0} calendar masks.");
        return masks;
    }
}