package com.yourname.radaraddon.ai.tac;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;

public final class HeliHardpointBlock extends Block {
    static final DirectionProperty FORWARD = BlockStateProperties.FACING;
    static final DirectionProperty MOUNT = DirectionProperty.create("mount");
    static final EnumProperty<HeliSlot> SLOT = EnumProperty.create("type",HeliSlot.class);

    public HeliHardpointBlock() {
        super(Properties.of().strength(-1,3600000).noLootTable());
        registerDefaultState(defaultBlockState().setValue(FORWARD,Direction.SOUTH)
                .setValue(MOUNT,Direction.UP).setValue(SLOT,HeliSlot.PRIMARY));
    }
    protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FORWARD,MOUNT,SLOT);
    }
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return ctx.getPlayer()!=null && ctx.getPlayer().isCreative()
                ? defaultBlockState().setValue(FORWARD,ctx.getHorizontalDirection()).setValue(MOUNT,ctx.getClickedFace().getOpposite())
                : null;
    }
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.isCreative() || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            var next = player.isShiftKeyDown()?state.cycle(MOUNT):state.cycle(SLOT);
            level.setBlock(pos,next,2);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    next.getValue(SLOT).getSerializedName()+" / "+next.getValue(MOUNT).getName()),true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
