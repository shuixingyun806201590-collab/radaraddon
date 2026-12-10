package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPondPos;
import com.yourname.radaraddon.campaign.city.CityPondWorld;
import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Loaded-block/journal boundary for one city's selected water scenery. */
final class CampaignCityPondLevel implements CityPondWorld {
    private final ServerLevel level;
    private final CampaignRoadJournal journal;
    private final RoadGroundProbe ground;
    private final int cx, cz, radius;
    private final java.util.function.Consumer<CityPondPos> missing;
    private final java.util.function.Predicate<CityPondPos> prepared;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    CampaignCityPondLevel(ServerLevel level, CampaignRoadJournal journal, RoadGroundProbe ground, int cx, int cz, int radius) {
        this(level, journal, ground, cx, cz, radius, null);
    }

    CampaignCityPondLevel(ServerLevel level, CampaignRoadJournal journal, RoadGroundProbe ground, int cx, int cz, int radius,
            java.util.function.Consumer<CityPondPos> missing) {
        this(level, journal, ground, cx, cz, radius, missing, null);
    }

    CampaignCityPondLevel(ServerLevel level, CampaignRoadJournal journal, RoadGroundProbe ground, int cx, int cz, int radius,
            java.util.function.Consumer<CityPondPos> missing, java.util.function.Predicate<CityPondPos> prepared) {
        this.level = level; this.journal = journal; this.ground = ground; this.cx = cx; this.cz = cz; this.radius = radius;
        this.missing = missing; this.prepared = prepared;
    }

    private BlockPos at(CityPondPos p) { return pos.set(p.x(), p.y(), p.z()); }
    @Override public boolean loaded(CityPondPos p) {
        // A durable fill cannot borrow the incidental residency of another city/player and then wait while keeping its old hold.
        if (prepared != null && !prepared.test(p)) return false;
        if (level.getChunkSource().getChunkNow(p.x() >> 4, p.z() >> 4) != null) return true;
        if (missing != null) missing.accept(p);
        return false;
    }
    @Override public boolean inside(CityPondPos p) {
        double dx = (double) p.x() - cx, dz = (double) p.z() - cz;
        return p.y() >= level.getMinBuildHeight() && p.y() < level.getMaxBuildHeight() && dx * dx + dz * dz <= (double) radius * radius;
    }
    @Override public boolean editable(CityPondPos p) {
        BlockPos q = at(p);
        return !CampaignVillages.owns(level, q) && !CampaignProtection.locked(level, q)
                && level.getBlockState(q).getBlock() instanceof LiquidBlock
                && ground.classify(p.x(), p.y(), p.z()) != RoadGroundProbe.KEEP;
    }
    @Override public int fluid(CityPondPos p) { return CampaignCityPonds.kind(level.getFluidState(at(p))); }
    @Override public boolean seal(CityPondPos p) { return put(p, Blocks.DIRT.defaultBlockState()); }
    @Override public boolean water(CityPondPos p) { return put(p, Blocks.WATER.defaultBlockState()); }
    private boolean put(CityPondPos p, BlockState want) {
        BlockPos q = at(p).immutable();
        BlockState before = level.getBlockState(q);
        if (!level.setBlock(q, want, CampaignCityWork.FLAGS)) return false;
        journal.note(q, before, want);
        CampaignFarPreparation.changed(level, p.x() >> 4, p.z() >> 4);
        return true;
    }
}
