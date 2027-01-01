package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkAccess;

/** V8 dry cover. The springs survey supplies eligible full grass only. Deferred writes replay just
 * the selected columns after district claims and the normal slope cut. */
final class WildlandCover {
    private final WorldGenRegion region;
    private final ChunkAccess chunk;
    private final long seed;
    private final boolean v9;
    private final int bx, bz;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final Scratch scratch;
    private final short[] ground;
    private final int[] decisions;
    private final byte[] picks, biomes;
    private int count, feature = -1;
    private boolean changed;

    WildlandCover(WorldGenRegion region, ChunkAccess chunk, int bx, int bz, ContinentGuide guide) {
        this.region = region;
        this.chunk = chunk;
        this.bx = bx;
        this.bz = bz;
        this.seed = guide.seed;
        this.v9 = guide.v9();
        scratch = Scratch.take();
        ground = scratch.ground;
        decisions = scratch.decisions;
        picks = scratch.picks;
        biomes = scratch.biomes;
    }

    void release() { scratch.release(); }

    // Only primitive arrays survive a survey. Lending the slot until the deferred
    // writes finish also keeps recursive feature placement on this thread isolated.
    static final class Scratch {
        private static final ThreadLocal<Scratch> FREE = new ThreadLocal<>();
        final short[] ground = new short[256];
        final int[] decisions = new int[256];
        final byte[] picks = new byte[256], biomes = new byte[16];

        static Scratch take() {
            Scratch available = FREE.get();
            if (available == null) return new Scratch();
            FREE.set(null);
            java.util.Arrays.fill(available.ground, (short) 0);
            java.util.Arrays.fill(available.biomes, (byte) 0);
            // Only picks[0..count) and the decisions they point to are read.
            return available;
        }

        void release() { FREE.set(this); }
    }

