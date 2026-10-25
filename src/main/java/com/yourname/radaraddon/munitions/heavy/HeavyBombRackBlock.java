package com.yourname.radaraddon.munitions.heavy;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The existing radaraddon:rack with a heavy bomb on it. Same block model as the empty rack (blockstate points at
 * radaraddon:block/rack); the bomb mesh is drawn by HeavyBombRackRenderer. A redstone signal drops it and the block
 * goes back to the empty rack, as the earth penetrator rack does.
 */
public class HeavyBombRackBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public final HeavyBombType type;

    public HeavyBombRackBlock(HeavyBombType type) {
        super(BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(1f, 10f).noOcclusion().isRedstoneConductor((bs, br, bp) -> false));
        this.type = type;
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter reader, BlockPos pos) { return true; }

    @Override
    public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) { return 0; }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return Shapes.empty(); }

    /** The rack itself (same boxes as the earth penetrator rack); the bomb hanging below has no collision. */
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            default -> box(4.5, 9.5, 1, 11.4, 16, 15.3);
            case NORTH -> box(4.6, 9.5, 0.7, 11.5, 16, 15);
            case EAST -> box(1, 9.5, 4.6, 15.3, 16, 11.5);
            case WEST -> box(0.7, 9.5, 4.5, 15, 16, 11.4);
        };
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) { return state.setValue(FACING, rot.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }

    @Override
    public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) { return true; }

    @Override
    public void neighborChanged(BlockState state, Level world, BlockPos pos, Block neighbor, BlockPos fromPos, boolean moving) {
        super.neighborChanged(state, world, pos, neighbor, fromPos, moving);
        if (world.getBestNeighborSignal(pos) > 0) {
            try {
                HeavyBombDrop.execute(world, pos, type);
            } catch (Throwable t) {
                com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] heavy bomb rack fire failed at {}", pos, t);
            }
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new HeavyBombRackBlockEntity(pos, state); }
}
