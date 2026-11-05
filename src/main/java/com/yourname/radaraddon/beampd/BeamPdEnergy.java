package com.yourname.radaraddon.beampd;

import net.minecraftforge.energy.EnergyStorage;

/**
 * LZ-1 Forge Energy buffer: any face receives up to FE_RECEIVE per tick, nothing can be pulled out (only the turret draws,
 * through {@link #draw}). Top-level (capability object on the server tick path).
 */
public final class BeamPdEnergy extends EnergyStorage {
    private final Runnable changed;

    public BeamPdEnergy(Runnable changed) {
        super(BeamPdTuning.FE_CAPACITY, BeamPdTuning.FE_RECEIVE, 0);
        this.changed = changed;
    }

    @Override
    public int receiveEnergy(int maxReceive, boolean simulate) {
        int n = super.receiveEnergy(maxReceive, simulate);
        if (n > 0 && !simulate) changed.run();
        return n;
    }

    /** Turret draw: all or nothing. */
    public boolean draw(int fe) {
        if (fe <= 0) return true;
        if (energy < fe) return false;
        energy -= fe;
        changed.run();
        return true;
    }

    public void set(int fe) {
        energy = Math.max(0, Math.min(capacity, fe));
    }
}
