package com.yourname.radaraddon.crew.backend;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * LOADER-OPEN-1 (card 3.1): a CBC cannon mount as the open autoloader's gun. Read from CBC 5.8.2's bytecode (card section 6):
 * {@code CannonMountBlockEntity.tick} adds the pitch interface's speed to {@code cannonPitch} every tick (clamped to the
 * mount's limits) and {@code setPitch(float)} only assigns {@code cannonPitch}; TAOV's controllers drive that same interface
 * speed every tick while running (CannonControllerBlockEntity.tickServer -> tickRotation, never let go after a shot). So the
 * elevation is written here only when nobody drives it: the owner allows it ({@link CrewAutoloaderRules#mayTake}; the AI /
 * crew fire control on a CBC mount has no hand-over entry for an autoloader - never granted, card 3.3 last rule: wait) AND the
 * pitch interface is at speed 0. One small step per tick ({@link CrewAutoloaderRules#LAY_STEP}); nothing is forced against
 * another input. Server thread. Top-level.
 */
public final class CrewLoadGunMount implements CrewLoadGun {
    private final ServerLevel level;
    private final CannonMountBlockEntity mount;
    private final PitchOrientedContraptionEntity poce;
    private final BlockPos at;
    private int owner = CrewAutoloaderRules.OWNER_NONE;
    private long writes;

    private CrewLoadGunMount(ServerLevel level, CannonMountBlockEntity mount, PitchOrientedContraptionEntity poce) {
        this.level = level;
        this.mount = mount;
        this.poce = poce;
        this.at = mount.getBlockPos();
    }

    /** The assembled CBC mount at {@code pos} (loaded block entities only); null: none / not assembled. */
    @Nullable
    public static CrewLoadGunMount at(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof CannonMountBlockEntity m)) return null;
        PitchOrientedContraptionEntity p = m.getContraption();
        return p == null || !p.isAlive() ? null : new CrewLoadGunMount(level, m, p);
    }

    /** The gun entity of the assembled CBC mount at {@code pos}; null: none (GroundGunBackend's one-loader check). */
    @Nullable
    public static Object gunAt(ServerLevel level, BlockPos pos) {
        CrewLoadGunMount g = at(level, pos);
        return g == null ? null : g.poce;
    }

    @Override
    public boolean alive() {
        return !mount.isRemoved() && level.isLoaded(at) && level.getBlockEntity(at) == mount && mount.getContraption() == poce && poce.isAlive();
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
        return mount.getYawOffset(1f);
    }

    @Override
    public double pitchDeg() {
        return mount.getPitchOffset(1f);
    }

    /** CBC keeps the mount's limits private and clamps every tick itself: wide here (a loading angle outside is never reached). */
    @Override
    public double pitchLo() {
        return -90;
    }

    @Override
    public double pitchHi() {
        return 90;
    }

    @Override
    public long shots() {
        return -1;
    }

    @Override
    public int owner() {
        owner = GroundGunBackend.loadOwner(level, VsPhysics.shipAt(level, at), at);
        return owner;
    }

    /** No hand-over entry from our AI / crew fire control on a CBC mount: never (they drive its interface speed every tick). */
    @Override
    public boolean granted() {
        return false;
    }

    private boolean driven() {
        KineticBlockEntity pi = mount.getPitchInterface();
        return pi != null && pi.getSpeed() != 0;
    }

    @Override
    public boolean holdPitch(double deg) {
        if (!CrewAutoloaderRules.mayTake(owner, granted()) || driven() || !Double.isFinite(deg)) return false;
        double p = pitchDeg(), n = CrewAutoloaderRules.layStep(p, deg);
        if (Math.abs(n - p) > 1e-6) {
            mount.setPitch((float) n);
            mount.sendData();
            writes++;
        }
        return true;
    }

    @Override
    public void releasePitch() {
        // nothing claimed: the next writer simply drives the interface again
    }

    @Override
    public double[] breechFace(double deg) {
        double[] pb = pivotBack();
        double y = Math.toRadians(yawDeg());
        double[] b = CrewAutoloaderGeom.bore(-Math.sin(y), Math.cos(y), deg);
        double[] anchor = CrewAutoloaderGeom.add(new double[]{pb[0], pb[1], pb[2]}, b, -pb[3]);
        return CrewAutoloaderGeom.breechFace(anchor, b);
    }

    /** The contraption's anchor (CBC: the gun's pivot cell) and the breech block's distance behind it along the bore. */
    @Override
    public double[] pivotBack() {
        BlockPos a = poce.getContraption() == null ? at.above(2) : poce.getContraption().anchor;
        CrewQfBreech.Breech b = breech();
        double back = 0;
        if (b != null) {
            var f = b.fire().getNormal();
            back = -(b.breechPos().getX() * f.getX() + b.breechPos().getY() * f.getY() + b.breechPos().getZ() * f.getZ());
        }
        return new double[]{a.getX() + 0.5, a.getY() + 0.5, a.getZ() + 0.5, back};
    }

    @Override
    public BlockPos at() {
        return at;
    }

    @Override
    public long writes() {
        return writes;
    }
}
