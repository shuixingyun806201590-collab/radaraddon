package com.yourname.radaraddon.munition.runtime;

/** Persistent logical penetration state, separate from entity/legacy NBT motion. */
public final class MunitionContactState {
    public boolean armed;
    public double remainingLayers;
    public long sequence,appliedSequence;
    public boolean valid() {
        return Double.isFinite(remainingLayers)&&remainingLayers>=0&&remainingLayers<=7
            &&sequence>=0&&sequence<Long.MAX_VALUE&&appliedSequence>=0&&appliedSequence<=sequence;
    }
}
