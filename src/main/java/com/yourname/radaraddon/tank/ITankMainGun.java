package com.yourname.radaraddon.tank;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Coordinates exposed to sights and seated operators are always in world space, except for the installation facing. */
public interface ITankMainGun {
    int caliber();
    Direction facing();
    Vec3 pivotWorld();
    Vec3 muzzleWorld();
    Vec3 directionWorld();
    void setAimCommand(Vec3 desiredWorldDir, double lasedRangeMeters, boolean stabilized);
    boolean selectAmmoType(TankAmmoKind kind);
    boolean forceAmmoType(TankAmmoKind kind);
    boolean requestFire(UUID gunnerId);
    TankReloadSnapshot getReloadSnapshot();
    /** The designator's current aim point. Null when the sight has stopped driving the beam. */
    @Nullable Vec3 getGuidanceBeamSource();
}
