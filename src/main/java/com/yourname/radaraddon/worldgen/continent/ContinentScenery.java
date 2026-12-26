package com.yourname.radaraddon.worldgen.continent;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yourname.radaraddon.worldgen.continent.ContinentCountryside.Material;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;

/** V3 and later. FLUID_SPRINGS follows surface structures, precedes VEGETAL_DECORATION. */
final class ContinentScenery implements ContinentCountryside.Output {
    private final WorldGenRegion region;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private boolean changed;
    private WildlandCover cover;
    private boolean[] claimed;
    private BlockPos riverRoot;
    private double rootReach;

    private ContinentScenery(WorldGenRegion region) { this.region = region; }

    private static final class Palette {
        static final BlockState[] STATES = states();

        static BlockState[] states() {
            Material[] palette = Material.values();
            BlockState[] result = new BlockState[palette.length];
            for (Material material : palette) {
                try {
                    result[material.ordinal()] = BlockStateParser.parseForBlock(
                            BuiltInRegistries.BLOCK.asLookup(),material.id,false).blockState();
                } catch (CommandSyntaxException failure) {
                    throw new IllegalArgumentException("Invalid scenery material " + material.id, failure);
                }
            }
            return result;
        }
    }

    static boolean place(WorldGenLevel level, BlockPos origin, TerrainWorldSnapshot snapshot) {
        if (!(level instanceof WorldGenRegion region) || !snapshot.isCurrent()) return false;
        int bx = origin.getX() & ~15, bz = origin.getZ() & ~15;
        if (region.getCenter().getMinBlockX() != bx || region.getCenter().getMinBlockZ() != bz) return false;
        var writer = new ContinentScenery(region);
        try {
            writer.survey(snapshot,bx,bz);
            // Preserve the original site -> slope order, then replay sparse ground cover. This
            // prevents carpets, trees and fallen wood from influencing the slope height field.
            if (snapshot.guide().version >= ContinentGuide.TERRACES)
                writer.changed |= TerraceSurface.place(level,origin,snapshot);
            if (writer.cover != null && snapshot.isCurrent()) {
                writer.changed |= writer.cover.finish(writer.claimed);
                if (writer.riverRoot != null)
                    writer.changed |= ContinentForest.riverside(region,writer.riverRoot,snapshot,writer.rootReach);
            }
            return writer.changed;
        } finally {
            if (writer.cover != null) writer.cover.release();
        }
    }

