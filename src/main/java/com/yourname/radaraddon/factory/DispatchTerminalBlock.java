package com.yourname.radaraddon.factory;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;

final class DispatchTerminalBlock extends BaseEntityBlock {
    private static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty INPUT = BooleanProperty.create("input");
    static final BooleanProperty OUTPUT = BooleanProperty.create("output");

    DispatchTerminalBlock() {
        super(Properties.of().strength(3.5F, 6F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(INPUT, false).setValue(OUTPUT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, INPUT, OUTPUT);
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DispatchTerminalEntity(pos, state);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (level instanceof ServerLevel server && placer instanceof ServerPlayer owner && !(owner instanceof FakePlayer)
                && owner.level() == level && ExistingBlockEntities.get(server, pos) instanceof DispatchTerminalEntity port) {
            port.place(owner.getUUID(), stack.hasCustomHoverName() ? stack.getHoverName().getString() : "");
            FactorySupply.select(server, port);
        }
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        boolean bind = player.isShiftKeyDown() && stack.is(RadarAddonMod.TACTICAL_RADIO_ITEM.get());
        if (!bind && !stack.isEmpty()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) {
            if (!FactorySupply.canAccess(sp, pos)) {
                sp.displayClientMessage(Component.literal("无法操作此物流口").withStyle(ChatFormatting.RED), true);
            } else if (bind) {
                if (FactorySupply.configure(sp, pos, "", true))
                    sp.displayClientMessage(Component.literal("已设为默认物流口").withStyle(ChatFormatting.GREEN), true);
            } else {
                FactoryNetwork.openTerminal(sp, pos);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel server
                && ExistingBlockEntities.get(server, pos) instanceof DispatchTerminalEntity port) {
            FactorySupply.forget(server, port);
            port.spill(server);
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
