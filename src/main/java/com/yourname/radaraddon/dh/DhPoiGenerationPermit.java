package com.yourname.radaraddon.dh;

import java.util.concurrent.atomic.AtomicBoolean;

final class DhPoiGenerationPermit {
    private final DhPoiGenerationGate gate;
    private final long epoch;
    private final AtomicBoolean released = new AtomicBoolean();
    DhPoiGenerationPermit(DhPoiGenerationGate gate, long epoch) { this.gate = gate; this.epoch = epoch; }
    void release() { if (released.compareAndSet(false, true)) gate.release(epoch); }
}
