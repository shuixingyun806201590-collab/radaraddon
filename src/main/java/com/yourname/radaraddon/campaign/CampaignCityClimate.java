package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityNature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CITY-36 (user 11-13 "研究一下怎么做自然景观"): the climate round a town site - which trees, reeds, rocks and turf its fringe
 * takes ({@link CityNature#climate}) - from the world's biomes: its middle and eight points round it at 0.6 of its radius, the middle
 * counting twice, the most of them. Each point read just over the ground of the town's snapshot (3D biomes: at sea level under a
 * mountain lie its caves). A chunk not loaded gives the generator's biome (the level does not load it for this), so a site's
 * climate is the same every time it is asked and a town replanned after a restart is planned the same. Not saved (no new key in the
 * town's data): worked out once per site from its snapshot and kept for the session. Server thread.
 */
final class CampaignCityClimate {
    private CampaignCityClimate() {}

    private static final Map<Long, Integer> SITES = new ConcurrentHashMap<>();

    /** The climate of the town site at (x, z) of radius r over its snapshot {@code h} (null: not read yet, sea level, not kept). */
    static int at(ServerLevel l, int x, int z, int r, CityHeights h) {
        long key = ((long) x << 32) ^ (z & 0xFFFFFFFFL) ^ ((long) r << 52);
        if (h != null) {
            Integer got = SITES.get(key);
            if (got != null) return got;
        }
        int[] votes = new int[CityNature.CLIMATES.length];
        int middle = CityNature.TEMPERATE;
        for (int k = -1; k < 8; k++) {
            double a = k * Math.PI / 4;
            int px = k < 0 ? x : x + (int) Math.round(Math.cos(a) * r * 0.6), pz = k < 0 ? z : z + (int) Math.round(Math.sin(a) * r * 0.6);
            int y = h == null ? l.getSeaLevel() : Math.max(h.ground(px, pz), h.sea) + 1;
            Holder<Biome> b = l.getBiome(new BlockPos(px, y, pz));
            int c = CityNature.climate(b.unwrapKey().map(e -> e.location().getPath()).orElse(""));
            votes[c] += k < 0 ? 2 : 1;
            if (k < 0) middle = c;
        }
        int best = middle;
        for (int c = 0; c < votes.length; c++) if (votes[c] > votes[best]) best = c;
        if (h != null) SITES.put(key, best);
        return best;
    }

    /** Server stopped: the sites forgotten (another world's could share coordinates). */
    static void clear() {
        SITES.clear();
    }
}
