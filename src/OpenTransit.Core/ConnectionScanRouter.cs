namespace OpenTransit.Core;

public readonly record struct JourneyLeg(
    uint   DepartureStopId,
    uint   ArrivalStopId,
    ushort DepartureTime,
    ushort ArrivalTime,
    uint   TripId,
    bool   IsTransfer);

[Flags]
public enum TransportModeMask : byte {
    None  = 0,
    Train = 1 << 0,
    Bus   = 1 << 1,
    Tram  = 1 << 2,
    Metro = 1 << 3,
    Other = 1 << 4,
    All   = Train | Bus | Tram | Metro | Other
}

public sealed record RouteOptions(
    int               MaxWalkMinutes           = 15,
    int               MinTransferMinutes       = 2,
    bool              WheelchairAccessibleOnly = false,
    double            WalkSpeedFactor          = 1.0,
    TransportModeMask AllowedModes             = TransportModeMask.All,
    int               MaxTransfers             = -1);

public sealed class ConnectionScanRouter(TimetableContext context) {
    readonly TimetableContext _context = context;

    readonly record struct BacktrackEdge(
        int    ConnectionIndex,
        uint   WalkFromStopId,
        ushort WalkDuration,
        bool   IsTransfer,
        short  DayOffsetMinutes      = 0,
        int    BoardConnectionIndex  = -1,
        short  BoardDayOffsetMinutes = 0);

    readonly record struct ForwardEdge(
        int    ConnectionIndex,
        uint   WalkToStopId,
        ushort WalkDuration,
        bool   IsTransfer);

    public List<JourneyLeg>? FindEarliestArrival(
        uint          originStopId,
        uint          targetStopId,
        DateTime      departureDateTime,
        RouteOptions? options = null
    ) => FindEarliestArrival([ originStopId ], [ targetStopId ], departureDateTime, options);

