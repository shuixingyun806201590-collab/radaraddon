package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.CampaignRuntime;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** A surface lock needs positive evidence of water. Never query/generate unloaded terrain to acquire a target. */
public final class NavalTargets {
    private NavalTargets() {}

    public static boolean antiShip(FleetRound round) {
        return round != null && FleetRackKinds.isAntiShip(round.rackKind());
    }

    /** Generic ARH may engage land or air. Only an actual naval round imposes the water test. */
    public static boolean allowedArh(ServerLevel level, Entity missile, long id) {
        return id != 0 && !TargetIff.friendlyLaunch(level,missile,id)
                && (!antiShip(FleetRound.of(missile)) || surface(level,id));
    }

    public static boolean reject(ServerLevel level, Entity missile, long id) {
        return id != 0 && antiShip(FleetRound.of(missile))
                && (TargetIff.friendlyLaunch(level, missile, id) || !surface(level, id));
    }

    public static boolean surface(ServerLevel level, long id) {
        if (id <= 0 || TaovAllyIff.isAircraft(level, id)) return false;
        var unit = CampaignRuntime.unit(level, id);
        if (unit != null) {
            if (!unit.alive() || unit.kind != CampaignKind.SHIP) return false;
            // An authoritative virtual warship has no VS hull until it materializes.
            if (!unit.live()) return true;
            id = unit.shipId;
        }
        AABB box = VsPhysics.worldBounds(VsPhysics.shipById(level, id));
        if (box == null || !Double.isFinite(box.minY) || !Double.isFinite(box.maxY)) return false;
        double x = (box.minX + box.maxX) * .5, z = (box.minZ + box.maxZ) * .5;
        if (!Double.isFinite(x) || !Double.isFinite(z)) return false;
        // A sloping beach or a canal alongside a tank is not enough. Use a majority of the
        // hull's inner footprint and require the centre column itself to be wet.
        boolean centre = wet(level, box, x, z);
        if (!centre) return false;
        double dx = Mth.clamp(box.getXsize() * .25, 1, 8);
        double dz = Mth.clamp(box.getZsize() * .25, 1, 8);
        int sides = (wet(level, box, x - dx, z) ? 1 : 0) + (wet(level, box, x + dx, z) ? 1 : 0)
                + (wet(level, box, x, z - dz) ? 1 : 0) + (wet(level, box, x, z + dz) ? 1 : 0);
        return enoughWater(centre, sides);
    }

    static boolean enoughWater(boolean centre, int sides) {
        return centre && sides >= 2;
    }

    private static boolean wet(ServerLevel level, AABB box, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        var chunk = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
        if (chunk == null) return false;
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, bx & 15, bz & 15);
        if (top < level.getMinBuildHeight() || !waterline(box.minY, box.maxY, top + 1)) return false;
        var state = chunk.getBlockState(new BlockPos(bx, top, bz));
        return state.getFluidState().is(FluidTags.WATER) && !state.blocksMotion();
    }

    static boolean waterline(double bottom, double top, int surfaceY) {
        return bottom <= surfaceY + 1 && top >= surfaceY - 1;
    }
}
