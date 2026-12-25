package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.treedecorators.LeaveVineDecorator;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator;
import net.minecraft.world.level.levelgen.feature.treedecorators.TrunkVineDecorator;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

import static com.yourname.radaraddon.worldgen.continent.ArtisanTree.*;
import static com.yourname.radaraddon.worldgen.continent.ForestCrown.Form;

/** New continental worlds only. All candidates use the same snapshot, structure and
 * sapling guards as V6. One bounded retry lets a young tree fit below a mature canopy. */
final class ArtisanForest {
    private static final ThreadLocal<ArtisanForest> LOCAL = ThreadLocal.withInitial(ArtisanForest::new);
    private static final BooleanProperty[] VINE_FACE = { BlockStateProperties.NORTH,
            BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST };
    private final double[] shore = new double[6];
    private final ArtisanTree tree = new ArtisanTree();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final byte[] visited = new byte[tree.cells.length];
    private byte stamp;

    static boolean place(WorldGenRegion region, BlockPos root, TerrainWorldSnapshot snapshot,
                         TreeConfiguration config, RandomSource random, BlockState trunk, BlockState leaves, Form form) {
        if (root.getY() <= region.getMinBuildHeight() + 1 || root.getY() + 28 >= region.getMaxBuildHeight()) return false;
        BlockState base = region.getBlockState(root.below());
        if (!ContinentForest.soil(base, form)) return false;
        boolean buried = base.getBlock() instanceof TerraceBlock;
        ArtisanForest worker = LOCAL.get();
        int roll = random.nextInt(100);
        String name = choose(form, roll);
        if (form == Form.OAK || form == Form.OLD_OAK) {
            var guide = snapshot.guide();
            int x = root.getX(), z = root.getZ();
            if (roll < 55 && guide.water(x, z, worker.shore) && worker.shore[0] < 36) name = "oak_d";
            else if (roll < 60 && guide.coast(x, z) < 100) name = "oak_b";
        }
        int scale = scale(form, random.nextInt(100));
        int transform = random.nextInt(8);
        if (!worker.fits(region, root, form, name, scale, transform, buried)
                && (scale == 0 || !worker.fits(region, root, form, name, 0, transform, buried))) return false;
        if (!snapshot.isCurrent()) return false;
        worker.write(region, root, config, random, trunk, leaves, form, buried);
        return true;
    }

    private boolean fits(WorldGenRegion region, BlockPos root, Form form, String name,
                         int scale, int transform, boolean buried) {
        tree.grow(name, scale, transform);
        if (++stamp == 0) {
            Arrays.fill(visited, (byte) 0);
            stamp = 1;
        }
        for (int i = 0; i < tree.logs; i++) {
            int p = tree.order[i];
            BlockState old = region.getBlockState(at(root, p));
            if (!ContinentForest.replaceable(old) && !(old.getBlock() instanceof LeavesBlock
                    && !old.getValue(LeavesBlock.PERSISTENT) && old.getFluidState().isEmpty())) return false;
            int below = p - SLICE;
            if (y(p) == 0) {
                BlockState base = region.getBlockState(at(root, below));
                if (buried != (base.getBlock() instanceof TerraceBlock) || !ContinentForest.soil(base, form))
                    return false;
                if (buried) {
                    // The extra layer is below the sketch. Include its bottom neighbours
                    // to avoid merging two trees in the track scanner.
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                        if (region.getBlockState(cursor.setWithOffset(root, x(p) + dx, -2, z(p) + dz)).is(BlockTags.LOGS))
                            return false;
                }
            } else if (tree.cells[below] >= 0) {
                BlockState base = region.getBlockState(at(root, below));
                if (!base.isAir() && !base.is(BlockTags.LEAVES)
                        && !base.getCollisionShape(region, cursor).isEmpty()) return false;
            }
            // Shared neighbours are visited once, even inside a large fork.
            for (int dy = -SLICE; dy <= SLICE; dy += SLICE)
                for (int dz = -SIDE; dz <= SIDE; dz += SIDE)
                    for (int q = p + dy + dz - 1; q <= p + dy + dz + 1; q++) {
                        if (visited[q] == stamp || tree.cells[q] < 0) continue;
                        visited[q] = stamp;
                        if (region.getBlockState(at(root, q)).is(BlockTags.LOGS)) return false;
                    }
        }
        tree.connect(p -> ContinentForest.replaceable(region.getBlockState(at(root, p))));
        return tree.size - tree.logs >= Math.max(8, tree.buds() / 3);
    }

