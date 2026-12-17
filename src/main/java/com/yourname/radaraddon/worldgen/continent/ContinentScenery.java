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
        var guide = snapshot.guide();
        // No fields or stone yards on the roof of a sea arch or a giant tree.
        if (guide.hasWater() && WonderLayout.forGuide(guide).at(bx+8, bz+8, 10) != null) return false;
        int cx = ContinentCountryside.center(bx), cz = ContinentCountryside.center(bz);
        var site = ContinentCountryside.site(guide.seed,cx,cz,
                guide.erosion(cx,cz),guide.vegBias(cx,cz),guide.coast(cx,cz));
        // No candidate and no bank close enough for riparian growth.
        if (!site.touches(bx,bz) && !guide.nearWater(bx,bz) && !guide.nearWater(bx+15,bz)
                && !guide.nearWater(bx,bz+15) && !guide.nearWater(bx+15,bz+15)) return false;
        var chunk = region.getChunk(bx >> 4, bz >> 4);
        if (chunk.getStatus().isOrAfter(ChunkStatus.FEATURES)) return false;
        for (var reference : chunk.getAllReferences().entrySet()) {
            if (!reference.getValue().isEmpty() &&
                    reference.getKey().step() == GenerationStep.Decoration.SURFACE_STRUCTURES) return false;
        }
        var writer = new ContinentScenery(region);
        var plan = new ContinentCountryside(site,bx,bz,writer);
        BlockPos.MutableBlockPos p = writer.pos;
        double[] water = new double[6];
        boolean any = false;
        for (int i = 0; i < 256; i++) {
            int x = bx + (i & 15), z = bz + (i >> 4);
            if (!ContinentGenerationSurface.protectedColumn(snapshot,x,z)) continue;
            boolean shore = guide.water(x,z,water);
            if (shore && water[0] < 0) {
                int bed=(int)Math.floor(water[1]), depth=(int)water[2]-bed;
                if (depth>0 && depth<=10 && water[0]>-16 && bed>chunk.getMinBuildHeight()
                        && chunk.getBlockState(p.set(x,bed,z)).is(Blocks.GRAVEL)
                        && ContinentNaturalSurface.ground(chunk.getBlockState(p.set(x,bed-1,z)))
                        && chunk.getBlockState(p.set(x,bed+1,z)).is(Blocks.WATER)
                        && chunk.getBlockState(p).getFluidState().isSource()) {
                    ContinentCountryside.margin(writer,guide.seed,x,bed,z,depth,guide.coast(x,z)<140);
                }
                continue;
            }
            boolean bank=shore && water[0]<18;
            if (!bank && !site.touches(bx,bz)) continue;
            // WORLD_SURFACE includes fluids and roofs. We never tunnel through these to find soil.
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
            if (y < (bank ? 62 : 63) || y + (bank ? 3 : 29) >= chunk.getMaxBuildHeight()) continue;
            BlockState top = chunk.getBlockState(p.set(x,y,z));
            boolean soil = top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.DIRT) || top.is(Blocks.COARSE_DIRT)
                    || top.is(Blocks.PODZOL);
            boolean sand=top.is(Blocks.SAND) || top.is(Blocks.RED_SAND);
            if (!soil && !(bank && (sand || top.is(Blocks.CLAY) || top.is(Blocks.MUD))) && !top.is(Blocks.STONE) && !top.is(Blocks.ANDESITE) && !top.is(Blocks.GRAVEL)
                    && !top.is(Blocks.GRANITE) && !top.is(Blocks.DIORITE)) continue;
            if (top.hasBlockEntity() || !top.getFluidState().isEmpty()
                    || !ContinentNaturalSurface.ground(chunk.getBlockState(p.set(x,y-1,z)))) continue;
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
                ContinentCountryside.shoreline(writer,guide.seed,x,y,z,water[0],soil,sand,reed);
                continue;
            }
            plan.soil[i] = soil;
            plan.h[i] = y;
            any = true;
        }
        if (any) plan.decorate();
        return writer.changed;
    }

    @Override public void put(int x, int y, int z, Material block) {
        changed |= region.setBlock(pos.set(x,y,z), Palette.STATES[block.ordinal()], 2);
    }
}
