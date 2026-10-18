package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.deadlystrike.DsMountedGuns;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Helicopter fire uses the mounted station's stock, aim envelope and cooldown. */
public final class AiHeliGun {
    public static final double FIRE_HORIZ = 200.0;
    private int spawned;
    public void rest() { spawned = 0; }
    public void tick(ServerLevel level, Object ship, long host, Object targetShip, Vec3 velocity,
            double x, double y, double z) {
        spawned = DsMountedGuns.fire(level, ship, host, new Vec3(x, y, z));
    }
    public int takeSpawned() { int count = spawned; spawned = 0; return count; }
}