    public List<JourneyLeg>? FindEarliestArrival(
        IReadOnlyList<uint> originStopIds,
        IReadOnlyList<uint> targetStopIds,
        DateTime            departureDateTime,
        RouteOptions?       options = null
    ) {
        if (originStopIds.Count == 0 || targetStopIds.Count == 0) return null;

        options ??= new RouteOptions();
        if (options.MaxTransfers >= 0) {
            return FindFewestTransfers(
                originStopIds,
                targetStopIds,
                departureDateTime,
                maxTransfers: options.MaxTransfers,
                options: options with { MaxTransfers = -1 },
                earliestAcrossRounds: true);
        }
        ReadOnlySpan<Stop>       stops       = _context.Stops.Span;
        ReadOnlySpan<Transfer>   transfers   = _context.Transfers.Span;
        ReadOnlySpan<ulong>      tripMasks   = _context.TripMasks.Span;
        ReadOnlySpan<Connection> connections = _context.Connections.Span;
        MetadataContext?         meta        = _context.Metadata;

        HashSet<uint> originSet = [ ];
        foreach (uint s in originStopIds) {
            if (s < stops.Length) originSet.Add(s);
        }
        HashSet<uint> targetSet = [ ];
        foreach (uint s in targetStopIds) {
            if (s < stops.Length) targetSet.Add(s);
        }
        if (originSet.Count == 0 || targetSet.Count == 0) return null;
        if (originSet.Count == 1 && targetSet.Count == 1 && originSet.Overlaps(targetSet)) return [ ];
        // If two distinct cities share a border stop, remove shared stops from target so we still route between them
        if (originSet.Overlaps(targetSet)) {
            targetSet.ExceptWith(originSet);
            if (targetSet.Count == 0) return [ ];
        }

        int dayOffset = (departureDateTime.Date - new DateTime(_context.Header.BaseDateUtcTicks, DateTimeKind.Utc).Date).Days;
        if (dayOffset is < 0 or >= 64) return null;

        var   earliestArrival = new ushort[stops.Length];
        Array.Fill(earliestArrival, ushort.MaxValue);

        var backtrack = new BacktrackEdge[stops.Length];
        Array.Fill(backtrack, new BacktrackEdge(-1, 0, 0, IsTransfer: false));

        int[]    tripFirstConn     = new int[_context.Header.TripCount];
        short[]  tripFirstDayOff   = new short[_context.Header.TripCount];
        ushort[] tripBoardArrival  = new ushort[_context.Header.TripCount];
        Array.Fill(tripFirstConn, -1);
        Array.Fill(tripBoardArrival, ushort.MaxValue);

        var departureMinutes = (ushort)(departureDateTime.Hour * 60 + departureDateTime.Minute);
        ushort bestTargetArrival = ushort.MaxValue;
        uint   bestTargetStopId  = uint.MaxValue;

        foreach (uint orig in originSet) {
            earliestArrival[orig] = departureMinutes;
        }
        foreach (uint orig in originSet) {
            RelaxTransfersMulti(orig, targetSet, departureMinutes, 0, stops, transfers, earliestArrival, backtrack, options.MaxWalkMinutes, options.WalkSpeedFactor, ref bestTargetArrival, ref bestTargetStopId, allowDirectTarget: false);
        }

        // If querying before 06:00 AM, also scan previous service day's 24:00+ overnight trips (pass = -1, offset = -1440)
        // Then scan today (pass = 0), and if still unreachable, wrap to tomorrow (pass = 1, offset = +1440)
        int firstPass = (departureMinutes < 360 && dayOffset > 0) ? -1 : 0;
        for (int pass = firstPass; pass < 2; pass++) {
            int curDayOffset = dayOffset + pass;
            if (curDayOffset is < 0 or >= 64) continue;

            ulong dayBit       = 1UL << curDayOffset;
            short minuteOffset = (short)(pass * 1440);
            int   startIndex   = pass switch {
                -1 => FindFirstConnectionIndex(connections, (ushort)(departureMinutes + 1440)),
                 0 => FindFirstConnectionIndex(connections, departureMinutes),
                 _ => 0
            };
            if (startIndex == -1) continue;

            if (pass > firstPass) {
                Array.Fill(tripFirstConn, -1);
                Array.Fill(tripBoardArrival, ushort.MaxValue);
                foreach (uint orig in originSet) {
                    RelaxTransfersMulti(orig, targetSet, departureMinutes, 0, stops, transfers, earliestArrival, backtrack, options.MaxWalkMinutes, options.WalkSpeedFactor, ref bestTargetArrival, ref bestTargetStopId, allowDirectTarget: false);
                }
            }

            for (int i = startIndex; i < connections.Length; i++) {
                ref readonly Connection c = ref connections[i];

                int depSigned = c.DepartureTime + minuteOffset;
                int arrSigned = c.ArrivalTime   + minuteOffset;
                if (depSigned < 0 || arrSigned < 0) continue;

                ushort depTime = (ushort)depSigned;
                ushort arrTime = (ushort)arrSigned;

                if (depTime >= bestTargetArrival) break;
                if ((tripMasks[(int)c.TripId] & dayBit) == 0) continue;
                if (!IsTripAllowed(c.TripId, meta, options)) continue;

                bool alreadyInTrip = tripFirstConn[c.TripId] != -1;
                bool isFromOrigin  = originSet.Contains(c.DepartureStopId) ||
                                     (backtrack[c.DepartureStopId].IsTransfer &&
                                      originSet.Contains(backtrack[c.DepartureStopId].WalkFromStopId) &&
                                      backtrack[backtrack[c.DepartureStopId].WalkFromStopId].ConnectionIndex == -1);
                int  minTransfer   = (!alreadyInTrip && !isFromOrigin) ? options.MinTransferMinutes : 0;
                bool canReachStop  = earliestArrival[c.DepartureStopId] + minTransfer <= depTime;
                bool canBoard      = alreadyInTrip || canReachStop;

                if (canBoard) {
                    if (!alreadyInTrip) {
                        tripFirstConn[c.TripId]    = i;
                        tripFirstDayOff[c.TripId]  = minuteOffset;
                        tripBoardArrival[c.TripId] = earliestArrival[c.DepartureStopId];
                    }
                    else if (canReachStop &&
                             minuteOffset == tripFirstDayOff[c.TripId] &&
                             earliestArrival[c.DepartureStopId] < tripBoardArrival[c.TripId] &&
                             !IsReachedViaTrip(backtrack, connections, c.DepartureStopId, c.TripId)) {
                        tripFirstConn[c.TripId]    = i;
                        tripBoardArrival[c.TripId] = earliestArrival[c.DepartureStopId];
                    }

                    if (arrTime < earliestArrival[c.ArrivalStopId]) {
                        earliestArrival[c.ArrivalStopId] = arrTime;
                        backtrack[c.ArrivalStopId]       = new(
                            ConnectionIndex:       i,
                            WalkFromStopId:        c.DepartureStopId,
                            WalkDuration:          0,
                            IsTransfer:            false,
                            DayOffsetMinutes:      minuteOffset,
                            BoardConnectionIndex:  tripFirstConn[c.TripId],
                            BoardDayOffsetMinutes: tripFirstDayOff[c.TripId]);

                        if (targetSet.Contains(c.ArrivalStopId) && arrTime < bestTargetArrival) {
                            bestTargetArrival = arrTime;
                            bestTargetStopId  = c.ArrivalStopId;
                        }

                        RelaxTransfersMulti(c.ArrivalStopId, targetSet, arrTime, minuteOffset, stops, transfers, earliestArrival, backtrack, options.MaxWalkMinutes, options.WalkSpeedFactor, ref bestTargetArrival, ref bestTargetStopId);
                    }
                }
            }

            if (pass >= 0 && bestTargetArrival != ushort.MaxValue) {
                break;
            }
        }

        if (bestTargetArrival == ushort.MaxValue || bestTargetStopId == uint.MaxValue) {
            return null;
        }

        List<JourneyLeg> earliestLegs = ReconstructJourney(backtrack, tripFirstConn, tripFirstDayOff, originSet, bestTargetStopId, connections, earliestArrival);
        if (earliestLegs.Count > 0 && bestTargetArrival < 1440) {
            // Second-pass reverse scan to tighten departure time for the exact same earliest arrival (eliminates wasted transfer wait)
            DateTime targetArrDt = departureDateTime.Date.AddMinutes(bestTargetArrival);
            List<JourneyLeg>? tightened = FindLatestDeparture(originStopIds, [ bestTargetStopId ], targetArrDt, options);
            if (tightened is { Count: > 0 }) {
                int origDep = earliestLegs.First(l => !l.IsTransfer || earliestLegs.Count == 1).DepartureTime;
                int newDep  = tightened.First(l => !l.IsTransfer || tightened.Count == 1).DepartureTime;
                int origTr  = earliestLegs.Count(l => !l.IsTransfer);
                int newTr   = tightened.Count(l => !l.IsTransfer);
                if (newDep >= departureMinutes && newDep > origDep && newTr <= origTr) {
                    return tightened;
                }
            }
        }
        return earliestLegs;
    }

