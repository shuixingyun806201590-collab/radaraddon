package com.yourname.radaraddon.munitions.kg;

import com.yourname.radaraddon.bread.cannon.RackLoadMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Compact bomb bay (art compact_six_*): two wall-mounted rails per tier, three tiers, six rounds in 2 x 2 x 2 blocks.
 * One anchor block; the model fills the anchor and the cells to its right (facing.getClockWise()), behind it and above.
 * Placement needs those seven cells free; they stay air. No collision: upper rounds fall through the anchor cell.
 * LaserPodRackScan kind 23 with count AMMO; KgDrop releases lower tier first (slot order in {@link KgDrop#SLOT_Y}).
 */
public class KgBayBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final int CAPACITY = 6;
    public static final IntegerProperty AMMO = IntegerProperty.create("ammo", 0, CAPACITY);
    public final KgBombType type;

    public KgBayBlock(KgBombType type) {
        super(BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(1f, 10f).noOcclusion().noCollission()
                .isRedstoneConductor((bs, br, bp) -> false));
        this.type = type;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(AMMO, 0));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter reader, BlockPos pos) { return true; }

    @Override
    public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) { return 0; }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return Shapes.empty(); }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return box(1, 0, 1, 15, 15, 15);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, AMMO);
    }

    /** The eight cells of the 2 x 2 x 2 model, anchor first. */
    public static BlockPos[] footprint(BlockPos anchor, Direction facing) {
        Direction right = facing.getClockWise(), back = facing.getOpposite();
        BlockPos[] out = new BlockPos[8];
        int n = 0;
        for (int y = 0; y < 2; y++)
            for (int r = 0; r < 2; r++)
                for (int b = 0; b < 2; b++)
                    out[n++] = anchor.above(y).relative(right, r).relative(back, b);
        return out;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection().getOpposite();
        BlockPos[] cells = footprint(context.getClickedPos(), facing);
        for (int i = 1; i < cells.length; i++) {
            if (!context.getLevel().getBlockState(cells[i]).canBeReplaced(context)) return null;
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) { return state.setValue(FACING, rot.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }

    @Override
    public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) { return true; }

    /** One round per rising edge, as the bread mixed racks: a held signal does not empty the bay in one tick. */
    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, from, moving);
        if (level.isClientSide()) return;
        boolean powered = level.getBestNeighborSignal(pos) > 0;
        if (level.getBlockEntity(pos) instanceof KgBayBlockEntity be) {
            if (powered && !be.powered) {
                try {
                    KgDrop.fire(level, pos);
                } catch (Throwable t) {
                    com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] kg bomb bay fire failed at {}", pos, t);
                }
            }
            be.powered = powered;
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        RackLoadMap.tryPlayerReload(level, pos, player);
        return InteractionResult.SUCCESS;
    }

    /** Rounds still on the rails come back as items when the bay is broken. */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!level.isClientSide() && state.getBlock() != newState.getBlock()) {
            int n = state.getValue(AMMO);
            if (n > 0) Block.popResource(level, pos, new ItemStack(KgBombRegistry.BOMBS.get(type).get(), n));
        }
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new KgBayBlockEntity(pos, state); }
}
