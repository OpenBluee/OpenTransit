using System.Buffers;
using System.IO.MemoryMappedFiles;
using System.Runtime.InteropServices;

namespace OpenTransit.Core;

internal sealed unsafe class UnmanagedMemoryManager<T> : MemoryManager<T> where T : unmanaged {
    private readonly T*  _pointer;
    private readonly int _length;

    public UnmanagedMemoryManager(T* pointer, int length) {
        _pointer = pointer;
        _length  = length;
    }

    public override Span<T> GetSpan() => new(_pointer, _length);

    public override MemoryHandle Pin(int elementIndex = 0) {
        if ((uint)elementIndex > (uint)_length) throw new ArgumentOutOfRangeException(nameof(elementIndex));
        return new MemoryHandle(_pointer + elementIndex);
    }

    public override void Unpin() { }

    protected override void Dispose(bool disposing) { }
}

public sealed unsafe class TimetableContext : IDisposable {
    readonly MemoryMappedFile                   _mmf;
    readonly MemoryMappedViewAccessor           _accessor;
    readonly UnmanagedMemoryManager<Stop>       _stopsMem;
    readonly UnmanagedMemoryManager<Transfer>   _transfersMem;
    readonly UnmanagedMemoryManager<ulong>      _tripMasksMem;
    readonly UnmanagedMemoryManager<Connection> _connectionsMem;
    bool                                        _disposed;

    public TimetableHeader            Header      { get; }
    public ReadOnlyMemory<Stop>       Stops       => _stopsMem.Memory;
    public ReadOnlyMemory<Transfer>   Transfers   => _transfersMem.Memory;
    public ReadOnlyMemory<ulong>      TripMasks   => _tripMasksMem.Memory;
    public ReadOnlyMemory<Connection> Connections => _connectionsMem.Memory;
    public MetadataContext?           Metadata    { get; }

    TimetableContext(
        MemoryMappedFile                   mmf,
        MemoryMappedViewAccessor           accessor,
        TimetableHeader                    header,
        UnmanagedMemoryManager<Stop>       stopsMem,
        UnmanagedMemoryManager<Transfer>   transfersMem,
        UnmanagedMemoryManager<ulong>      tripMasksMem,
        UnmanagedMemoryManager<Connection> connectionsMem,
        MetadataContext?                   metadata
    ) {
        _mmf            = mmf;
        _accessor       = accessor;
        Header          = header;
        _stopsMem       = stopsMem;
        _transfersMem   = transfersMem;
        _tripMasksMem   = tripMasksMem;
        _connectionsMem = connectionsMem;
        Metadata        = metadata;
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

        byte* ptr = null;
        accessor.SafeMemoryMappedViewHandle.AcquirePointer(ref ptr);
        byte* current = ptr + accessor.PointerOffset + Marshal.SizeOf<TimetableHeader>();

        var stopsMem = new UnmanagedMemoryManager<Stop>((Stop*)current, (int)header.StopCount);
        current += (long)header.StopCount * sizeof(Stop);

        var transfersMem = new UnmanagedMemoryManager<Transfer>((Transfer*)current, (int)header.TransferCount);
        current += (long)header.TransferCount * sizeof(Transfer);

        var tripMasksMem = new UnmanagedMemoryManager<ulong>((ulong*)current, (int)header.TripCount);
        current += (long)header.TripCount * sizeof(ulong);

        var connectionsMem = new UnmanagedMemoryManager<Connection>((Connection*)current, (int)header.ConnectionCount);

        string           effectiveMetaPath = metadataPath ?? Path.ChangeExtension(filePath, ".meta.bin");
        MetadataContext? metadata          = null;
        if (File.Exists(effectiveMetaPath)) {
            metadata = MetadataContext.Load(effectiveMetaPath);
        }

        return new TimetableContext(mmf, accessor, header, stopsMem, transfersMem, tripMasksMem, connectionsMem, metadata);
    }

    public void Dispose() {
        if (_disposed) return;
        _disposed = true;
        _accessor.SafeMemoryMappedViewHandle.ReleasePointer();
        _accessor.Dispose();
        _mmf.Dispose();
    }
}