    // Reuse one climate lookup per horizontal biome cell. Exposed snow and arid
    // banks stay with the biome instead of growing a temperate wetland.
    boolean temperate(int i, int y) {
        int x = bx + (i & 15), z = bz + (i >> 4);
        int q = (i >> 2 & 3) | (i >> 4 & 12);
        if (biomes[q] == 0) {
            var biome = chunk.getNoiseBiome(x >> 2, y >> 2, z >> 2);
            boolean protectedClimate = biome.is(BiomeTags.IS_BADLANDS) || !biome.value().hasPrecipitation()
                    || biome.value().coldEnoughToSnow(pos.set(x,y,z));
            biomes[q] = (byte)(protectedClimate ? -1 : biome.is(BiomeTags.IS_FOREST)
                    || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_JUNGLE) ? 2 : 1);
        }
        return biomes[q] > 0;
    }

    void survey(int i, int y) {
        if (!temperate(i,y)) return;
        int x = bx + (i & 15), z = bz + (i >> 4);
        boolean forest = biomes[(i >> 2 & 3) | (i >> 4 & 12)] == 2;
        int sample = v9 ? WildlandField.meadow(seed,x,z,forest) : WildlandField.survey(seed,x,z,forest);
        ground[i] = (short)y;
        if ((sample & 4095) == 0) return;
        if ((sample & 0xf00) != 0 && (feature < 0 || sample > decisions[feature])) feature = i;
        decisions[i] = sample;
        picks[count++] = (byte)i;
    }

    boolean finish(boolean[] used) {
        if (feature >= 0) accent(feature,used);
        for (int n = 0; n < count; n++) {
            int i = picks[n] & 255, y = ground[i];
            if (y == 0 || used != null && used[i]) continue;
            int x = bx + (i & 15), z = bz + (i >> 4);
            int decision = decisions[i];
            BlockState top = chunk.getBlockState(pos.set(x,y,z));
            boolean terrace = top.getBlock() instanceof TerraceBlock t && t.material() == Blocks.GRASS_BLOCK;
            if ((!terrace && !top.is(Blocks.GRASS_BLOCK)) || !top.getFluidState().isEmpty()
                    || !chunk.getBlockState(pos.set(x,y+1,z)).isAir()) continue;
            Block soil = WildlandPattern.soil(decision);
            if (soil != null) {
                if (!terrace) put(x,y,z,soil.defaultBlockState());
                else {
                    TerraceBlock layer = TerracePalette.forMaterial(soil);
                    if (layer != null) put(x,y,z,layer.slice(top.getValue(TerraceBlock.LAYERS),false));
                }
            }
            Block plant = WildlandPattern.plant(decision);
            if (plant == null || terrace && !TerraceBlock.meadowPlant(plant)) continue;
            if (plant instanceof DoublePlantBlock && !chunk.getBlockState(pos.set(x,y+2,z)).isAir()) continue;
            BlockState bottom = plant.defaultBlockState();
            put(x,y+1,z,bottom);
            if (plant instanceof DoublePlantBlock)
                put(x,y+2,z,bottom.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
        }
        return changed;
    }

    // Every footprint must be level, inside the centre and unclaimed before any block is placed.
    // Reserve a grass apron around dead wood so it cannot join a neighbouring trunk component.
    private void accent(int i, boolean[] used) {
        int x = i & 15, z = i >> 4, y = ground[i], random = decisions[i] >>> 12;
        int kind = decisions[i] >>> 8 & 15;
        boolean alongX = (random & 1) == 0;
        boolean wood = kind == WildlandField.FALLEN || kind == WildlandField.STUMP;
        int length = switch (kind) {
            case WildlandField.FALLEN -> 2 + (random >>> 1) % 3;
            case WildlandField.ROCK -> 3;
            case WildlandField.SHRUB -> 2;
            default -> 1;
        };
        int dx = alongX ? 1 : 0, dz = 1-dx;
        int pad = wood ? 1 : 0;
        int lastX = x + dx*(length-1), lastZ = z + dz*(length-1);
        if (x < pad || z < pad || lastX+pad >= 16 || lastZ+pad >= 16) return;
        for (int az=z-pad; az<=lastZ+pad; az++) for (int ax=x-pad; ax<=lastX+pad; ax++) {
            int at = az*16+ax;
            if (ground[at] != y || used != null && used[at]
                    || !chunk.getBlockState(pos.set(bx+ax,y,bz+az)).is(Blocks.GRASS_BLOCK)
                    || !chunk.getBlockState(pos.set(bx+ax,y+1,bz+az)).isAir()
                    || !chunk.getBlockState(pos.set(bx+ax,y+2,bz+az)).isAir()) return;
        }
        for (int n=0; n<length; n++) {
            int ax=x+n*dx, az=z+n*dz;
            ground[az*16+ax] = 0;
            int wx=bx+ax, wz=bz+az;
            if (wood) {
                BlockState log = (random % 3 == 0 ? Blocks.SPRUCE_LOG : Blocks.OAK_LOG).defaultBlockState();
                if (length > 1) log = log.setValue(RotatedPillarBlock.AXIS,alongX ? Direction.Axis.X : Direction.Axis.Z);
                put(wx,y+1,wz,log);
                if (n == 0 || (random >> n & 1) != 0) put(wx,y+2,wz,Blocks.MOSS_CARPET.defaultBlockState());
            } else if (kind == WildlandField.ROCK) {
                Block rock = n == 0 ? Blocks.ANDESITE_SLAB : n == 1 ? Blocks.MOSSY_COBBLESTONE :
                        (random & 4) == 0 ? Blocks.ANDESITE : Blocks.STONE;
                put(wx,y+1,wz,rock.defaultBlockState());
                if (n == 1) put(wx,y+2,wz,(random % 3 == 0 ? Blocks.ANDESITE_SLAB : Blocks.MOSS_CARPET).defaultBlockState());
            } else {
                int rise = n == 1 && (random & 8) != 0 ? 1 : 0;
                if (rise == 1 && (random & 16) != 0 && chunk.getBlockState(pos.set(wx,y+3,wz)).isAir()) {
                    BlockState leaves = Blocks.AZALEA_LEAVES.defaultBlockState()
                            .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT,true);
                    for (int h=1; h<=3; h++) put(wx,y+h,wz,leaves);
                } else {
                    put(wx,y+rise,wz,Blocks.MOSS_BLOCK.defaultBlockState());
                    put(wx,y+1+rise,wz,(n==0 && (random & 4)==0 ? Blocks.FLOWERING_AZALEA : Blocks.AZALEA).defaultBlockState());
                }
            }
        }
    }

    private void put(int x, int y, int z, BlockState state) {
        changed |= region.setBlock(pos.set(x,y,z),state,2);
    }
}
