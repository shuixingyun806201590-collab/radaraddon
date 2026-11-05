package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.radionet.BackpackRadioBlockEntity;
import com.yourname.radaraddon.radionet.RadioNetOps;
import com.yourname.radaraddon.radionet.RadioWornStation;
import com.yourname.radaraddon.radionet.TacticalRadioBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 放在地上的背负电台（BP-1，用户 11-05："这个电台可以被放下来当方块，右键打开，左键一下就挖掘下来了"）。
 * 拿背负电台右键方块面放下（面板朝向放的人）；右键开电台界面，与战术电台同一套电台网；瞬间破坏，掉回带 IFF / 代号的背负电台。
 * 外观由 {@code BackpackRadioBlockRenderer} 画同一份网格。顶层类。
 */
public class BackpackRadioBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = box(3, 0, 3, 13, 11, 13);

    public BackpackRadioBlock() {
        super(BlockBehaviour.Properties.of()
                .sound(SoundType.METAL)
                .instabreak()
                .noOcclusion()
                .pushReaction(PushReaction.DESTROY)
                .isRedstoneConductor((bs, br, bp) -> false));
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** FACING = 面板朝向（朝放下它的人）。 */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public @NotNull BlockState rotate(@NotNull BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public @NotNull BlockState mirror(@NotNull BlockState state, Mirror mirror) {
        return this.rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public boolean propagatesSkylightDown(@NotNull BlockState state, @NotNull BlockGetter reader, @NotNull BlockPos pos) {
        return true;
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter world,
                                        @NotNull BlockPos pos, @NotNull CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new BackpackRadioBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, RadarAddonMod.BACKPACK_RADIO_BE.get(),
                (lvl, p, st, be) -> be.serverTick());
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level,
                                          @NotNull BlockPos pos, @NotNull Player player,
                                          @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!NetworkGuards.requireNearBlock(sp, pos, RadioNetOps.RANGE)) {
            sp.displayClientMessage(Component.literal("§c靠近背负电台（10格）再操作"), true);
            return InteractionResult.CONSUME;
        }
        TacticalRadioBlock.playRadioSfx(level, pos);
        RadioNetOps.openGui(sp, pos);
        return InteractionResult.CONSUME;
    }

    /** 中键取方块：拿到带本台 IFF / 代号的背负电台。 */
    @Override
    public @NotNull ItemStack getCloneItemStack(@NotNull BlockGetter level, @NotNull BlockPos pos, @NotNull BlockState state) {
        ItemStack stack = new ItemStack(RadarAddonMod.BACKPACK_RADIO.get());
        if (level.getBlockEntity(pos) instanceof TacticalRadioBlockEntity be) {
            if (be.getIffCode() > 0) stack.getOrCreateTag().putInt(RadioWornStation.NBT_IFF, be.getIffCode());
            if (!be.getCallsign().isEmpty()) stack.getOrCreateTag().putString(RadioWornStation.NBT_CALLSIGN, be.getCallsign());
        }
        return stack;
    }
}