    private BlockPos at(BlockPos root, int p) {
        return cursor.setWithOffset(root, x(p), y(p), z(p));
    }

    private boolean through(int p, int d) {
        return tree.cells[p - d] < 0 && tree.cells[p + d] < 0;
    }

    private void write(WorldGenRegion region, BlockPos root, TreeConfiguration config, RandomSource random,
                       BlockState trunk, BlockState leaves, Form form, boolean buried) {
        var bark = ContinentForest.barkFor(trunk.getBlock()).defaultBlockState();
        var alongX = trunk.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        var alongZ = trunk.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
        boolean decorate = !config.decorators.isEmpty();
        Set<BlockPos> logs = decorate ? new LinkedHashSet<>() : Set.of();
        Set<BlockPos> foliage = decorate ? new LinkedHashSet<>() : Set.of();
        for (int i = 0; i < tree.size; i++) {
            int p = tree.order[i];
            BlockState state;
            if (i < tree.logs) {
                if (y(p) == 0) {
                    BlockPos foot = at(root, p - SLICE);
                    var base = region.getBlockState(foot);
                    if (buried) region.setBlock(foot, trunk, 19);
                    else if (form == Form.AZALEA) region.setBlock(foot, Blocks.ROOTED_DIRT.defaultBlockState(), 19);
                    else if (base.is(Blocks.GRASS_BLOCK) || base.is(Blocks.MYCELIUM) || base.is(Blocks.POWDER_SNOW))
                        region.setBlock(foot, Blocks.DIRT.defaultBlockState(), 19);
                }
                state = y(p) == 0 || through(p, SLICE) ? trunk
                        : through(p, 1) ? alongX : through(p, SIDE) ? alongZ : bark;
            } else {
                BlockState leaf = form != Form.AZALEA ? leaves : tree.flowering(p)
                        ? Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState() : Blocks.AZALEA_LEAVES.defaultBlockState();
                state = leaf.setValue(LeavesBlock.PERSISTENT, false).setValue(LeavesBlock.DISTANCE, (int) tree.cells[p]);
            }
            BlockPos pos = at(root, p);
            if (decorate) (i < tree.logs ? logs : foliage).add(pos.immutable());
            region.setBlock(pos, state, 19);
        }
        // The resource rows run from bottom to top, so this visits anchors first.
        for (int i = tree.hanging - 1; i >= 0; i--) {
            int p = tree.vines[i], face = tree.support(p);
            if (!tree.canHang(p)) continue;
            BlockPos pos = at(root, p);
            if (!region.getBlockState(pos).isAir()) continue;
            if (region.setBlock(pos, Blocks.VINE.defaultBlockState().setValue(VINE_FACE[face], true), 19))
                tree.attach(p);
        }
        if (decorate) {
            TreeDecorator.Context context = new TreeDecorator.Context(region, (pos, state) -> {
                BlockState old = region.getBlockState(pos);
                if (old.isAir() || state.is(Blocks.PODZOL) && old.is(BlockTags.DIRT)) region.setBlock(pos, state, 19);
            }, random, logs, foliage, Set.of());
            for (TreeDecorator d : config.decorators) {
                if (tree.hanging > 0 && (d instanceof LeaveVineDecorator || d instanceof TrunkVineDecorator)) continue;
                d.place(context);
            }
        }
    }
}
