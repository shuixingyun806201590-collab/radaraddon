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
import net.minecraft.world.level.chunk.ChunkAccess;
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
        // Capture natural heights before scenery writes, but leave claimed foundations intact.
        TerraceSurface slopes = TerraceSurface.prepare(region, snapshot, bx, bz);
        try {
            writer.survey(snapshot, bx, bz);
            if (slopes != null && snapshot.isCurrent())
                writer.changed |= slopes.cut(snapshot, bx, bz, region.getSeaLevel(), writer.claimed);
            if (writer.cover != null && snapshot.isCurrent()) {
                writer.changed |= writer.cover.finish(writer.claimed);
                if (writer.riverRoot != null)
                    writer.changed |= ContinentForest.riverside(region,writer.riverRoot,snapshot,writer.rootReach);
            }
            return writer.changed;
        } finally {
            if (slopes != null) slopes.release();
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
        if (plan != null) margin(snapshot, plan, bx, bz, modern, water);
        var map = TerraceSurface.primed(chunk, Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.WORLD_SURFACE);
        if (map == null) return;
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
            int y = chunk.getHeight(map, x & 15, z & 15);
            if (y < (bank ? 62 : 63) || y + (bank || !district ? 3 : 29) >= chunk.getMaxBuildHeight()) continue;
            BlockState top = chunk.getBlockState(p.set(x,y,z));
            boolean soil = soil(top);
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
                        reed = besideWater(chunk, x, wl, z, true);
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
                    reed = besideWater(chunk, x, y, z, false);
                }
                ContinentCountryside.shoreline(this,guide.seed,x,y,z,water[0],soil,sand,reed);
                continue;
            }
            if (modern && top.is(Blocks.GRASS_BLOCK)) cover.survey(i,y);
            if (district) {
                plan.sample(i & 15, i >> 4, y, soil);
                any = true;
            }
        }
        if (any) {
            plan.decorate(modern);
            claimed = plan.used;
        }
    }

    private boolean besideWater(ChunkAccess centre, int x, int y, int z, boolean sourceOnly) {
        for (int i = 0; i < 4; i++) {
            int ax = x + (i == 0 ? -1 : i == 1 ? 1 : 0);
            int az = z + (i == 2 ? -1 : i == 3 ? 1 : 0);
            ChunkAccess part = (ax >> 4) == (x >> 4) && (az >> 4) == (z >> 4) ? centre
                    : region.getChunk(ax >> 4, az >> 4, ChunkStatus.CARVERS, false);
            if (part == null) continue;
            BlockState state = part.getBlockState(pos.set(ax, y, az));
            if (state.is(Blocks.WATER) && (!sourceOnly || state.getFluidState().isSource())) return true;
        }
        return false;
    }

    private static boolean soil(BlockState top) {
        return top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.DIRT) || top.is(Blocks.COARSE_DIRT)
                || top.is(Blocks.PODZOL);
    }

    private void margin(TerrainWorldSnapshot snapshot, ContinentCountryside plan, int bx, int bz,
                        boolean modern, double[] water) {
        int pad = plan.padding(modern);
        if (pad == 0) return;
        var guide = snapshot.guide();
        for (int cz = -1; cz <= 1; cz++) for (int cx = -1; cx <= 1; cx++) {
            if (cx == 0 && cz == 0) continue;
            ChunkAccess part = region.getChunk((bx >> 4) + cx, (bz >> 4) + cz, ChunkStatus.CARVERS, false);
            if (part == null) continue;
            part = TerraceSurface.readable(part);
            var type = TerraceSurface.primed(part, Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.OCEAN_FLOOR);
            for (int dz = Math.max(-pad, cz * 16); dz < Math.min(16 + pad, cz * 16 + 16); dz++)
                for (int dx = Math.max(-pad, cx * 16); dx < Math.min(16 + pad, cx * 16 + 16); dx++) {
                    int x = bx + dx, z = bz + dz;
                    if (!ContinentGenerationSurface.protectedColumn(snapshot, x, z)
                            || guide.water(x, z, water) && water[0] < (modern ? 32 : 18)) continue;
                    int y = TerraceSurface.naturalY(part, type, pos, x, z);
                    if (y < 63 || y + 29 >= part.getMaxBuildHeight()) continue;
                    BlockState top = part.getBlockState(pos.set(x, y, z));
                    if (top.getBlock() instanceof TerraceBlock layer) top = layer.material().defaultBlockState();
                    // Finished parcels may already have replaced the topsoil at the same Y.
                    boolean fertile = soil(top) || top.is(Blocks.FARMLAND)
                            || top.is(Blocks.STONE_BRICK_SLAB) && top.getFluidState().isSource();
                    if (!part.getBlockState(pos.set(x, y + 1, z)).getFluidState().isEmpty()
                            || !ContinentNaturalSurface.ground(part.getBlockState(pos.set(x, y - 1, z)))) continue;
                    plan.sample(dx, dz, y, fertile);
                }
        }
    }

    @Override public void put(int x, int y, int z, Material block) {
        if ((x >> 4) != region.getCenter().x || (z >> 4) != region.getCenter().z) return;
        changed |= region.setBlock(pos.set(x,y,z), Palette.STATES[block.ordinal()], 2);
    }
}
