package com.yourname.radaraddon.tank;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

public final class TankCommandSeatBlock extends TankStationBlock {
    public static final BooleanProperty POWERED=BlockStateProperties.POWERED;
    public TankCommandSeatBlock() {
        super(Properties.of().strength(3f,9f).lightLevel(s->s.getValue(POWERED)?3:0),Block.box(1,0,1,15,12,15));
        registerDefaultState(defaultBlockState().setValue(POWERED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(POWERED);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) {
        return new TankSeatBlockEntity(pos,state);
    }
    @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        if (hand!=InteractionHand.MAIN_HAND || player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) TankSeatSessions.sit(sl,pos,sp);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
