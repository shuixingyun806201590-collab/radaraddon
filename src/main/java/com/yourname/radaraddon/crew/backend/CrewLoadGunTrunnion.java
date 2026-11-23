package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.turret.TurretTrunnionBlockEntity;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * LOADER-OPEN-1 (card 3.1): one of our trunnions as the open autoloader's gun (a trunnion standing over the carousel, not on
 * an active turret - a turret's own carousel keeps its ring path, unchanged). Elevation by the trunnion's lease as the ring
 * path does it ({@code command(CREW)}) in the loading window; a hand's lease refuses it (the window's fight rule then decides).
 * Server thread. Top-level.
 */
public final class CrewLoadGunTrunnion implements CrewLoadGun {
    private final TurretTrunnionBlockEntity gun;
    private final PitchOrientedContraptionEntity poce;
    private int owner = CrewAutoloaderRules.OWNER_NONE;
    private boolean claimed;
    private long writes;

    private CrewLoadGunTrunnion(TurretTrunnionBlockEntity gun, PitchOrientedContraptionEntity poce) {
        this.gun = gun;
        this.poce = poce;
    }

    @Nullable
    public static CrewLoadGunTrunnion of(@Nullable TurretTrunnionBlockEntity gun) {
        PitchOrientedContraptionEntity p = gun == null || !gun.isAssembled() ? null : gun.gun();
        return p == null || !p.isAlive() ? null : new CrewLoadGunTrunnion(gun, p);
    }

    public TurretTrunnionBlockEntity trunnion() {
        return gun;
    }

    @Override
    public boolean alive() {
        return !gun.isRemoved() && gun.gun() == poce && poce.isAlive();
    }

    @Override
    public Object identity() {
        return poce;
    }

    @Override
    public int bore() {
        return CrewQfBreech.bore(breech());
    }

    @Override
    @Nullable
    public CrewQfBreech.Breech breech() {
        return CrewQfBreech.of(poce);
    }

    @Override
    public double yawDeg() {
        return gun.facing().toYRot();
    }

    @Override
    public double pitchDeg() {
        return gun.pitch();
    }

    @Override
    public double pitchLo() {
        return gun.pitchRange()[0];
    }

    @Override
    public double pitchHi() {
        return gun.pitchRange()[1];
    }

    @Override
    public long shots() {
        return gun.shots();
    }

    @Override
    public int owner() {
        long now = gun.getLevel() == null ? 0 : gun.getLevel().getGameTime();
        int h = gun.lease().holder(now);
        owner = claimed && h == TurretLease.CREW ? CrewAutoloaderRules.OWNER_NONE : CrewAutoloaderRules.leaseOwner(h);
        return owner;
    }

    /** No TAOV on a trunnion: the lease is the pause (level 2 = the write itself, as the crew). */
    @Override
    public int pause() {
        return 0;
    }

    @Override
    public void resume() {
    }

    @Override
    public void renew(long now) {
    }

    /** As the ring path: {@code command(CREW)}; refused while a hand holds the lease (then the window's fight rule decides). */
    @Override
    public boolean writePitch(double deg) {
        if (!alive()) return false;
        boolean free = owner == CrewAutoloaderRules.OWNER_NONE;
        if (!gun.command(TurretLease.CREW, deg, TurretTrunnionBlockEntity.RATE_MAX)) return false;
        if (free) claimed = true;
        writes++;
        return true;
    }

    @Override
    public void releasePitch() {
        if (claimed) gun.lease().release(TurretLease.CREW);
        claimed = false;
    }

    @Override
    public double[] breechFace(double deg) {
        double[] pb = pivotBack();
        double y = Math.toRadians(yawDeg());
        double[] b = CrewAutoloaderGeom.bore(-Math.sin(y), Math.cos(y), deg);
        return CrewAutoloaderGeom.breechFace(new double[]{pb[0], pb[1], pb[2]}, b);
    }

    /** The anchor cell (the breech block, as the ring path's anchor) - nothing behind it. */
    @Override
    public double[] pivotBack() {
        BlockPos c = gun.gunCell();
        return new double[]{c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5, 0};
    }

    @Override
    public BlockPos at() {
        return gun.getBlockPos();
    }

    @Override
    public long writes() {
        return writes;
    }
}
