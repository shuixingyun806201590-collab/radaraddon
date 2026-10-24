package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * A player's line of sight to a campaign unit (CampaignIntel visual sighting), cheap first (user 10-25; hitch 10-25: VS's ship-aware
 * clip from CampaignIntel was 7.5 % of the server tick). Terrain first: the line is walked over the loaded heightmaps every STEP
 * blocks, and a line two blocks or more under the solid surface (OCEAN_FLOOR: colliding blocks, water not counted, as the clip)
 * for two samples running (a ridge, a hill), away from both ends, is blocked without a ray.
 * Otherwise the full clip runs as before and its answer is kept HOLD ticks per player and unit. Overhangs near the ends (the player
 * under a roof, a unit by a cliff) never count: those samples are skipped and the clip decides. Top-level class.
 */
final class CampaignSight {
    private CampaignSight() {}

    static final double STEP = 8, PATH_STEP = 4, END_SKIP = 12, UNDER = 2;
    static final long HOLD = 20;
    private static final Map<Long, long[]> CACHE = new HashMap<>();

    static boolean clear(ServerLevel l, ServerPlayer p, CampaignUnit u, Vec3 eye, Vec3 to, long now) {
        long key = (long) p.getId() * 0x9E3779B97F4A7C15L ^ u.contact;
        long[] hit = CACHE.get(key);
        if (hit != null && now - hit[0] < HOLD) return hit[1] != 0;
        // A line through a chunk that is not loaded: VS's clip loaded it on the server thread (hitch 10-25: 2.3 s tick, getChunkBlocking under
        // CampaignSight). Past the loaded area the player cannot see the unit anyway: not visible, no ray.
        boolean clear = pathLoaded(l, eye, to) && !terrainBlocks(l, eye, to) && l.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p))
                .getType() == HitResult.Type.MISS;
        if (CACHE.size() > 4096) CACHE.clear();
        CACHE.put(key, new long[]{now, clear ? 1 : 0});
        return clear;
    }

    /** True when the line runs under the loaded terrain surface for two samples in a row (unloaded columns: unknown, not blocked). */
    static boolean terrainBlocks(ServerLevel l, Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z, len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 2 * END_SKIP + STEP) return false;
        int under = 0;
        for (double s = END_SKIP; s <= len - END_SKIP; s += STEP) {
            double f = s / len;
            int x = (int) Math.floor(a.x + dx * f), z = (int) Math.floor(a.z + dz * f);
            LevelChunk c = l.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (c == null) { under = 0; continue; }
            int ground = c.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15); // colliding blocks, no fluids: what the COLLIDER / Fluid.NONE clip stops on
            if (a.y + dy * f < ground - UNDER) { if (++under >= 2) return true; }
            else under = 0;
        }
        return false;
    }

    /** Every chunk the line crosses is loaded right now (sampled every PATH_STEP blocks plus the end). */
    static boolean pathLoaded(ServerLevel l, Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dz = b.z - a.z, len = Math.sqrt(dx * dx + dz * dz);
        int steps = Math.max(1, (int) Math.ceil(len / PATH_STEP));
        long last = Long.MIN_VALUE;
        for (int i = 0; i <= steps; i++) {
            double f = (double) i / steps;
            int cx = (int) Math.floor(a.x + dx * f) >> 4, cz = (int) Math.floor(a.z + dz * f) >> 4;
            long key = ((long) cx << 32) ^ (cz & 0xffffffffL);
            if (key == last) continue;
            last = key;
            if (l.getChunkSource().getChunkNow(cx, cz) == null) return false;
        }
        return true;
    }

    static void clear() { CACHE.clear(); }
}