    public List<JourneyLeg>? FindLatestDeparture(
        uint          originStopId,
        uint          targetStopId,
        DateTime      arrivalDateTime,
        RouteOptions? options = null
    ) => FindLatestDeparture([ originStopId ], [ targetStopId ], arrivalDateTime, options);

    public List<JourneyLeg>? FindLatestDeparture(
        IReadOnlyList<uint> originStopIds,
        IReadOnlyList<uint> targetStopIds,
        DateTime            arrivalDateTime,
        RouteOptions?       options = null
    ) {
        if (originStopIds.Count == 0 || targetStopIds.Count == 0) return null;

        options ??= new RouteOptions();
        ReadOnlySpan<Stop>       stops       = _context.Stops.Span;
        ReadOnlySpan<Transfer>   transfers   = _context.Transfers.Span;
        ReadOnlySpan<ulong>      tripMasks   = _context.TripMasks.Span;
        ReadOnlySpan<Connection> connections = _context.Connections.Span;
        MetadataContext?         meta        = _context.Metadata;

        HashSet<uint> originSet = [ ];
        foreach (uint s in originStopIds) {
            if (s < stops.Length) originSet.Add(s);
        }
        HashSet<uint> targetSet = [ ];
        foreach (uint s in targetStopIds) {
            if (s < stops.Length) targetSet.Add(s);
        }
        if (originSet.Count == 0 || targetSet.Count == 0) return null;
        if (originSet.Count == 1 && targetSet.Count == 1 && originSet.Overlaps(targetSet)) return [ ];
        // If two distinct cities share a border stop, remove shared stops from target so we still route between them
        if (originSet.Overlaps(targetSet)) {
            targetSet.ExceptWith(originSet);
            if (targetSet.Count == 0) return [ ];
        }

        int dayOffset = (arrivalDateTime.Date - new DateTime(_context.Header.BaseDateUtcTicks, DateTimeKind.Utc).Date).Days;
        if (dayOffset is < 0 or >= 64) return null;

        ulong dayBit         = 1UL << dayOffset;
        var   arrivalMinutes = (ushort)(arrivalDateTime.Hour * 60 + arrivalDateTime.Minute);

        // latestDep[s] = latest time we can be at stop s and still reach targetStopId by arrivalMinutes
        var latestDep = new int[stops.Length];
        Array.Fill(latestDep, -1);

        var nextEdge = new ForwardEdge[stops.Length];
        Array.Fill(nextEdge, new ForwardEdge(-1, 0, 0, IsTransfer: false));

        int[] tripLastConn = new int[_context.Header.TripCount];
        Array.Fill(tripLastConn, -1);

        int  bestOriginDep  = -1;
        uint bestOriginStop = uint.MaxValue;

        foreach (uint tgt in targetSet) {
            latestDep[tgt] = arrivalMinutes;
        }

        foreach (uint tgt in targetSet) {
            Stop targetStop = stops[(int)tgt];
            for (int i = 0; i < targetStop.TransferCount; i++) {
                int tIndex = (int)(targetStop.TransferOffset + i);
                if ((uint)tIndex >= (uint)transfers.Length) break;

                Transfer t = transfers[tIndex];
                if (t.TargetStopId >= stops.Length || t.DurationMinutes > options.MaxWalkMinutes) continue;
                if (originSet.Contains(t.TargetStopId)) continue;

                // Parent-station platform walk (2 min) takes 0 extra minutes, matching RelaxTransfersMulti
                ushort scaledDur = ScaleWalkDuration(t.DurationMinutes, options.WalkSpeedFactor);
                ushort walkDur   = (t.DurationMinutes == 2) ? (ushort)0 : scaledDur;
                int    walkDep   = arrivalMinutes - walkDur;
                if (walkDep > latestDep[t.TargetStopId]) {
                    latestDep[t.TargetStopId] = walkDep;
                    nextEdge[t.TargetStopId]  = new(-1, tgt, walkDur, IsTransfer: true);
                }
            }
        }

        for (int i = connections.Length - 1; i >= 0; i--) {
            ref readonly Connection c = ref connections[i];

            if (c.DepartureTime <= bestOriginDep) break;
            if ((tripMasks[(int)c.TripId] & dayBit) == 0) continue;
            if (!IsTripAllowed(c.TripId, meta, options)) continue;

            bool alreadyInTrip = tripLastConn[c.TripId] != -1;
            int  minTransfer   = (!alreadyInTrip && nextEdge[c.ArrivalStopId].ConnectionIndex != -1) ? options.MinTransferMinutes : 0;
            bool canAlight     = alreadyInTrip || (latestDep[c.ArrivalStopId] >= c.ArrivalTime + minTransfer);

            if (canAlight) {
                if (!alreadyInTrip) {
                    tripLastConn[c.TripId] = i;
                }

                if (c.DepartureTime > latestDep[c.DepartureStopId]) {
                    latestDep[c.DepartureStopId] = c.DepartureTime;
                    nextEdge[c.DepartureStopId]  = new(i, c.ArrivalStopId, 0, IsTransfer: false);
                    if (originSet.Contains(c.DepartureStopId) && c.DepartureTime > bestOriginDep) {
                        bestOriginDep  = c.DepartureTime;
                        bestOriginStop = c.DepartureStopId;
                    }

                    // Reverse-relax footpaths ending at c.DepartureStopId (symmetric footpaths)
                    Stop depStop = stops[(int)c.DepartureStopId];
                    for (int tIndex = 0; tIndex < depStop.TransferCount; tIndex++) {
                        int transferIdx = (int)(depStop.TransferOffset + tIndex);
                        if ((uint)transferIdx >= (uint)transfers.Length) break;

                        Transfer t = transfers[transferIdx];
                        ushort scaledDur = ScaleWalkDuration(t.DurationMinutes, options.WalkSpeedFactor);
                        if (t.TargetStopId >= stops.Length || scaledDur > options.MaxWalkMinutes) continue;

                        int walkDep = c.DepartureTime - scaledDur;
                        if (walkDep > latestDep[t.TargetStopId]) {
                            latestDep[t.TargetStopId] = walkDep;
                            nextEdge[t.TargetStopId]  = new(-1, c.DepartureStopId, scaledDur, IsTransfer: true);
                            if (originSet.Contains(t.TargetStopId) && walkDep > bestOriginDep) {
                                bestOriginDep  = walkDep;
                                bestOriginStop = t.TargetStopId;
                            }
                        }
                    }
                }
            }
        }

        if (bestOriginDep == -1 || bestOriginStop == uint.MaxValue) return null;

        // Reconstruct forward from bestOriginStop to any stop in targetSet
        List<JourneyLeg> legs        = [ ];
        uint             currentStop = bestOriginStop;
        int              safetyLimit = connections.Length;
        HashSet<uint>    visited     = [ ];

        while (!targetSet.Contains(currentStop) && safetyLimit-- > 0 && visited.Add(currentStop)) {
            ForwardEdge edge = nextEdge[currentStop];
            if (edge.IsTransfer) {
                ushort depTime = (ushort)Math.Max(0, latestDep[currentStop]);
                var    arrTime = (ushort)(depTime + edge.WalkDuration);

                legs.Add(new(
                    DepartureStopId: currentStop,
                    ArrivalStopId:   edge.WalkToStopId,
                    DepartureTime:   depTime,
                    ArrivalTime:     arrTime,
                    TripId:          uint.MaxValue,
                    IsTransfer:      true
                ));

                currentStop = edge.WalkToStopId;
            }
            else {
                if (edge.ConnectionIndex == -1) break;

                ref readonly Connection boardConn = ref connections[edge.ConnectionIndex];
                int                     lastIdx   = tripLastConn[boardConn.TripId];
                ref readonly Connection alightConn = ref connections[lastIdx != -1 ? lastIdx : edge.ConnectionIndex];

                legs.Add(new(
                    DepartureStopId: boardConn.DepartureStopId,
                    ArrivalStopId:   alightConn.ArrivalStopId,
                    DepartureTime:   boardConn.DepartureTime,
                    ArrivalTime:     alightConn.ArrivalTime,
                    TripId:          boardConn.TripId,
                    IsTransfer:      false
                ));

                currentStop = alightConn.ArrivalStopId;
            }
        }

        return MergeConsecutiveSameTripLegs(legs);
    }

