using System.IO.MemoryMappedFiles;
using System.Runtime.InteropServices;

namespace OpenTransit.Core;

public sealed class TimetableContext : IDisposable {
    readonly MemoryMappedFile         _mmf;
    readonly MemoryMappedViewAccessor _accessor;

    public TimetableHeader            Header      { get; }
    public ReadOnlyMemory<Stop>       Stops       { get; }
    public ReadOnlyMemory<Transfer>   Transfers   { get; }
    public ReadOnlyMemory<ulong>      TripMasks   { get; }
    public ReadOnlyMemory<Connection> Connections { get; }
    public MetadataContext?           Metadata    { get; }

    TimetableContext(
        MemoryMappedFile         mmf,
        MemoryMappedViewAccessor accessor,
        TimetableHeader          header,
        Stop[]                   stops,
        Transfer[]               transfers,
        ulong[]                  tripMasks,
        Connection[]             connections,
        MetadataContext?         metadata
    ) {
        _mmf        = mmf;
        _accessor   = accessor;
        Header      = header;
        Stops       = stops;
        Transfers   = transfers;
        TripMasks   = tripMasks;
        Connections = connections;
        Metadata    = metadata;
    }

    public static TimetableContext Load(string filePath, string? metadataPath = null) {
        MemoryMappedFile mmf = MemoryMappedFile.CreateFromFile(filePath,
                                                               FileMode.Open,
                                                               mapName: null,
                                                               capacity: 0,
                                                               MemoryMappedFileAccess.Read);

        MemoryMappedViewAccessor accessor = mmf.CreateViewAccessor(0, 0, MemoryMappedFileAccess.Read);

        accessor.Read(0, out TimetableHeader header);
        if (header.Magic != 0x4E415254) {
            accessor.Dispose();
            mmf.Dispose();
            throw new InvalidDataException("Invalid file magic in timetable binary. Ensure it was produced by OpenTransit.Compiler.");
        }

        var stops       = new Stop[header.StopCount];
        var transfers   = new Transfer[header.TransferCount];
        var tripMasks   = new ulong[header.TripCount];
        var connections = new Connection[header.ConnectionCount];

        unsafe {
            byte* ptr = null;
            accessor.SafeMemoryMappedViewHandle.AcquirePointer(ref ptr);
            try {
                byte* current = ptr + accessor.PointerOffset + Marshal.SizeOf<TimetableHeader>();

                new ReadOnlySpan<byte>(current, (int)header.StopCount * sizeof(Stop))
                    .CopyTo(MemoryMarshal.AsBytes(stops.AsSpan()));
                current += (int)header.StopCount * sizeof(Stop);

                new ReadOnlySpan<byte>(current, (int)header.TransferCount * sizeof(Transfer))
                    .CopyTo(MemoryMarshal.AsBytes(transfers.AsSpan()));
                current += (int)header.TransferCount * sizeof(Transfer);

                new ReadOnlySpan<byte>(current, (int)header.TripCount * sizeof(ulong))
                    .CopyTo(MemoryMarshal.AsBytes(tripMasks.AsSpan()));
                current += (int)header.TripCount * sizeof(ulong);

                new ReadOnlySpan<byte>(current, (int)header.ConnectionCount * sizeof(Connection))
                    .CopyTo(MemoryMarshal.AsBytes(connections.AsSpan()));
            }
            finally {
                accessor.SafeMemoryMappedViewHandle.ReleasePointer();
            }
        }

        string           effectiveMetaPath = metadataPath ?? Path.ChangeExtension(filePath, ".meta.bin");
        MetadataContext? metadata          = null;
        if (File.Exists(effectiveMetaPath)) {
            metadata = MetadataContext.Load(effectiveMetaPath);
        }

        return new TimetableContext(mmf, accessor, header, stops, transfers, tripMasks, connections, metadata);
    }

    public void Dispose() {
        _accessor.Dispose();
        _mmf.Dispose();
    }
}