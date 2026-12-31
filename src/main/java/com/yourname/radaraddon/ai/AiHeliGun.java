package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.ai.tac.HeliPlanner;
import com.yourname.radaraddon.ai.tac.TacV;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Shared rotary gun for graph and campaign pilots. */
public final class AiHeliGun {
    public static final double FIRE_HORIZ = 520.0;
    private int spawned;
    public void rest() { spawned = 0; }
    public void tick(ServerLevel level, Object ship, long host, Object targetShip, Vec3 velocity,
            double x, double y, double z) {
        Vec3 own = VS2ReflectionHelper.getRawPositionInWorld(ship);
        if (own == null) own = VS2ReflectionHelper.getShipPos(ship);
        Vec3 nose = VS2ReflectionHelper.transformDirectionToWorld(ship, new Vec3(0, 0, 1));
        Vec3 point = sweep(own, new Vec3(x,y,z), velocity, level.getGameTime());
        spawned = AiNoseGun.engage(level, ship, host, AircraftCannonProfile.ROTARY_20, own, nose, point, velocity, .87);
    }

    public static Vec3 sweep(Vec3 own, Vec3 target, Vec3 velocity, long tick) {
        if (own == null || velocity != null && velocity.lengthSqr() > 100) return target;
        TacV point = HeliPlanner.sweep(new TacV(own.x,own.y,own.z), new TacV(target.x,target.y,target.z), tick / 20.0);
        return new Vec3(point.x,point.y,point.z);
    }
    public int takeSpawned() { int count = spawned; spawned = 0; return count; }
}
