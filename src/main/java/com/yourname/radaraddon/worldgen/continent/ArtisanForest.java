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
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.treedecorators.AlterGroundDecorator;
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
    private boolean wild;
    private int inspected, writable;

    // Only bits survive a placement. No region, chunk or world retained by the worker.
    private void begin(boolean modern, boolean local) {
        wild = modern;
        writable = 1 << 4; // the caller has already checked the centre
        inspected = local ? 0x1ff : writable;
    }

    private boolean available(WorldGenRegion region, BlockPos pos) {
        if (!wild) return true;
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        int dx = cx - region.getCenter().x, dz = cz - region.getCenter().z;
        if (dx == 0 && dz == 0) return true;
        if (Math.abs(dx) > 1 || Math.abs(dz) > 1) return false;
        int bit = 1 << (4 + 3 * dz + dx);
        if ((inspected & bit) == 0) {
            inspected |= bit;
            var chunk = region.getChunk(cx, cz, ChunkStatus.CARVERS, false);
            if (chunk != null && !chunk.isUpgrading() && !chunk.getStatus().isOrAfter(ChunkStatus.FULL)
                    && !ContinentForest.hasStructure(chunk)) writable |= bit;
        }
        return (writable & bit) != 0;
    }

    static boolean riverside(WorldGenRegion region, BlockPos root, TerrainWorldSnapshot snapshot,
                             ContinentForest.BankTree sketch, Form form) {
        boolean willow = form == Form.SWAMP, spruce = form == Form.SPRUCE;
        if (root.getY() <= region.getMinBuildHeight() + 1 || root.getY() + 28 >= region.getMaxBuildHeight()) return false;
        BlockState base = region.getBlockState(root.below());
        if (!ContinentForest.soil(base, form)) return false;
        boolean buried = base.getBlock() instanceof TerraceBlock;
        ArtisanForest worker = LOCAL.get();
        worker.begin(true, true);
        String name = willow ? "oak_d" : spruce ? "spruce" : "birch_bend";
        if (!worker.fits(region, root, form, name, spruce ? 0 : sketch.scale(), sketch.transform(), buried)
                || !snapshot.isCurrent()) return false;
        var trunk = (willow ? Blocks.OAK_LOG : spruce ? Blocks.SPRUCE_LOG : Blocks.BIRCH_LOG).defaultBlockState();
        var leaves = (willow ? Blocks.OAK_LEAVES : spruce ? Blocks.SPRUCE_LEAVES : Blocks.BIRCH_LEAVES).defaultBlockState();
        // This local sketch carries its own hanging foliage, no native TreeFeature decorators.
        worker.write(region, root, null, null, trunk, leaves, form, buried);
        ContinentForest.understory(region, root, snapshot, worker.cursor);
        return true;
    }

    static boolean place(WorldGenRegion region, BlockPos root, TerrainWorldSnapshot snapshot,
                         TreeConfiguration config, RandomSource random, BlockState trunk, BlockState leaves, Form form,
                         double density, boolean temperate) {
        if (root.getY() <= region.getMinBuildHeight() + 1 || root.getY() + 28 >= region.getMaxBuildHeight()) return false;
        BlockState base = region.getBlockState(root.below());
        if (!ContinentForest.soil(base, form)) return false;
        boolean buried = base.getBlock() instanceof TerraceBlock;
        ArtisanForest worker = LOCAL.get();
        worker.begin(snapshot.guide().version >= ContinentGuide.WILDLANDS, snapshot.guide().v9());
        int roll = random.nextInt(100);
        String name = choose(form, roll);
        if (form == Form.OAK || form == Form.OLD_OAK) {
            var guide = snapshot.guide();
            int x = root.getX(), z = root.getZ();
            if ((!worker.wild || temperate) && roll < 55 && guide.water(x, z, worker.shore) && worker.shore[0] < 36) {
                double reach = worker.wild
                        ? ContinentCountryside.reach(guide.seed, x, root.getY() - 1, z, worker.shore) : 1;
                if (roll < 55 * reach * reach) name = "oak_d";
                else if (reach < .35) name = "oak_c";
            } else if (roll < 60 && guide.coast(x, z) < 100) name = "oak_b";
        }
        int age = random.nextInt(100);
        int scale = scale(form, age);
        // Spend the existing candidate on a young tree at the margin, rather than scattering
        // extra stems. Keep old-growth forms and authored river silhouettes distinct.
        if (worker.wild && (form == Form.OAK || form == Form.BIRCH || form == Form.SPRUCE || form == Form.PINE)
                && !name.equals("oak_d")) {
            double edge = Math.min(1, Math.max(0, (.57 - density) / .14));
            scale = age < 27 - 20 * edge ? 2 : age < 61 - 29 * edge ? 1 : 0;
            if (form == Form.OAK && age >= 95 - 28 * edge) name = "bush";
        }
        if (snapshot.guide().v9() && snapshot.guide().hasWater() && form != Form.BUSH) {
            int x = root.getX(), z = root.getZ();
            WonderSite s = WonderLayout.forGuide(snapshot.guide()).at(x,z,480);
            if (s != null && (s.index()/8 == 4 || s.index()/8 == 5)
                    && age < 94 * WonderApproach.intensity(WonderApproach.edge(s,x,z))) scale = 2;
        }
        int transform = random.nextInt(8);
        if (!worker.fits(region, root, form, name, scale, transform, buried)
                && (scale == 0 || !worker.fits(region, root, form, name, 0, transform, buried))) return false;
        if (!snapshot.isCurrent()) return false;
        worker.write(region, root, config, random, trunk, leaves, form, buried);
        if (temperate && form != Form.BUSH) ContinentForest.understory(region, root, snapshot, worker.cursor);
        return true;
    }

    private boolean fits(WorldGenRegion region, BlockPos root, Form form, String name,
                         int scale, int transform, boolean buried) {
        if (wild) tree.grow(name, scale, transform, form);
        else tree.grow(name, scale, transform);
        if (++stamp == 0) {
            Arrays.fill(visited, (byte) 0);
            stamp = 1;
        }
        for (int i = 0; i < tree.logs; i++) {
            int p = tree.order[i];
            if (!available(region, at(root, p))) return false;
            BlockState old = region.getBlockState(cursor);
            if (!open(old) && !(old.getBlock() instanceof LeavesBlock
                    && !old.getValue(LeavesBlock.PERSISTENT) && old.getFluidState().isEmpty())) return false;
            int below = p - SLICE;
            if (y(p) == 0) {
                BlockState base = region.getBlockState(at(root, below));
                if (buried != (base.getBlock() instanceof TerraceBlock) || !ContinentForest.soil(base, form))
                    return false;
                if (buried) {
                    if (wild && !ContinentNaturalSurface.ground(
                            region.getBlockState(cursor.setWithOffset(root, x(p), -2, z(p))))) return false;
                    // The extra layer is below the sketch. Include its bottom neighbours
                    // to avoid merging two trees in the track scanner.
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                        cursor.setWithOffset(root, x(p) + dx, -2, z(p) + dz);
                        if (!available(region, cursor) || region.getBlockState(cursor).is(BlockTags.LOGS)) return false;
                    }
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
                        if (!available(region, at(root, q)) || region.getBlockState(cursor).is(BlockTags.LOGS)) return false;
                    }
        }
        tree.connect(p -> available(region, at(root, p)) && open(region.getBlockState(cursor)));
        return tree.size - tree.logs >= Math.max(8, tree.buds() / 3);
    }

    private boolean open(BlockState old) {
        // Never orphan half of a double plant, or replace a permanent shrub/structure.
        return ContinentForest.replaceable(old) || wild && (old.is(Blocks.MOSS_CARPET)
                || old.is(Blocks.BROWN_MUSHROOM) || old.is(Blocks.RED_MUSHROOM)
                || old.is(BlockTags.SMALL_FLOWERS) && !old.hasBlockEntity() && old.getFluidState().isEmpty());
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
        boolean decorate = config != null && !config.decorators.isEmpty();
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
            if (!available(region, pos) || !region.getBlockState(pos).isAir()) continue;
            if (region.setBlock(pos, Blocks.VINE.defaultBlockState().setValue(VINE_FACE[face], true), 19))
                tree.attach(p);
        }
        if (decorate) {
            TreeDecorator.Context context = new TreeDecorator.Context(region, (pos, state) -> {
                if (!available(region, pos)) return;
                BlockState old = region.getBlockState(pos);
                if (old.isAir() || state.is(Blocks.PODZOL) && old.is(BlockTags.DIRT)) region.setBlock(pos, state, 19);
            }, random, logs, foliage, Set.of());
            for (TreeDecorator d : config.decorators) {
                // V8's soil field already accounts for podzol and preserves fractional ground.
                if (wild && d instanceof AlterGroundDecorator) continue;
                if (tree.hanging > 0 && (d instanceof LeaveVineDecorator || d instanceof TrunkVineDecorator)) continue;
                d.place(context);
            }
        }
    }
}
