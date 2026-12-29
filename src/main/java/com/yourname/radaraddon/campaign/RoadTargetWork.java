package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One cooperative construction request at a time. prepareRoad queues missing terrain on the
 * existing asynchronous campaign backend. No worker may read or write a Minecraft level.
 */
final class RoadTargetWork {
    static final int WRITES = 8, READS = 16, MAX_SUPPORT = 12;
    final RoadTargetSite site;
    final long started;
    boolean survey;
    private int column, low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;

    RoadTargetWork(RoadTargetSite site, boolean survey, long tick) {
        this.site = site;
        this.survey = survey;
        started = tick;
    }

    /** True releases the request, both on completion and on rejection. */
    boolean step(ServerLevel level, CampaignSavedData campaign, RoadTargetData data, long until) {
        if (!CampaignConstruction.prepareRoad(level, data.owner, site.x - 4, site.z - 4, site.x + 4, site.z + 4))
            return false;
        int reads = 0;
        if (column < RoadTargetPlan.COLUMNS) {
            while (column < RoadTargetPlan.COLUMNS && reads++ < READS && System.nanoTime() < until) {
                int index = column++;
                BlockPos p = site.pos(site.plan.cells.get(index));
                if (!survey) {
                    if (!clearToResume(level, p, index)) return true;
                    continue;
                }
                int x = p.getX(), z = p.getZ(), top = CampaignVillages.surface(level, x, z);
                if (top <= level.getMinBuildHeight() + MAX_SUPPORT || top + 7 >= level.getMaxBuildHeight()
                        || Math.abs(top - site.y) > 5 || !campaign.regions.get(site.zone()).contains(x, z)
                        || CampaignRoadQuery.isPlanned(level, x, z) || CampaignRoadQuery.isRoad(level, x, z)
                        || CampaignTerrain.protectedArea(level, x, z) || CampaignNuke.ruined(campaign, x, z)) return true;
                BlockPos grade = p.atY(top - 1);
                BlockState soil = CampaignVillages.state(level, grade);
                if (soil == null || soil.hasBlockEntity() || !soil.getFluidState().isEmpty()
                        || !natural(soil) || CampaignVillages.owns(level, grade)
                        || CampaignRoads.placedByRoads(level, grade, soil) || CampaignProtection.locked(level, grade))
                    return true;
                low = Math.min(low, top);
                high = Math.max(high, top);
                if (high - low > 2) return true;
                // Reject the entire site before laying the first block if anything occupies its volume.
                for (int y = top; y <= top + 8; y++) {
                    BlockState old = CampaignVillages.state(level, p.atY(y));
                    if (!open(old)) return true;
                }
            }
            if (column < RoadTargetPlan.COLUMNS || !survey) return false;
            site.y = high;
            survey = false;
            data.add(site);
            data.setDirty();
            return false;
        }

        // Recheck each column against live edits. Supports only fill the open interval below
        // the slab, never excavate terrain or write into a player-built basement.
        int writes = 0;
        while (site.cursor < site.plan.cells.size() && reads++ < READS && writes < WRITES && System.nanoTime() < until) {
            RoadTargetCell cell = site.plan.cells.get(site.cursor);
            BlockPos p = site.pos(cell);
            BlockState old = CampaignVillages.state(level, p);
            if (old == null) return false;
            BlockState want = CampaignCityBuild.state("minecraft:" + cell.block());
            if (old != want) {
                if (cell.y() == 0 && open(old)) {
                    int gap = supportDepth(level, p);
                    if (gap < 0) return true;
                    for (int h = gap; h > 0; h--) {
                        if (writes >= WRITES || System.nanoTime() >= until) return false;
                        if (!write(level, p.below(h), Blocks.ANDESITE.defaultBlockState())) return true;
                        writes++;
                    }
                }
                if (writes >= WRITES || System.nanoTime() >= until) return false;
                if (!write(level, p, want)) return true;
                writes++;
            }
            site.cursor++;
            data.setDirty();
        }
        if (site.cursor < site.plan.cells.size()) return false;
        site.finished();
        data.setDirty();
        return true;
    }

    // A player may have built on the ruins while the deadline ran. Check the whole volume
    // (including empty interior cells) before the first write and after every interruption.
    private boolean clearToResume(ServerLevel level, BlockPos floor, int index) {
        for (int y = 0; y < RoadTargetPlan.HEIGHT; y++) {
            BlockState current = CampaignVillages.state(level, floor.above(y));
            if (open(current)) continue;
            var expected = site.plan.at(index, y);
            if (expected == null || current != CampaignCityBuild.state("minecraft:" + expected.block())) return false;
        }
        return supportDepth(level, floor) >= 0;
    }

    // Do not use canBeReplaced() as a general building permit. In particular, leave
    // waterlogged furniture, snow layers, crops, saplings and modded fixtures alone.
    private static boolean open(BlockState state) {
        return state != null && !state.hasBlockEntity() && state.getFluidState().isEmpty()
                && (state.isAir() || state.is(Blocks.GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.DEAD_BUSH) || state.is(Blocks.FIRE));
    }

    private static boolean natural(BlockState state) {
        return state.getBlock() instanceof com.yourname.radaraddon.worldgen.continent.TerraceBlock
                || CampaignVillages.naturalGround(state);
    }

    private static int supportDepth(ServerLevel level, BlockPos p) {
        for (int h = 1; h <= MAX_SUPPORT + 1; h++) {
            BlockState state = CampaignVillages.state(level, p.below(h));
            if (state == null || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return -1;
            if (state.is(Blocks.ANDESITE) || natural(state)) return h - 1;
            if (!open(state)) return -1;
        }
        return -1;
    }

    private static boolean write(ServerLevel l, BlockPos p, BlockState want) {
        int x = p.getX(), z = p.getZ();
        BlockState old = CampaignVillages.state(l, p);
        return open(old)
                && !CampaignVillages.owns(l, p) && !CampaignProtection.locked(l, p)
                && !CampaignRoadQuery.isPlanned(l, x, z) && !CampaignRoadQuery.isRoad(l, x, z)
                && !CampaignRoads.placedByRoads(l, p, old) && !CampaignTerrain.protectedArea(l, x, z)
                && CampaignFarPreparation.setBlock(l, p, want, CampaignRoadBuilder.FLAGS);
    }
}
