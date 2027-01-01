package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Queries only the active server's immutable V9 guide. Never resolves a generator or requests a chunk. */
public final class TrunkFlightEnvelope {
    private TrunkFlightEnvelope() {}

    public static ContinentGuide guide(Level level) {
        if (!(level instanceof ServerLevel server) || level.dimension() != Level.OVERWORLD) return null;
        var snapshot = TerrainWorldSnapshot.capture(server.getServer(), server.getSeed());
        var guide = snapshot == null ? null : snapshot.guide();
        return guide != null && guide.v9() ? guide : null;
    }

    public static ContinentTrunkNet net(Level level) {
        var guide = guide(level);
        return guide == null ? ContinentTrunkNet.EMPTY : guide.trunks();
    }

    /** First free block above the known terrain. Use only the guaranteed solid lower bound
     * in a coast fade. The upper bound is deliberately loose and would invent a mountain.
     * The flight envelope includes towers whereas a radar ray sees the road surface. */
    public static int height(ContinentGuide guide, int x, int z, int seen, int sea, boolean flight) {
        if (guide == null || !guide.v9()) return seen;
        int height = seen;
        var coast = CoastArchetype.bed(guide, x, z);
        if (coast != null && coast.low() >= sea) height = Math.max(height, coast.low() + 1);
        ContinentTrunkNet net = guide.trunks();
        if (net.nearby(x, z)) {
            int natural = Math.max(height, sea) - 1;
            int bank = (int) Math.round(ContinentShaping.trunkTop(guide, x, z, natural));
            if (bank > natural) height = Math.max(height, bank + 1);
            int top = flight ? net.clearance(x, z, 6) : net.surfaceY(x, z);
            if (top != Integer.MIN_VALUE) height = Math.max(height, top + 1);
        }
        return height;
    }

    /** Touching 64-block disks cover the whole heading, even a narrow bridge midway between probes. */
    public static int ahead(ContinentTrunkNet net, double x, double z, double dx, double dz, double reach) {
        if (net == ContinentTrunkNet.EMPTY || net.lines().isEmpty()) return Integer.MIN_VALUE;
        double norm = Math.hypot(dx, dz);
        if (norm < .001) return net.clearance((int) Math.floor(x), (int) Math.floor(z), 12);
        int samples = Math.max(1, (int) Math.ceil(reach / 64));
        double step = reach / (samples * norm);
        int high = Integer.MIN_VALUE;
        for (int i = 0; i <= samples; i++)
            high = Math.max(high, net.clearance((int) Math.floor(x + dx * step * i),
                    (int) Math.floor(z + dz * step * i), 32));
        return high;
    }
}
