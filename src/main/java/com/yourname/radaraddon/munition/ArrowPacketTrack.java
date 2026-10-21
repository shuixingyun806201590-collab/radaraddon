package com.yourname.radaraddon.munition;

/** Per-round client packet history for {@link ArrowPacketSmoothing}. Top-level: used from the entity tick. */
public final class ArrowPacketTrack {
    double px, py, pz, lx, ly, lz, dx, dy, dz;
    double gap = 1.0;
    int lastPacketTick;
    boolean seen, showing;
}
