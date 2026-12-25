package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.foliageplacers.BushFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.foliageplacers.MegaPineFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.foliageplacers.PineFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;
import net.minecraft.world.level.levelgen.feature.treedecorators.LeaveVineDecorator;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator;
import net.minecraft.world.level.levelgen.feature.trunkplacers.BendingTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.FancyTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.MegaJungleTrunkPlacer;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

import static com.yourname.radaraddon.worldgen.continent.ForestCrown.Form;

/** Keep biome placement, age distributions and vanilla decorations. Replace only the tree
 * itself in a new continental overworld, never a sapling, a structure or another dimension. */
final class ContinentForest {
    private static final ThreadLocal<ContinentForest> LOCAL = ThreadLocal.withInitial(ContinentForest::new);
    private final ForestCrown crown = new ForestCrown();
    private final boolean[] checked = new boolean[crown.cells.length];
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    static Boolean place(FeaturePlaceContext<?> context, TerrainWorldSnapshot snapshot) {
        if (!(context.level() instanceof WorldGenRegion region)
                || !(context.config() instanceof TreeConfiguration config)
                || !(config.trunkProvider instanceof SimpleStateProvider)) return null;
        BlockPos root = context.origin();
        int x = root.getX(), z = root.getZ();
        if ((x >> 4) != region.getCenter().x || (z >> 4) != region.getCenter().z
                || !ContinentGenerationSurface.protectedColumn(snapshot, x, z)) return null;
        ChunkAccess chunk = region.getChunk(x >> 4, z >> 4, ChunkStatus.CARVERS, false);
        if (chunk == null || chunk.isUpgrading() || chunk.getStatus().isOrAfter(ChunkStatus.FEATURES)) return null;
        // Jigsaws can call TreeFeature as one of their own pool elements.
        for (var entry : chunk.getAllReferences().entrySet()) {
            if (!entry.getValue().isEmpty() && entry.getKey().step() == GenerationStep.Decoration.SURFACE_STRUCTURES)
                return null;
        }
        RandomSource random = context.random();
        BlockState trunk = config.trunkProvider.getState(random, root);
        Form form = form(trunk.getBlock(), config, random);
        if (form == null || form != Form.AZALEA && !(config.foliageProvider instanceof SimpleStateProvider)) return null;
        BlockState leaves = config.foliageProvider.getState(random, root);
        if (!(leaves.getBlock() instanceof LeavesBlock)) return null;
        if (snapshot.guide().version >= ContinentGuide.ARTISAN_TREES)
            return ArtisanForest.place(region, root, snapshot, config, random, trunk, leaves, form);
        return LOCAL.get().plant(region, root, snapshot, config, random, trunk, leaves, form);
    }

    private static Form form(Block log, TreeConfiguration config, RandomSource random) {
        if (log == Blocks.BIRCH_LOG) return Form.BIRCH;
        if (log == Blocks.CHERRY_LOG) return Form.CHERRY;
        if (log == Blocks.MANGROVE_LOG) return Form.MANGROVE;
        if (log == Blocks.ACACIA_LOG) return Form.ACACIA;
        if (log == Blocks.DARK_OAK_LOG) return Form.DARK_OAK;
        if (log == Blocks.OAK_LOG) {
            if (config.trunkPlacer instanceof BendingTrunkPlacer) return Form.AZALEA;
            if (config.trunkPlacer instanceof FancyTrunkPlacer) return Form.OLD_OAK;
            for (TreeDecorator d : config.decorators) if (d instanceof LeaveVineDecorator) return Form.SWAMP;
            return Form.OAK;
        }
        if (log == Blocks.JUNGLE_LOG) {
            if (config.foliagePlacer instanceof BushFoliagePlacer) return Form.BUSH;
            return config.trunkPlacer instanceof MegaJungleTrunkPlacer ? Form.EMERGENT : Form.JUNGLE;
        }
        if (log == Blocks.SPRUCE_LOG) {
            if (config.foliagePlacer instanceof MegaPineFoliagePlacer giant)
                return giant.foliageHeight(random, 20, config) < 10 ? Form.GIANT_PINE : Form.GIANT_SPRUCE;
            return config.foliagePlacer instanceof PineFoliagePlacer ? Form.PINE : Form.SPRUCE;
        }
        return null;
    }

