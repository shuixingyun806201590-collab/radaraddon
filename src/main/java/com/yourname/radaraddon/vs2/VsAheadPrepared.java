package com.yourname.radaraddon.vs2;

import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;

/** Published once through the ready queue; terrain updates are never reused or mutated. */
public final class VsAheadPrepared {
    public final TerrainUpdate[] updates;
    public final int[] highest;
    private VsAheadPreparation owner;
    private final int reserved;
    VsAheadPrepared(TerrainUpdate[] updates, int[] highest, VsAheadPreparation owner, int reserved) {
        this.updates=updates; this.highest=highest; this.owner=owner; this.reserved=reserved;
    }
    /** Server-thread consumption, including stale, failed coverage, and already-real columns. */
    public void release() {
        if(owner!=null) { owner.release(reserved); owner=null; }
    }
}
