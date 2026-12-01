package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.ordnance.OrdinanceTelBlock;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.*;

/** Side-facing powered elevation hub; visuals and servo are the existing modular turntable's. */
public final class TurretElevationBlock extends OrdinanceTelBlock {
    public TurretElevationBlock() { super(); registerDefaultState(defaultBlockState().setValue(TurretRegistry.CARRIED, false)); }
    @Override public BlockEntityType<? extends MechanicalBearingBlockEntity> getBlockEntityType() { return TurretRegistry.ELEVATION_BE.get(); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { super.createBlockStateDefinition(b); b.add(TurretRegistry.CARRIED); }
    @Override public RenderShape getRenderShape(BlockState s) { return s.getValue(TurretRegistry.CARRIED) ? RenderShape.INVISIBLE : super.getRenderShape(s); }
    @Override public boolean hasDynamicShape() { return true; }
    @Override public net.minecraft.world.InteractionResult use(BlockState s,net.minecraft.world.level.Level l,BlockPos p,net.minecraft.world.entity.player.Player player,net.minecraft.world.InteractionHand hand,net.minecraft.world.phys.BlockHitResult hit) {
        if(TurretFrames.ringAt(l,p)!=null) return net.minecraft.world.InteractionResult.sidedSuccess(l.isClientSide());
        return super.use(s,l,p,player,hand,hit);
    }
    @Override public void appendHoverText(net.minecraft.world.item.ItemStack stack,BlockGetter level,java.util.List<net.minecraft.network.chat.Component> lines,net.minecraft.world.item.TooltipFlag flag) {
        lines.add(net.minecraft.network.chat.Component.translatable("block.radaraddon.turret_elevation.tooltip").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
    @Override public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return TurretFrames.live(l,p) ? Shapes.empty() : super.getShape(s,l,p,c); }
    @Override public VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return TurretFrames.live(l,p) ? Shapes.empty() : super.getCollisionShape(s,l,p,c); }
}
