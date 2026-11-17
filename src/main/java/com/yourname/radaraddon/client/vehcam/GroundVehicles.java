package com.yourname.radaraddon.client.vehcam;

import com.yourname.radaraddon.client.TrackDriveFx;
import com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.HashMap;
import java.util.Map;

/**
 * CAM-1: is this VS ship a ground vehicle (our tracks or wheels on it)? Client side, cached per ship for
 * {@link #RECHECK_TICKS}: a track ship is known from {@link TrackDriveFx}; otherwise the ship's shipyard box is scanned for
 * already loaded wheel block entities (tracks, tyres, standard wheels all extend {@link WheelBlockEntityBase}; read only, no
 * chunk loads). Top-level.
 */
@OnlyIn(Dist.CLIENT)
public final class GroundVehicles {
    private GroundVehicles() {}

    public static final long RECHECK_TICKS = 40;
    /** The shipyard box is not scanned past this many blocks a side (a huge ship: whatever is in the first part decides). */
    static final int SCAN_MAX = 96;

    private static final Map<Long, long[]> CACHE = new HashMap<>();   // id -> {checkedAt, ground 0/1}

    public static boolean isGround(Level level, Object ship) {
        long id = VsPhysics.shipId(ship);
        if (id <= 0 || level == null) return false;
        if (TrackDriveFx.isTrackShip(id)) return true;
        long now = level.getGameTime();
        long[] c = CACHE.get(id);
        if (c != null && now >= c[0] && now - c[0] < RECHECK_TICKS) return c[1] != 0;
        boolean ground = scan(level, ship);
        if (CACHE.size() > 256) CACHE.clear();
        CACHE.put(id, new long[]{now, ground ? 1 : 0});
        return ground;
    }

    static boolean scan(Level level, Object ship) {
        AABB b = VsPhysics.localBounds(ship);
        if (b == null) return false;
        int x0 = (int) Math.floor(b.minX), y0 = (int) Math.floor(b.minY), z0 = (int) Math.floor(b.minZ);
        int x1 = Math.min((int) Math.floor(b.maxX), x0 + SCAN_MAX), y1 = Math.min((int) Math.floor(b.maxY), y0 + SCAN_MAX);
        int z1 = Math.min((int) Math.floor(b.maxZ), z0 + SCAN_MAX);
        boolean[] found = {false};
        ExistingBlockEntities.forEachBox(level, x0, y0, z0, x1, y1, z1, be -> {
            if (!found[0] && be instanceof WheelBlockEntityBase) {
                var p = be.getBlockPos();
                if (p.getY() >= y0 && p.getY() <= y1) found[0] = true;
            }
        });
        return found[0];
    }

    public static void clear() {
        CACHE.clear();
    }
}