    private boolean plant(WorldGenRegion region, BlockPos root, TerrainWorldSnapshot snapshot, TreeConfiguration config,
                          RandomSource random, BlockState trunk, BlockState leaves, Form form) {
        if (root.getY() <= region.getMinBuildHeight() || root.getY() + 28 >= region.getMaxBuildHeight()) return false;
        if (!soil(region.getBlockState(root.below()), form)) return false;
        boolean giant = form == Form.GIANT_PINE || form == Form.GIANT_SPRUCE
                || form == Form.EMERGENT || form == Form.DARK_OAK;
        boolean buried = region.getBlockState(root.below()).getBlock() instanceof TerraceBlock;
        boolean wide = giant && sameFooting(region, root.east(), form, buried)
                && sameFooting(region, root.south(), form, buried)
                && sameFooting(region, root.south().east(), form, buried);
        // Sink the root into a dry slope instead of exposing a dirt pedestal.
        // Keep all roots level so TreeScan recognises a single 2×2 trunk.
        if (buried) {
            for (int dx = -1; dx <= (wide ? 2 : 1); dx++) for (int dz = -1; dz <= (wide ? 2 : 1); dz++) {
                if (region.getBlockState(cursor.setWithOffset(root, dx, -2, dz)).is(BlockTags.LOGS)) return false;
            }
        }
        crown.grow(form, config.trunkPlacer.getTreeHeight(random), wide, random.nextLong());
        // Preflight the entire skeleton. Never slice a branch around a roof, leave a
        // floating upper trunk, or join another tree's 26-neighbour crush component.
        Arrays.fill(checked, false);
        for (int i = 0; i < crown.logs; i++) {
            int p = crown.order[i];
            BlockState old = region.getBlockState(at(root, p));
            if (!replaceable(old) && !(old.getBlock() instanceof LeavesBlock
                    && !old.getValue(LeavesBlock.PERSISTENT) && old.getFluidState().isEmpty())) return false;
            // A branch resting against the hillside would look like a second root to TreeScan.
            int below = p + ForestCrown.index(0, -1, 0) - ForestCrown.index(0, 0, 0);
            if (ForestCrown.y(p) > 0 && crown.cells[below] >= 0) {
                BlockState support = region.getBlockState(at(root, below));
                if (!support.isAir() && !support.is(BlockTags.LEAVES)
                        && !support.getCollisionShape(region, cursor).isEmpty()) return false;
            }
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int q = p + ForestCrown.index(dx, dy, dz) - ForestCrown.index(0, 0, 0);
                if (checked[q] || crown.cells[q] < 0) continue;
                checked[q] = true;
                if (region.getBlockState(at(root, q)).is(BlockTags.LOGS)) return false;
            }
        }
        crown.connect(p -> replaceable(region.getBlockState(at(root, p))));
        if (crown.size - crown.logs < 8 || !snapshot.isCurrent()) return false;

        BlockState bark = barkFor(trunk.getBlock()).defaultBlockState();
        for (int dx = 0; dx <= (wide ? 1 : 0); dx++) for (int dz = 0; dz <= (wide ? 1 : 0); dz++) {
            BlockPos foot = root.offset(dx, -1, dz);
            if (buried) {
                region.setBlock(foot, trunk, 19);
                continue;
            }
            BlockState old = region.getBlockState(foot);
            Block base = old.getBlock();
            if (form == Form.AZALEA) base = Blocks.ROOTED_DIRT;
            else if (base == Blocks.GRASS_BLOCK || base == Blocks.MYCELIUM || base == Blocks.POWDER_SNOW)
                base = Blocks.DIRT;
            if (base != old.getBlock()) region.setBlock(foot, base.defaultBlockState(), 19);
        }

