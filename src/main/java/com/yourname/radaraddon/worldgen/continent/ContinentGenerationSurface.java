package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import java.lang.reflect.Field;
import java.util.EnumSet;

/** v3 terrain completion at CARVERS, before any structure or vegetation can observe a dry future river bed. */
public final class ContinentGenerationSurface {
    private static volatile Field additionalMaskField;

    private ContinentGenerationSurface() {}

    static TerrainWorldSnapshot snapshot(WorldGenLevel level) {
        // Player saplings/bone meal also call Feature.place with a ServerLevel. Restrict the policy to generation:
        // never let the global terrain guide veto a tree grown later on a player-built river platform.
        if (!(level instanceof WorldGenRegion)) return null;
        if (level.getLevel().dimension() != Level.OVERWORLD) return null;
        TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(level.getLevel().getServer(), level.getSeed());
        return snapshot == null || snapshot.guide() == null || snapshot.guide().version < 3 || snapshot.table() == null
                ? null : snapshot;
    }

    static boolean protectedColumn(TerrainWorldSnapshot snapshot, int x, int z) {
        return snapshot.table().distance(x, z) <= ContinentRegion.INNER;
    }

    /**
     * Compose with vanilla/Blender's additional carving mask. Do not populate its real carved-bit set: decorators must
     * not mistake a protected solid column for a cave. The predicate retains 256 booleans, never a world/server.
     */
    public static void beforeCarvers(WorldGenRegion region, ChunkAccess chunk, GenerationStep.Carving step) {
        TerrainWorldSnapshot snapshot = snapshot(region);
        if (snapshot == null || !(chunk instanceof ProtoChunk proto) || chunk.getStatus().isOrAfter(ChunkStatus.FEATURES)) return;
        int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
        // A war-table tile can be uniformly outside while the 2 km sea still crosses this chunk.
        // Use the sea table only for carving. River fill and decoration retain their original bounds.
        boolean deep = snapshot.guide().version >= ContinentGuide.DEEP_OCEAN;
        var limits = deep ? snapshot.sea() : snapshot.table();
        double edge = deep ? ContinentShaping.OUTER_RELEASE : ContinentRegion.INNER;
        if (limits.flagged(bx, bz)) {
            if (limits.distance(bx, bz) <= edge) proto.getOrCreateCarvingMask(step).setAdditionalMask((x, y, z) -> true);
            return;
        }
        boolean[] protectedColumns = new boolean[256];
        boolean any = false;
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            boolean protect = limits.distance(bx + x, bz + z) <= edge;
            protectedColumns[(z << 4) | x] = protect;
            any |= protect;
        }
        if (any) protectCarvingMask(proto.getOrCreateCarvingMask(step), protectedColumns);
    }

    /** Public for the real-Minecraft mask regression; does not inspect or mutate a chunk. */
    public static void protectCarvingMask(CarvingMask mask, boolean[] columns) {
        if (columns.length != 256) throw new IllegalArgumentException("A chunk needs exactly 256 protected columns");
        boolean[] owned = columns.clone();
        CarvingMask.Mask previous;
        try {
            Field field = additionalMaskField;
            if (field == null) {
                // The field's native type is stable in official/SRG mappings. Avoid a guessed obfuscated field name.
                for (Field candidate : CarvingMask.class.getDeclaredFields()) if (candidate.getType() == CarvingMask.Mask.class) {
                    if (field != null) throw new IllegalStateException("Ambiguous CarvingMask additional-mask field");
                    candidate.setAccessible(true);
                    field = candidate;
                }
                if (field == null) throw new IllegalStateException("Missing CarvingMask additional-mask field");
                additionalMaskField = field;
            }
            previous = (CarvingMask.Mask) field.get(mask);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot preserve the existing carving mask", failure);
        }
        mask.setAdditionalMask((x, y, z) -> owned[((z & 15) << 4) | (x & 15)] || previous != null && previous.test(x, y, z));
    }

    /** Called after each carving step. The operation is idempotent and writes only the supplied unfinished chunk. */
    public static void afterCarvers(WorldGenRegion region, ChunkAccess chunk) {
        TerrainWorldSnapshot snapshot = snapshot(region);
        ContinentGuideBuilder.Ground terrain = null;
        // Use the detached density sampler already bound to this overworld. It owns no live chunks.
        if (snapshot != null && snapshot.guide().v9()
                && region.getLevel().getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise
                && noise.generatorSettings().value().noiseRouter().finalDensity() instanceof ContinentRegionDensity density
                && density.sampler().snapshot() == snapshot) {
            var sampler = density.sampler();
            terrain = (x,z) -> (int)Math.round(sampler.height(x,z));
        }
        afterCarvers(chunk, snapshot, terrain);
    }

    static boolean afterCarvers(ChunkAccess chunk, TerrainWorldSnapshot snapshot) {
        return afterCarvers(chunk, snapshot, null);
    }

    private static boolean afterCarvers(ChunkAccess chunk, TerrainWorldSnapshot snapshot, ContinentGuideBuilder.Ground terrain) {
        if (snapshot == null || chunk.getStatus().isOrAfter(ChunkStatus.FEATURES)) return false;
        // Both passes must run. ProtoChunk only maintains the maps associated with its current status.
        boolean changed = WonderSurface.finish(chunk, snapshot) | fillWater(chunk, snapshot);
        if (snapshot.guide() != null && snapshot.guide().v9())
            changed |= TrunkSurface.place(chunk,snapshot.guide(),terrain);
        if (changed) Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG,
                Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE));
        return changed;
    }

    public static boolean fillWater(ChunkAccess chunk, TerrainWorldSnapshot snapshot) {
        ContinentGuide guide = snapshot.guide();
        if (guide == null || guide.version < 3 || !guide.hasWater() || snapshot.table() == null
                || chunk.getStatus().isOrAfter(ChunkStatus.FEATURES)) return false;
        int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
        // nearWater is constant within a guide cell. At this pitch a chunk intersects at most 2 x 2 cells.
        if (guide.cell >= 16 && !guide.nearWater(bx, bz) && !guide.nearWater(bx + 15, bz)
                && !guide.nearWater(bx, bz + 15) && !guide.nearWater(bx + 15, bz + 15)) return false;
        boolean uniform = snapshot.table().flagged(bx, bz);
        if (uniform && !protectedColumn(snapshot, bx, bz)) return false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState water = Blocks.WATER.defaultBlockState(), gravel = Blocks.GRAVEL.defaultBlockState();
        WaterColumns columns = new WaterColumns(guide);
        boolean changed = false;
        for (int z = bz; z < bz + 16; z++) for (int x = bx; x < bx + 16; x++) {
            if (!uniform && !protectedColumn(snapshot, x, z)) continue;
            int slot = (z - bz + 1) * 18 + (x - bx + 1);
            int raw = columns.level(slot, x, z);
            if (raw < 0) continue;
            int bed = Math.max(chunk.getMinBuildHeight(), columns.beds[slot]);
            int level = Math.min(chunk.getMaxBuildHeight() - 1, raw);
            if (bed >= level) continue;
            pos.set(x, bed, z);
            BlockState floor = chunk.getBlockState(pos);
            if (!floor.is(Blocks.GRAVEL) && replaceableTerrain(floor)) {
                chunk.setBlockState(pos, gravel, false);
                changed = true;
            }
            for (int y = bed + 1; y <= level; y++) {
                pos.set(x, y, z);
                BlockState previous = chunk.getBlockState(pos);
                // In particular replace native aquifer lava/water and natural interpolation remnants; never a mod BE,
                // tree or structure. Features have not run, so such a block is an ownership conflict, not a river bed.
                if (previous.equals(water) || !replaceableTerrain(previous)) continue;
                chunk.setBlockState(pos, water, false);
                changed = true;
            }
            // Native deferred fluid processing only at real downhill reach boundaries. No reads/writes of neighbour
            // chunks and no tens-of-thousands-of-water-ticks burst when a deep lake becomes FULL.
            if (columns.lower(slot - 1, x - 1, z, level) || columns.lower(slot + 1, x + 1, z, level)
                    || columns.lower(slot - 18, x, z - 1, level) || columns.lower(slot + 18, x, z + 1, level))
                chunk.markPosForPostprocessing(pos.set(x, level, z));
        }
        return changed;
    }

    /** Invocation-local analytic samples including the one-column apron. A neighbour can be outside the
     * protected zone; its raw water level still participates in downhill detection, as before. */
    private static final class WaterColumns {
        private final ContinentGuide guide;
        private final double[] scratch = new double[6];
        private final int[] beds = new int[18 * 18], levels = new int[18 * 18];

        WaterColumns(ContinentGuide guide) { this.guide = guide; }

        int level(int slot, int x, int z) {
            // 0 = unknown, -1 = dry. Submerged V4 outlets use Y=62, inland water starts at 63.
            if (levels[slot] == 0) {
                if (guide.water(x, z, scratch) && scratch[0] < 0) {
                    beds[slot] = (int) Math.floor(scratch[1]);
                    levels[slot] = (int) Math.floor(scratch[2]);
                } else levels[slot] = -1;
            }
            return levels[slot];
        }

        boolean lower(int slot, int x, int z, int current) {
            int adjacent = level(slot, x, z);
            return adjacent > 0 && adjacent < current;
        }
    }

    static boolean replaceableTerrain(BlockState state) {
        return state.isAir() || ContinentNaturalSurface.ground(state) || state.is(Blocks.WATER) || state.is(Blocks.LAVA)
                || state.is(Blocks.ICE) || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE) || state.is(Blocks.SNOW)
                || state.is(Blocks.POWDER_SNOW);
    }
}
