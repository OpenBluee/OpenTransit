using OpenTransit.Core;

namespace OpenTransit.Compiler.Models;

public sealed record CompiledDataset(
    List<Stop>                Stops,
    List<StopMetadata>        StopMetadata,
    Dictionary<string, uint>  StopIdToIndex,
    Dictionary<string, ulong> ServiceMasks,
    Dictionary<string, uint>  TripIdToIndex,
    Dictionary<uint, ulong>   TripServiceMasks,
    List<TripMetadata>        TripMetadata,
    List<Connection>          Connections,
    List<Transfer>            Transfers,
    DateTime                  BaseDateUtc);