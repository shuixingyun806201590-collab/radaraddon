package com.yourname.radaraddon.block;

import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlock;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * TAOV 同款机械轴承天线：空着手右键组装前方结构，接 Create 轴旋转。
 * 模型/材质直接引用 {@code taov_core}。
 */
public class RadarAntennaBlock extends MechanicalBearingBlock {

    public RadarAntennaBlock(Properties properties) {
        super(properties.dynamicShape());
        registerDefaultState(defaultBlockState().setValue(com.yourname.radaraddon.turret.TurretRegistry.CARRIED,false));
    }

    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<net.minecraft.world.level.block.Block, net.minecraft.world.level.block.state.BlockState> b) { super.createBlockStateDefinition(b); b.add(com.yourname.radaraddon.turret.TurretRegistry.CARRIED); }
    @Override public net.minecraft.world.level.block.RenderShape getRenderShape(net.minecraft.world.level.block.state.BlockState s) { return s.getValue(com.yourname.radaraddon.turret.TurretRegistry.CARRIED) ? net.minecraft.world.level.block.RenderShape.INVISIBLE : super.getRenderShape(s); }
    @Override public net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(net.minecraft.world.level.block.state.BlockState s, BlockGetter l, net.minecraft.core.BlockPos p, net.minecraft.world.phys.shapes.CollisionContext c) { return com.yourname.radaraddon.turret.TurretFrames.live(l,p) ? net.minecraft.world.phys.shapes.Shapes.empty() : super.getCollisionShape(s,l,p,c); }
    @Override public net.minecraft.world.phys.shapes.VoxelShape getShape(net.minecraft.world.level.block.state.BlockState s, BlockGetter l, net.minecraft.core.BlockPos p, net.minecraft.world.phys.shapes.CollisionContext c) { return com.yourname.radaraddon.turret.TurretFrames.live(l,p) ? net.minecraft.world.phys.shapes.Shapes.empty() : super.getShape(s,l,p,c); }

    @Override public net.minecraft.world.InteractionResult use(net.minecraft.world.level.block.state.BlockState s,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.world.entity.player.Player player,net.minecraft.world.InteractionHand hand,net.minecraft.world.phys.BlockHitResult hit) {
        if(com.yourname.radaraddon.turret.TurretFrames.ringAt(l,p)!=null) return net.minecraft.world.InteractionResult.sidedSuccess(l.isClientSide());
        return super.use(s,l,p,player,hand,hit);
    }

    @Override
    public BlockEntityType<? extends MechanicalBearingBlockEntity> getBlockEntityType() {
        return RadarAddonMod.RADAR_ANTENNA_ENTITY.get();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("block.radaraddon.radar_antenna.tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("block.radaraddon.radar_antenna.tooltip2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
