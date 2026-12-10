package com.yourname.radaraddon.dhground;

import java.util.concurrent.atomic.AtomicBoolean;

/** A physical vanilla future outlives our cancelled subscriber; release is idempotent across completion/stop races. */
final class DhGroundObjectGenerationPermit {
    private final DhGroundObjectGenerationGate gate;
    private final long epoch;
    private final AtomicBoolean released = new AtomicBoolean();
    DhGroundObjectGenerationPermit(DhGroundObjectGenerationGate gate, long epoch) { this.gate = gate; this.epoch = epoch; }
    void release() { if (released.compareAndSet(false, true)) gate.release(epoch); }
}