        boolean decorate = !config.decorators.isEmpty();
        Set<BlockPos> logs = decorate ? new LinkedHashSet<>() : Set.of();
        Set<BlockPos> foliage = decorate ? new LinkedHashSet<>() : Set.of();
        for (int i = 0; i < crown.size; i++) {
            int p = crown.order[i];
            byte cell = crown.cells[p];
            BlockPos pos = at(root, p);
            BlockState state;
            if (cell < 0) {
                Direction.Axis axis = cell == ForestCrown.X ? Direction.Axis.X
                        : cell == ForestCrown.Z ? Direction.Axis.Z : Direction.Axis.Y;
                state = (crown.bark(p) ? bark : trunk).setValue(RotatedPillarBlock.AXIS, axis);
                if (decorate) logs.add(pos.immutable());
            } else {
                BlockState leaf = form == Form.AZALEA ? config.foliageProvider.getState(random, pos) : leaves;
                state = leaf.setValue(LeavesBlock.PERSISTENT, false).setValue(LeavesBlock.DISTANCE, (int) cell);
                if (decorate) foliage.add(pos.immutable());
            }
            region.setBlock(pos, state, 19);
        }
        if (decorate) {
            TreeDecorator.Context context = new TreeDecorator.Context(region, (pos, state) -> {
                // Ground decorators only recolour exposed soil. Other native decorations
                // (hives, pods, propagules, vines) may occupy empty cells only.
                BlockState old = region.getBlockState(pos);
                if (old.isAir() || state.is(Blocks.PODZOL) && old.is(BlockTags.DIRT)) region.setBlock(pos, state, 19);
            }, random, logs, foliage, Set.of());
            for (TreeDecorator d : config.decorators) d.place(context);
        }
        return true;
    }

    private static boolean sameFooting(WorldGenRegion region, BlockPos root, Form form, boolean buried) {
        BlockState base = region.getBlockState(root.below());
        return (base.getBlock() instanceof TerraceBlock) == buried && soil(base, form);
    }

    static Block barkFor(Block log) {
        if (log == Blocks.BIRCH_LOG) return Blocks.BIRCH_WOOD;
        if (log == Blocks.SPRUCE_LOG) return Blocks.SPRUCE_WOOD;
        if (log == Blocks.DARK_OAK_LOG) return Blocks.DARK_OAK_WOOD;
        if (log == Blocks.JUNGLE_LOG) return Blocks.JUNGLE_WOOD;
        if (log == Blocks.ACACIA_LOG) return Blocks.ACACIA_WOOD;
        if (log == Blocks.MANGROVE_LOG) return Blocks.MANGROVE_WOOD;
        if (log == Blocks.CHERRY_LOG) return Blocks.CHERRY_WOOD;
        return Blocks.OAK_WOOD;
    }

    private BlockPos at(BlockPos origin, int p) {
        return cursor.setWithOffset(origin, ForestCrown.x(p), ForestCrown.y(p), ForestCrown.z(p));
    }

    static boolean soil(BlockState state, Form form) {
        if (!state.getFluidState().isEmpty() || state.hasBlockEntity()) return false;
        if (state.getBlock() instanceof TerraceBlock t) state = t.material().defaultBlockState();
        return state.is(BlockTags.DIRT) || form == Form.MANGROVE && (state.is(Blocks.MUD) || state.is(Blocks.CLAY))
                || (form == Form.PINE || form == Form.SPRUCE) && (state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW));
    }

    static boolean replaceable(BlockState state) {
        return state.isAir() || state.is(Blocks.GRASS) || state.is(Blocks.FERN) || state.is(Blocks.SNOW);
    }
}
