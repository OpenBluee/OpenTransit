using System.Runtime.InteropServices;
using OpenTransit.Compiler.Models;
using OpenTransit.Core;

namespace OpenTransit.Compiler.Services;

public static class TimetableSerializer {
    public static async Task SerializeAsync(CompiledDataset data, string outputPath) {
        Console.WriteLine($"Writing binary file to {outputPath}");

        ulong[] tripMaskArray = new ulong[data.TripIdToIndex.Count];
        for (uint i = 0; i < tripMaskArray.Length; i++) {
            tripMaskArray[i] = data.TripServiceMasks.GetValueOrDefault(i, 0UL);
        }

        TimetableHeader header = new(
            Magic: 0x4E415254,
            Version: 1,
            BaseDateUtcTicks: data.BaseDateUtc.Ticks,
            StopCount: (uint)data.Stops.Count,
            TransferCount: (uint)data.Transfers.Count,
            TripCount: (uint)tripMaskArray.Length,
            ConnectionCount: (uint)data.Connections.Count
        );

        await using FileStream fs = File.Create(outputPath);

        ReadOnlySpan<byte> headerBytes = MemoryMarshal.AsBytes(MemoryMarshal.CreateReadOnlySpan(ref header, 1));
        fs.Write(headerBytes);

        fs.Write(MemoryMarshal.AsBytes(CollectionsMarshal.AsSpan(data.Stops)));

        fs.Write(MemoryMarshal.AsBytes(CollectionsMarshal.AsSpan(data.Transfers)));

        fs.Write(MemoryMarshal.AsBytes(tripMaskArray.AsSpan()));

        fs.Write(MemoryMarshal.AsBytes(CollectionsMarshal.AsSpan(data.Connections)));

        await fs.FlushAsync();

        FileInfo info = new(outputPath);
        Console.WriteLine($"Serialized {info.Length / (1024 * 1024)} MB to {outputPath}");
    }
}