package com.yourname.radaraddon.antimissile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

/**
 * SeaRAM (art/searam-bread-study-20261105, the bread CIWS with an 11-round box): short-range anti-missile. Loads the bread
 * portable anti-missile round (the VLS anti-missile ammo), fires the same interceptor (SeaRamBlockEntity). ECS controls it
 * as an anti-missile shooter; a redstone pulse fires one round at the nearest valid threat in reach. Shapes as CiwsBlock.
 * RAM-1: panel (empty hand), fire modes, own intercepts, hopper / Create feed (SeaRamAmmoHandler) and comparator output.
 */
public class SeaRamBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty AMMO = IntegerProperty.create("ammo", 0, SeaRamGeometry.CELLS);
    private static final VoxelShape COLLISION = Block.box(1, 0, 1, 15, 16, 15);
    private static final VoxelShape INTERACT = Block.box(-8, 0, -8, 24, 28, 24);

    public SeaRamBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(AMMO, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, AMMO); }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) { return state.setValue(FACING, rot.rotate(state.getValue(FACING))); }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) { return rotate(state, mirror.getRotation(state.getValue(FACING))); }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return INTERACT; }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return COLLISION; }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) { return COLLISION; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SeaRamBlockEntity(pos, state); }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, AmRegistry.SEARAM_BE.get(), SeaRamBlockEntity::tick);
    }

    /**
     * RAM-1: empty main hand opens the panel; bread portable anti-missile rounds load one per click up to eleven; any other
     * item (not a block being placed) gets a hint and goes on to its own use.
     */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (SeaRamBlockEntity.isAmmo(held)) {
            int n = state.getValue(AMMO);
            if (n >= SeaRamGeometry.CELLS) {
                if (!level.isClientSide) player.displayClientMessage(Component.literal("海拉姆弹仓已满 " + n + "/" + SeaRamGeometry.CELLS), true);
                return InteractionResult.CONSUME;
            }
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof SeaRamBlockEntity be) {
                be.addRounds(1);
                if (!player.getAbilities().instabuild) held.shrink(1);
                player.displayClientMessage(Component.literal("海拉姆装弹 " + (n + 1) + "/" + SeaRamGeometry.CELLS), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (held.isEmpty()) {
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof SeaRamBlockEntity be) {
                NetworkHooks.openScreen(sp, be, pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!level.isClientSide && hand == InteractionHand.MAIN_HAND && !(held.getItem() instanceof BlockItem)) {
            player.displayClientMessage(Component.literal("海拉姆只装「反导导弹」（垂发同款；" + held.getHoverName().getString() + " 不能装）；空手右键打开面板"), true);
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) { return true; }

    /** RAM-1: comparator reads the rounds loaded (0 empty .. 15 full). */
    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) { return SeaRamControl.comparator(state.getValue(AMMO)); }

    @Override
    public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) { return true; }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, from, moving);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof SeaRamBlockEntity be) be.redstone(level.getBestNeighborSignal(pos) > 0);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            int n = state.getValue(AMMO);
            if (n > 0) Block.popResource(level, pos, SeaRamBlockEntity.ammoStack(n));
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