    /// <summary>
    /// Finds the earliest-arriving journey using at most <paramref name="maxTransfers"/> transfers
    /// (0 = direct single-vehicle journey, 1 = at most one transfer, etc.), stopping at the smallest
    /// transfer count that reaches the target. Useful to surface direct/low-transfer options alongside
    /// faster multi-transfer routes.
    /// </summary>
    public List<JourneyLeg>? FindFewestTransfers(
        IReadOnlyList<uint> originStopIds,
        IReadOnlyList<uint> targetStopIds,
        DateTime            departureDateTime,
        int                 maxTransfers,
        RouteOptions?       options              = null,
        bool                earliestAcrossRounds = false
    ) {
        if (originStopIds.Count == 0 || targetStopIds.Count == 0 || maxTransfers < 0) return null;
        int maxRounds = Math.Min(maxTransfers, 5) + 1;

        options ??= new RouteOptions();
        if (options.MaxTransfers >= 0) {
            return FindFewestTransfers(
                originStopIds,
                targetStopIds,
                departureDateTime,
                maxTransfers: options.MaxTransfers,
                options: options with { MaxTransfers = -1 },
                earliestAcrossRounds: true);
        }
        ReadOnlySpan<Stop>       stops       = _context.Stops.Span;
        ReadOnlySpan<Transfer>   transfers   = _context.Transfers.Span;
        ReadOnlySpan<ulong>      tripMasks   = _context.TripMasks.Span;
        ReadOnlySpan<Connection> connections = _context.Connections.Span;
        MetadataContext?         meta        = _context.Metadata;

        HashSet<uint> originSet = [ ];
        foreach (uint id in originStopIds) {
            if (id < stops.Length) originSet.Add(id);
        }
        HashSet<uint> targetSet = [ ];
        foreach (uint id in targetStopIds) {
            if (id < stops.Length) targetSet.Add(id);
        }
        if (originSet.Count == 0 || targetSet.Count == 0) return null;

        int dayOffset = (departureDateTime.Date - new DateTime(_context.Header.BaseDateUtcTicks, DateTimeKind.Utc).Date).Days;
        if (dayOffset is < 0 or >= 64) return null;

        ushort departureMinutes = (ushort)(departureDateTime.Hour * 60 + departureDateTime.Minute);
        // Only consider departures within a reasonable window (up to +18h) so we don't return a direct bus tomorrow afternoon for a morning query
        ushort maxDepWindow = (ushort)Math.Min(ushort.MaxValue - 1, departureMinutes + 1080);

        ushort[][]        roundArr  = new ushort[maxRounds + 1][];
        BacktrackEdge[][] roundBack = new BacktrackEdge[maxRounds + 1][];

        // Round 0: origin stops + initial walking transfers (0 transit legs)
        roundArr[0]  = new ushort[stops.Length];
        roundBack[0] = new BacktrackEdge[stops.Length];
        Array.Fill(roundArr[0], ushort.MaxValue);
        Array.Fill(roundBack[0], new BacktrackEdge(-1, uint.MaxValue, 0, false, 0));

        ushort dummyBest = ushort.MaxValue;
        uint   dummyStop = uint.MaxValue;
        foreach (uint orig in originSet) {
            roundArr[0][orig] = departureMinutes;
        }
        foreach (uint orig in originSet) {
            RelaxTransfersMulti(orig, targetSet, departureMinutes, 0, stops, transfers, roundArr[0], roundBack[0], options.MaxWalkMinutes, options.WalkSpeedFactor, ref dummyBest, ref dummyStop, allowDirectTarget: false);
        }

        int[]   tripBoardConn   = new int[tripMasks.Length];
        short[] tripBoardDayOff = new short[tripMasks.Length];

        int firstPass = (departureMinutes < 360 && dayOffset > 0) ? -1 : 0;

        ushort overallBestArr    = ushort.MaxValue;
        uint   overallBestStop   = uint.MaxValue;
        int    overallBestRound  = -1;

        for (int round = 1; round <= maxRounds; round++) {
            ushort[]        prevArr = roundArr[round - 1];
            ushort[]        curArr  = new ushort[stops.Length];
            BacktrackEdge[] curBack = new BacktrackEdge[stops.Length];
            Array.Fill(curArr, ushort.MaxValue);
            Array.Fill(curBack, new BacktrackEdge(-1, uint.MaxValue, 0, false, 0));
            roundArr[round]  = curArr;
            roundBack[round] = curBack;

            ushort bestTargetArrival = ushort.MaxValue;
            uint   bestTargetStopId  = uint.MaxValue;
            int    minTransfer       = round == 1 ? 0 : options.MinTransferMinutes;

            for (int pass = firstPass; pass < 2; pass++) {
                int curDayOffset = dayOffset + pass;
                if (curDayOffset is < 0 or >= 64) continue;

                ulong dayBit       = 1UL << curDayOffset;
                short minuteOffset = (short)(pass * 1440);
                int   startIndex   = pass switch {
                    -1 => FindFirstConnectionIndex(connections, (ushort)(departureMinutes + 1440)),
                     0 => FindFirstConnectionIndex(connections, departureMinutes),
                     _ => 0
                };
                if (startIndex == -1) continue;

                Array.Fill(tripBoardConn, -1);

                for (int i = startIndex; i < connections.Length; i++) {
                    ref readonly Connection c = ref connections[i];

                    int depSigned = c.DepartureTime + minuteOffset;
                    int arrSigned = c.ArrivalTime   + minuteOffset;
                    if (depSigned < 0 || arrSigned < 0) continue;

                    ushort depTime = (ushort)depSigned;
                    ushort arrTime = (ushort)arrSigned;

                    if (depTime >= bestTargetArrival) break;
                    if (round == 1 && tripBoardConn[c.TripId] == -1 && depTime > maxDepWindow) continue;
                    if ((tripMasks[(int)c.TripId] & dayBit) == 0) continue;
                    if (!IsTripAllowed(c.TripId, meta, options)) continue;

                    bool alreadyInTrip = tripBoardConn[c.TripId] != -1;
                    ushort prevStopArr = prevArr[c.DepartureStopId];
                    bool canBoardFromPrev = prevStopArr != ushort.MaxValue && prevStopArr + minTransfer <= depTime;

                    if (!alreadyInTrip && canBoardFromPrev) {
                        tripBoardConn[c.TripId]   = i;
                        tripBoardDayOff[c.TripId] = minuteOffset;
                        alreadyInTrip = true;
                    }

                    if (alreadyInTrip && arrTime < curArr[c.ArrivalStopId]) {
                        curArr[c.ArrivalStopId] = arrTime;
                        curBack[c.ArrivalStopId] = new(
                            ConnectionIndex:       i,
                            WalkFromStopId:        c.DepartureStopId,
                            WalkDuration:          0,
                            IsTransfer:            false,
                            DayOffsetMinutes:      minuteOffset,
                            BoardConnectionIndex:  tripBoardConn[c.TripId],
                            BoardDayOffsetMinutes: tripBoardDayOff[c.TripId]);

                        if (targetSet.Contains(c.ArrivalStopId) && arrTime < bestTargetArrival) {
                            bestTargetArrival = arrTime;
                            bestTargetStopId  = c.ArrivalStopId;
                        }

                        RelaxTransfersMulti(c.ArrivalStopId, targetSet, arrTime, minuteOffset, stops, transfers, curArr, curBack, options.MaxWalkMinutes, options.WalkSpeedFactor, ref bestTargetArrival, ref bestTargetStopId);
                    }
                }

                if (pass >= 0 && bestTargetArrival != ushort.MaxValue) break;
            }

            if (bestTargetArrival != ushort.MaxValue && bestTargetStopId != uint.MaxValue) {
                if (earliestAcrossRounds) {
                    if (bestTargetArrival < overallBestArr) {
                        overallBestArr   = bestTargetArrival;
                        overallBestStop  = bestTargetStopId;
                        overallBestRound = round;
                    }
                } else {
                    overallBestArr   = bestTargetArrival;
                    overallBestStop  = bestTargetStopId;
                    overallBestRound = round;
                    break;
                }
            }
        }

        if (overallBestRound > 0 && overallBestStop != uint.MaxValue) {
            List<JourneyLeg> legs = [ ];
            uint currStop = overallBestStop;
            int  r        = overallBestRound;
            int  safety   = 20;

            while (r >= 0 && !originSet.Contains(currStop) && safety-- > 0) {
                BacktrackEdge edge = roundBack[r][currStop];
                if (edge.IsTransfer) {
                    ushort arrT = roundArr[r][currStop];
                    ushort depT = (ushort)(arrT - edge.WalkDuration);
                    legs.Add(new(
                        DepartureStopId: edge.WalkFromStopId,
                        ArrivalStopId:   currStop,
                        DepartureTime:   depT,
                        ArrivalTime:     arrT,
                        TripId:          uint.MaxValue,
                        IsTransfer:      true
                    ));
                    currStop = edge.WalkFromStopId;
                } else if (edge.ConnectionIndex != -1) {
                    ref readonly Connection alightConn = ref connections[edge.ConnectionIndex];
                    int boardIdx = edge.BoardConnectionIndex != -1 ? edge.BoardConnectionIndex : edge.ConnectionIndex;
                    ref readonly Connection boardConn = ref connections[boardIdx];
                    short boardOff = edge.BoardDayOffsetMinutes;

                    legs.Add(new(
                        DepartureStopId: boardConn.DepartureStopId,
                        ArrivalStopId:   alightConn.ArrivalStopId,
                        DepartureTime:   (ushort)(boardConn.DepartureTime + boardOff),
                        ArrivalTime:     (ushort)(alightConn.ArrivalTime   + edge.DayOffsetMinutes),
                        TripId:          alightConn.TripId,
                        IsTransfer:      false
                    ));
                    currStop = boardConn.DepartureStopId;
                    r--;
                } else {
                    break;
                }
            }

            legs.Reverse();
            return MergeConsecutiveSameTripLegs(legs);
        }

        return null;
    }

