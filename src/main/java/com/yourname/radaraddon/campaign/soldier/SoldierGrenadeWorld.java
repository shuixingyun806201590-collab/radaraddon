package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Loaded-only world boundary shared by grenade prediction and the live projectile. Server thread. */
public final class SoldierGrenadeWorld {
    /** Vanilla POWER=2.5 explosion rays and the five-block entity/exposure area fit inside this guard. */
    public static final double BLAST_GUARD = 8.0, FLIGHT_GUARD = 1.0;

    private SoldierGrenadeWorld() {}

    public static boolean finite(Vec3 p) {
        // Infantry world coordinates deliberately stop before VS's 2.8e7 shipyard storage area (TK-004).
        return p != null && Double.isFinite(p.y) && SoldierWhere.inWorld(p.x, p.z);
    }

    /** Every column touched by this padded segment must already exist. Never requests a chunk or a ticket. */
    public static boolean loaded(Level level, Vec3 from, Vec3 to, double padding) {
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !finite(from) || !finite(to)
                || !Double.isFinite(padding) || padding < 0 || padding > BLAST_GUARD
                || Math.abs(from.x - to.x) > 64 || Math.abs(from.z - to.z) > 64
                || Math.min(from.y, to.y) < level.getMinBuildHeight() - 32
                || Math.max(from.y, to.y) > level.getMaxBuildHeight() + 64) return false;
        int minX = Mth.floor(Math.min(from.x, to.x) - padding) >> 4;
        int maxX = Mth.floor(Math.max(from.x, to.x) + padding) >> 4;
        int minZ = Mth.floor(Math.min(from.z, to.z) - padding) >> 4;
        int maxZ = Mth.floor(Math.max(from.z, to.z) + padding) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            if (level instanceof ServerLevel server) {
                if (server.getChunkSource().getChunkNow(x, z) == null) return false;
            } else if (!level.hasChunk(x, z)) return false;
        }
        return true;
    }

    /** null means unavailable, not clear. The result includes actual world or loaded ship voxels. */
    public static WorldShipRayHit clip(Level level, Vec3 from, Vec3 to) {
        return loaded(level, from, to, FLIGHT_GUARD) ? WorldShipRayClip.clip(level, from, to, 0L) : null;
    }
}
