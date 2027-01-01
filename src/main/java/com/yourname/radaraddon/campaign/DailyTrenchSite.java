package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Loaded-only terrain access shared by daily works, including the field drill. */
public interface DailyTrenchSite {
    /** Top non-air block, MIN for an unavailable chunk, MAX for an invalid column. */
    int surface(int x, int z);
    default boolean fits(int base, int height) { return fits(base, height, Integer.MIN_VALUE, Integer.MAX_VALUE); }
    default boolean allowed(int x, int z) { return true; }
    BlockState read(BlockPos pos);
    boolean editable(BlockPos pos, BlockState state);
    boolean protectedAt(BlockPos pos);
    boolean occupied(BlockPos pos);
    boolean write(BlockPos pos, BlockState state);

    static BlockState material(String state) {
        return CampaignCityBuild.state("minecraft:" + state);
    }

    static boolean fits(int base, int height, int minY, int maxY) {
        return height >= 0 && (long)base - 20 >= minY && (long)base + height < maxY;
    }

    private static boolean safe(BlockState s) {
        return s != null && !s.hasBlockEntity() && s.getFluidState().isEmpty();
    }

    static boolean soil(BlockState s) {
        return safe(s) && (NodeSiteWork.soil(s) || FrontSurvey.soil(s));
    }

    static boolean foliage(BlockState s) {
        return safe(s) && NodeSiteWork.foliage(s);
    }

    static boolean vegetation(BlockState s, boolean canopy) {
        return safe(s) && (NodeSiteWork.vegetation(s, canopy) || FrontSurvey.open(s));
    }

    static DailyTrenchSite at(ServerLevel level) {
        boolean live = VS2ReflectionHelper.isLiveMinecraftLevel(level) && level.dimension() == Level.OVERWORLD
                && level.getServer().isSameThread();
        return new DailyTrenchSite() {
            private boolean inside(int x, int z) {
                return live && level.getWorldBorder().isWithinBounds(x, z)
                        && !VS2ReflectionHelper.isShipyardClaimChunk(level, x >> 4, z >> 4);
            }

            public int surface(int x, int z) {
                if (!inside(x,z)) return Integer.MAX_VALUE;
                var chunk = CampaignVillages.chunk(level,x,z);
                if (chunk == null || !FrontSurvey.loaded(level,x,z)) return Integer.MIN_VALUE;
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
                return level.isOutsideBuildHeight(top) ? Integer.MAX_VALUE : top;
            }

            public boolean fits(int base, int height) {
                return live && DailyTrenchSite.fits(base, height, level.getMinBuildHeight(), level.getMaxBuildHeight());
            }

            public boolean allowed(int x, int z) {
                // Run reservations once per column. Never build an entire cold road mask on a block read.
                return inside(x,z) && FrontSurvey.loaded(level,x,z)
                        && !CampaignTrunkRoads.net().reserved(x,z,2)
                        && !TerrainRestoreSites.protectedColumn(level,x,z)
                        && !com.yourname.radaraddon.logistics.TerrainRestoreSites.reserved(level,x,z)
                        && (!CampaignProtection.active(level) || CampaignTrunkRoads.active() || NodeSiteWork.roadsReady(level))
                        && !CampaignVillages.forbidden(level,CampaignSavedData.get(level),x,z);
            }

            public BlockState read(BlockPos p) {
                return !live || level.isOutsideBuildHeight(p) ? null : CampaignVillages.state(level,p);
            }

            public boolean editable(BlockPos p, BlockState state) {
                // The top-down survey already requires a natural canopy before admitting logs.
                if (!live || level.isOutsideBuildHeight(p) || !soil(state) && !vegetation(state,true)) return false;
                var chunk = CampaignVillages.chunk(level,p.getX(),p.getZ());
                return chunk != null && chunk.getBlockState(p) == state
                        && chunk.getBlockEntity(p, LevelChunk.EntityCreationType.CHECK) == null
                        && !protectedAt(p) && !CampaignRoads.placedByRoads(level,p,state);
            }

            public boolean protectedAt(BlockPos p) {
                return !live || CampaignVillages.owns(level,p) || CampaignProtection.locked(level,p);
            }

            public boolean occupied(BlockPos p) {
                return !live || !level.getEntitiesOfClass(LivingEntity.class,new AABB(p),e -> e.isAlive() && !e.isSpectator()).isEmpty();
            }

            public boolean write(BlockPos p, BlockState state) {
                return live && !level.isOutsideBuildHeight(p) && FrontSurvey.loaded(level,p.getX(),p.getZ())
                        && level.setBlock(p,state,Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        };
    }
}