    static bool IsTripAllowed(uint tripId, MetadataContext? meta, RouteOptions options) {
        if (meta is null) return true;
        if (!options.WheelchairAccessibleOnly && options.AllowedModes == TransportModeMask.All) return true;
        TripMetadata tr = meta.GetTrip(tripId);
        if (options.WheelchairAccessibleOnly && !tr.WheelchairAccessible) return false;
        if (options.AllowedModes != TransportModeMask.All) {
            TransportModeMask mode = ClassifyMode(tr.RouteType);
            if ((options.AllowedModes & mode) == 0) return false;
        }
        return true;
    }

    static TransportModeMask ClassifyMode(int routeType) => routeType switch {
        2 or (>= 100 and <= 117) => TransportModeMask.Train,
        1 or (>= 400 and <= 405) => TransportModeMask.Metro,
        0 or (>= 900 and <= 999) => TransportModeMask.Tram,
        3 or (>= 700 and <= 800) => TransportModeMask.Bus,
        _                        => TransportModeMask.Other
    };

    static List<JourneyLeg> MergeConsecutiveSameTripLegs(List<JourneyLeg> legs) {
        if (legs.Count <= 1) return legs;
        List<JourneyLeg> merged = new(legs.Count);
        foreach (JourneyLeg leg in legs) {
            if (merged.Count > 0 && !leg.IsTransfer) {
                JourneyLeg prev = merged[^1];
                if (!prev.IsTransfer && prev.TripId == leg.TripId && prev.ArrivalStopId == leg.DepartureStopId) {
                    merged[^1] = prev with {
                        ArrivalStopId = leg.ArrivalStopId,
                        ArrivalTime   = leg.ArrivalTime
                    };
                    continue;
                }
            }
            merged.Add(leg);
        }
        return merged;
    }

