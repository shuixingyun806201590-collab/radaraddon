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

/** Full-size six-round wall bay. Core and proxy cells share interaction, selection and removal. */
public class KgBayBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final int CAPACITY = 6;
    public static final IntegerProperty AMMO = IntegerProperty.create("ammo", 0, CAPACITY);
    public static final net.minecraft.world.level.block.state.properties.EnumProperty<KgBombType> BOMB_TYPE =
            net.minecraft.world.level.block.state.properties.EnumProperty.create("bomb_type", KgBombType.class);
    public final KgBombType type;

    public KgBayBlock(KgBombType type) {
        super(BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(1f, 10f).noOcclusion().dynamicShape()
                .isRedstoneConductor((bs, br, bp) -> false));
        this.type = type;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(AMMO, 0).setValue(BOMB_TYPE, type));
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
        return KgBayShapes.shape(state, 0, false, context);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, AMMO, BOMB_TYPE);
    }

    /** 4 wide x 5 high x 6 long, anchor first; no scaling of payloads. */
    public static BlockPos[] footprint(BlockPos anchor, Direction facing) {
        Direction right = facing.getClockWise(), back = facing.getOpposite();
        BlockPos[] out = new BlockPos[120];
        int n = 0;
        for (int y = 0; y < 5; y++)
            for (int r = 0; r < 4; r++)
                for (int b = 0; b < 6; b++)
                    out[n++] = anchor.above(y).relative(right, r).relative(back, b);
        return out;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection().getOpposite();
        BlockPos[] cells = footprint(context.getClickedPos(), facing);
        for (int i = 1; i < cells.length; i++) {
            if (!context.getLevel().hasChunkAt(cells[i]) || context.getLevel().isOutsideBuildHeight(cells[i])
                    || !context.getLevel().getWorldBorder().isWithinBounds(cells[i])
                    || !context.getLevel().getBlockState(cells[i]).canBeReplaced(context)) {
                if (context.getPlayer() != null) context.getPlayer().displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.radaraddon.kg_bay_space"), true);
                return null;
            }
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
        if (!level.isClientSide() && !KgBayStructure.ensure(level, pos, state)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.radaraddon.kg_bay_space"), true);
            return InteractionResult.CONSUME;
        }
        if (RackLoadMap.tryPlayerReload(level, pos, player, hand)) return InteractionResult.sidedSuccess(level.isClientSide());
        if (!level.isClientSide()) {
            String key = state.getValue(AMMO) == CAPACITY ? "message.radaraddon.kg_bay_full"
                    : player.getItemInHand(hand).getItem() instanceof KgBombItem ? "message.radaraddon.kg_bay_type"
                    : "message.radaraddon.kg_bay_load";
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(key), true);
        }
        return player.getItemInHand(hand).getItem() instanceof KgBombItem ? InteractionResult.sidedSuccess(level.isClientSide()) : InteractionResult.PASS;
    }

    /** Rounds still on the rails come back as items when the bay is broken. */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!level.isClientSide() && state.getBlock() != newState.getBlock()) {
            KgBayStructure.removeParts(level, pos, state);
            int n = state.getValue(AMMO);
            if (n > 0) Block.popResource(level, pos, new ItemStack(KgBombRegistry.BOMBS.get(state.getValue(BOMB_TYPE)).get(), n));
        }
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return KgBayShapes.shape(state, 0, true, context);
    }

    @Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide() && old.getBlock() != this) level.scheduleTick(pos, this, 1);
    }

    @Override public void tick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (level.getBlockEntity(pos) instanceof KgBayBlockEntity be && be.broken) level.destroyBlock(pos, true);
        else KgBayStructure.ensure(level, pos, state);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new KgBayBlockEntity(pos, state); }
}
