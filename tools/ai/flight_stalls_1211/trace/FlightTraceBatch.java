package flightperf.trace;

/** Immutable handoff; only the writer formats strings or touches files. */
record FlightTraceBatch(long thread,long sequence,int firstFlight,int lastFlight,long start,long end,
                        long probeNs,boolean partial,long dropped,long errors,long[] values) {}