    static bool IsReachedViaTrip(
        BacktrackEdge[]          backtrack,
        ReadOnlySpan<Connection> connections,
        uint                     stopId,
        uint                     tripId
    ) {
        BacktrackEdge edge = backtrack[stopId];
        if (edge.IsTransfer) {
            edge = backtrack[edge.WalkFromStopId];
        }
        return !edge.IsTransfer && edge.ConnectionIndex != -1 && connections[edge.ConnectionIndex].TripId == tripId;
    }

    static ushort ScaleWalkDuration(ushort baseMinutes, double speedFactor) {
        if (speedFactor >= 0.999 || baseMinutes <= 1) return baseMinutes;
        return (ushort)Math.Max(1, (int)Math.Ceiling(baseMinutes * speedFactor));
    }

    static void RelaxTransfersMulti(
        uint                   fromStopId,
        HashSet<uint>          targetSet,
        ushort                 arrivalTime,
        short                  dayOffMinutes,
        ReadOnlySpan<Stop>     stops,
        ReadOnlySpan<Transfer> transfers,
        ushort[]               earliestArrival,
        BacktrackEdge[]        backtrack,
        int                    maxWalkMinutes,
        double                 walkSpeedFactor,
        ref ushort             bestTargetArrival,
        ref uint               bestTargetStopId,
        bool                   allowDirectTarget = true
    ) {
        Stop stop = stops[(int)fromStopId];
        for (int i = 0; i < stop.TransferCount; i++) {
            int tIndex = (int)(stop.TransferOffset + i);
            if ((uint)tIndex >= (uint)transfers.Length) break;

            Transfer t = transfers[tIndex];
            ushort scaledDur = ScaleWalkDuration(t.DurationMinutes, walkSpeedFactor);
            if (t.TargetStopId >= stops.Length || scaledDur > maxWalkMinutes) continue;

            // Reaching a target station's parent node from its own platform takes 0 extra walk
            bool isTgt = targetSet.Contains(t.TargetStopId);
            if (isTgt && !allowDirectTarget) continue;
            ushort duration    = (isTgt && t.DurationMinutes == 2) ? (ushort)0 : scaledDur;
            var    walkArrival = (ushort)(arrivalTime + duration);
            if (walkArrival < earliestArrival[t.TargetStopId]) {
                earliestArrival[t.TargetStopId] = walkArrival;
                backtrack[t.TargetStopId]       = new(-1, fromStopId, duration, IsTransfer: true, dayOffMinutes);
                if (isTgt && walkArrival < bestTargetArrival) {
                    bestTargetArrival = walkArrival;
                    bestTargetStopId  = t.TargetStopId;
                }
            }
        }
    }

