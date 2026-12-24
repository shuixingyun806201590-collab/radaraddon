package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** A cut surface occupies exactly one voxel. The eighth step is the original full block.
 * No per-position model, material NBT, block entity, or periodic maintenance. */
public final class TerraceBlock extends Block implements SimpleWaterloggedBlock, Fallable {
    public static final IntegerProperty LAYERS = IntegerProperty.create("layers", 1, 7);
    public static final BooleanProperty WATER = BlockStateProperties.WATERLOGGED;
    private static final VoxelShape[] SHAPES = new VoxelShape[8];
    static {
        for (int i = 1; i <= 7; i++) SHAPES[i] = Block.box(0, 0, 0, 16, i * 2, 16);
    }

    private final Block material;
    private final boolean loose;
    private final BlockState[] dry = new BlockState[8], wet = new BlockState[8];

    TerraceBlock(Block material) {
        super(Properties.copy(material).forceSolidOn()
                .isRedstoneConductor((s, l, p) -> false).isSuffocating((s, l, p) -> false)
                .isViewBlocking((s, l, p) -> false));
        this.material = material;
        loose = material == Blocks.SAND || material == Blocks.RED_SAND || material == Blocks.GRAVEL;
        for (int i = 1; i <= 7; i++) {
            dry[i] = defaultBlockState().setValue(LAYERS, i).setValue(WATER, false);
            wet[i] = dry[i].setValue(WATER, true);
        }
        registerDefaultState(dry[1]);
    }

    public Block material() { return material; }
    public BlockState slice(int layers, boolean submerged) { return (submerged ? wet : dry)[layers]; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(LAYERS, WATER);
    }
    @Override public boolean isRandomlyTicking(BlockState state) { return false; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return SHAPES[state.getValue(LAYERS)];
    }
    @Override public VoxelShape getCollisionShape(BlockState s, BlockGetter w, BlockPos p, CollisionContext c) {
        return SHAPES[s.getValue(LAYERS)];
    }
    @Override public boolean skipRendering(BlockState s, BlockState other, Direction side) {
        return side.getAxis().isHorizontal() && other.getBlock() instanceof TerraceBlock
                && other.getValue(LAYERS) >= s.getValue(LAYERS) || super.skipRendering(s, other, side);
    }
    @Override public boolean useShapeForLightOcclusion(BlockState state) { return true; }
    @Override public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.getValue(WATER);
    }
    @Override public FluidState getFluidState(BlockState state) {
        return state.getValue(WATER) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override public BlockState updateShape(BlockState state, Direction side, BlockState neighbour,
                                            LevelAccessor level, BlockPos pos, BlockPos adjacent) {
        if (state.getValue(WATER)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        if (loose && side == Direction.DOWN && FallingBlock.isFree(neighbour)) level.scheduleTick(pos, this, 2);
        return super.updateShape(state, side, neighbour, level, pos, adjacent);
    }

    @Override public void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (loose && !old.is(this) && FallingBlock.isFree(level.getBlockState(pos.below())))
            level.scheduleTick(pos, this, 2);
    }

    @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (loose && pos.getY() >= level.getMinBuildHeight() && FallingBlock.isFree(level.getBlockState(pos.below())))
            FallingBlockEntity.fall(level, pos, state);
    }

    @Override public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return new ItemStack(material);
    }

    /** Use the actual vanilla loot table (tool, fortune, silk touch and explosion decay).
     * Sampling in proportion to volume avoids minting a whole block from every sliver. */
    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder context) {
        return context.getLevel().getRandom().nextInt(8) < state.getValue(LAYERS)
                ? material.defaultBlockState().getDrops(context) : List.of();
    }
}
