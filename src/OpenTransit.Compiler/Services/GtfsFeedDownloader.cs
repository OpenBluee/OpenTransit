using System.IO.Compression;

namespace OpenTransit.Compiler.Services;

public static class GtfsFeedDownloader {
    public static async Task<ZipArchive> EnsureFeedDownloadedAsync(
        string    feedUrl,
        string    cacheDir,
        string    zipFileName = "spojenka-gtfs.zip",
        TimeSpan? maxAge      = null
    ) {
        maxAge ??= TimeSpan.FromHours(24);
        Directory.CreateDirectory(cacheDir);

        string zipPath = Path.Combine(cacheDir, zipFileName);

        if (!File.Exists(zipPath) ||
            File.GetLastWriteTimeUtc(zipPath) < DateTime.UtcNow.Subtract(maxAge.Value)) {
            Console.WriteLine("Downloading GTFS");
            using HttpClient http = new() { Timeout = TimeSpan.FromMinutes(5) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("OpenTransit/1.0");

            await using Stream     stream = await http.GetStreamAsync(feedUrl);
            await using FileStream fs     = File.Create(zipPath);
            await stream.CopyToAsync(fs);
            Console.WriteLine("Download done");
        } else Console.WriteLine("Using cached GTFS");

        return ZipFile.OpenRead(zipPath);
    }
}