    static int FindFirstConnectionIndex(ReadOnlySpan<Connection> connections, ushort targetDepTime) {
        int low    = 0;
        int high   = connections.Length - 1;
        int result = -1;

        while (low <= high) {
            int mid = low + ((high - low) >> 1);
            if (connections[mid].DepartureTime >= targetDepTime) {
                result = mid;
                high   = mid - 1;
            }
            else low = mid + 1;
        }

        return result;
    }

    static List<JourneyLeg> ReconstructJourney(
        BacktrackEdge[]          backtrack,
        int[]                    tripFirstConn,
        short[]                  tripFirstDayOff,
        HashSet<uint>            originSet,
        uint                     targetStopId,
        ReadOnlySpan<Connection> connections,
        ushort[]                 earliestArrival
    ) {
        List<JourneyLeg> legs        = [ ];
        uint             currentStop = targetStopId;
        int              safetyLimit = connections.Length;
        HashSet<uint>    visited     = [ ];

        while (!originSet.Contains(currentStop) && safetyLimit-- > 0 && visited.Add(currentStop)) {
            BacktrackEdge edge = backtrack[currentStop];

            if (edge.IsTransfer) {
                ushort arrTime = earliestArrival[currentStop];
                var    depTime = (ushort)(arrTime - edge.WalkDuration);

                legs.Add(new(
                    DepartureStopId: edge.WalkFromStopId,
                    ArrivalStopId:   currentStop,
                    DepartureTime:   depTime,
                    ArrivalTime:     arrTime,
                    TripId:          uint.MaxValue,
                    IsTransfer:      true
                ));

                currentStop = edge.WalkFromStopId;
            }
            else {
                if (edge.ConnectionIndex == -1) break;

                ref readonly Connection alightConn = ref connections[edge.ConnectionIndex];
                int                     boardIdx   = edge.BoardConnectionIndex != -1 ? edge.BoardConnectionIndex : tripFirstConn[alightConn.TripId];
                ref readonly Connection boardConn  = ref connections[boardIdx != -1 ? boardIdx : edge.ConnectionIndex];
                short                   boardOff   = edge.BoardConnectionIndex != -1
                    ? edge.BoardDayOffsetMinutes
                    : (boardIdx != -1 ? tripFirstDayOff[alightConn.TripId] : edge.DayOffsetMinutes);

                if (boardConn.DepartureTime + boardOff > alightConn.ArrivalTime + edge.DayOffsetMinutes) {
                    boardConn = ref alightConn;
                    boardOff  = edge.DayOffsetMinutes;
                }

                legs.Add(new(
                    DepartureStopId: boardConn.DepartureStopId,
                    ArrivalStopId:   alightConn.ArrivalStopId,
                    DepartureTime:   (ushort)(boardConn.DepartureTime + boardOff),
                    ArrivalTime:     (ushort)(alightConn.ArrivalTime   + edge.DayOffsetMinutes),
                    TripId:          alightConn.TripId,
                    IsTransfer:      false
                ));

                currentStop = boardConn.DepartureStopId;
            }
        }

        legs.Reverse();
        return MergeConsecutiveSameTripLegs(legs);
    }
}