    private void survey(TerrainWorldSnapshot snapshot, int bx, int bz) {
        var guide = snapshot.guide();
        // No fields or stone yards on the roof of a sea arch or a giant tree.
        if (guide.hasWater() && WonderLayout.forGuide(guide).at(bx+8, bz+8, 10) != null) return;
        boolean modern = guide.version >= ContinentGuide.WILDLANDS;
        boolean uniform = snapshot.table().flagged(bx,bz);
        if (modern && uniform && !ContinentGenerationSurface.protectedColumn(snapshot,bx,bz)) return;
        int cx = ContinentCountryside.center(bx), cz = ContinentCountryside.center(bz);
        var site = ContinentCountryside.site(guide.seed,cx,cz,
                guide.erosion(cx,cz),guide.vegBias(cx,cz),guide.coast(cx,cz),modern);
        boolean district = site.touches(bx,bz);
        boolean waterNearby = guide.cell < 16 || guide.nearWater(bx,bz) || guide.nearWater(bx+15,bz)
                || guide.nearWater(bx,bz+15) || guide.nearWater(bx+15,bz+15);
        if (!district && !waterNearby && (!modern || guide.coast(bx+8,bz+8) < -320)) return;
        var chunk = region.getChunk(bx >> 4, bz >> 4, ChunkStatus.CARVERS, false);
        if (chunk == null || chunk.getStatus().isOrAfter(ChunkStatus.FEATURES) || modern && chunk.isUpgrading()) return;
        for (var reference : chunk.getAllReferences().entrySet()) {
            if (!reference.getValue().isEmpty() &&
                    reference.getKey().step() == GenerationStep.Decoration.SURFACE_STRUCTURES) return;
        }
        var plan = district ? new ContinentCountryside(site,bx,bz,this) : null;
        cover = modern ? new WildlandCover(region,chunk,bx,bz,guide.seed) : null;
        BlockPos.MutableBlockPos p = pos;
        double[] water = new double[6];
        boolean any = false;
        for (int i = 0; i < 256; i++) {
            int x = bx + (i & 15), z = bz + (i >> 4);
            if ((!modern || !uniform) && !ContinentGenerationSurface.protectedColumn(snapshot,x,z)) continue;
            boolean shore = (!modern || waterNearby) && guide.water(x,z,water);
            if (shore && water[0] < 0) {
                int bed=(int)Math.floor(water[1]), depth=(int)water[2]-bed;
                if (depth>0 && depth<=10 && water[0]>-16 && bed>chunk.getMinBuildHeight()
                        && chunk.getBlockState(p.set(x,bed,z)).is(Blocks.GRAVEL)
                        && ContinentNaturalSurface.ground(chunk.getBlockState(p.set(x,bed-1,z)))
                        && chunk.getBlockState(p.set(x,bed+1,z)).is(Blocks.WATER)
                        && chunk.getBlockState(p).getFluidState().isSource()) {
                    boolean marine = guide.coast(x,z)<140;
                    if (modern) {
                        int surface = bed + depth;
                        if (!cover.temperate(i,surface)) continue;
                        boolean clear = depth <= 3 && surface + 1 < chunk.getMaxBuildHeight()
                                && chunk.getBlockState(p.set(x,surface,z)).is(Blocks.WATER)
                                && chunk.getBlockState(p).getFluidState().isSource()
                                && chunk.getBlockState(p.set(x,surface+1,z)).isAir();
                        ContinentCountryside.shallows(this,guide.seed,x,bed,z,depth,marine,clear,
                                ContinentCountryside.reach(guide.seed,x,surface,z,water));
                    } else ContinentCountryside.margin(this,guide.seed,x,bed,z,depth,marine);
                }
                continue;
            }
            boolean bank=shore && water[0] < (modern ? 32 : 18);
            if (!modern && !bank && !district) continue;
            // WORLD_SURFACE includes fluids and roofs. We never tunnel through these to find soil.
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
            if (y < (bank ? 62 : 63) || y + (bank || !district ? 3 : 29) >= chunk.getMaxBuildHeight()) continue;
            BlockState top = chunk.getBlockState(p.set(x,y,z));
            boolean soil = top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.DIRT) || top.is(Blocks.COARSE_DIRT)
                    || top.is(Blocks.PODZOL);
            boolean sand=top.is(Blocks.SAND) || top.is(Blocks.RED_SAND);
            if (!soil && !(bank && (sand || top.is(Blocks.CLAY) || top.is(Blocks.MUD))) && !top.is(Blocks.STONE) && !top.is(Blocks.ANDESITE) && !top.is(Blocks.GRAVEL)
                    && !top.is(Blocks.GRANITE) && !top.is(Blocks.DIORITE)) continue;
            if (top.hasBlockEntity() || !top.getFluidState().isEmpty()
                    || !ContinentNaturalSurface.ground(chunk.getBlockState(p.set(x,y-1,z)))) continue;
            if (bank && modern) {
                if (!cover.temperate(i,y)) continue;
                double reach = ContinentCountryside.reach(guide.seed,x,y,z,water);
                if (riverRoot == null && soil && water[0] >= 2 && water[0] <= 8
                        && ContinentForest.riversideSite(guide.seed,x,z)) {
                    riverRoot = new BlockPos(x,y+1,z);
                    rootReach = reach;
                    continue;
                }
                int wl = (int)water[2];
                boolean reed = false, lower = y == wl + 1;
                if ((soil || sand) && water[0]<2 && (y == wl || lower)) {
                    BlockState support = chunk.getBlockState(p.set(x,wl,z));
                    if ((support.is(net.minecraft.tags.BlockTags.DIRT) || support.is(Blocks.SAND) || support.is(Blocks.RED_SAND))
                            && support.getFluidState().isEmpty() && !support.hasBlockEntity()
                            && ContinentNaturalSurface.ground(chunk.getBlockState(p.set(x,wl-1,z)))) {
                        for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                            int ax=x+dir.getStepX(), az=z+dir.getStepZ();
                            if ((ax&~15)!=bx || (az&~15)!=bz) continue;
                            BlockState source = chunk.getBlockState(p.set(ax,wl,az));
                            if (source.is(Blocks.WATER) && source.getFluidState().isSource()) {
                                reed = true;
                                break;
                            }
                        }
                    }
                }
                if (!ContinentCountryside.floodplain(this,guide.seed,x,y,z,water[0],soil,sand,
                        reed,reed && lower,reach) && top.is(Blocks.GRASS_BLOCK)) cover.survey(i,y);
                continue;
            }
            if (bank) {
                // Leave this column blocked in the farm survey, including immediately beside the water.
                boolean reed=false;
                if ((soil || sand) && water[0]<2 && y==(int)water[2]) {
                    for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                        int ax=x+dir.getStepX(), az=z+dir.getStepZ();
                        if ((ax&~15)==bx && (az&~15)==bz && chunk.getBlockState(p.set(ax,y,az)).is(Blocks.WATER)) {
                            reed=true; break;
                        }
                    }
                }
                ContinentCountryside.shoreline(this,guide.seed,x,y,z,water[0],soil,sand,reed);
                continue;
            }
            if (modern && top.is(Blocks.GRASS_BLOCK)) cover.survey(i,y);
            if (district) {
                plan.soil[i] = soil;
                plan.h[i] = y;
                any = true;
            }
        }
        if (any) {
            plan.decorate(modern);
            claimed = plan.used;
        }
    }

    @Override public void put(int x, int y, int z, Material block) {
        changed |= region.setBlock(pos.set(x,y,z), Palette.STATES[block.ordinal()], 2);
    }
}
