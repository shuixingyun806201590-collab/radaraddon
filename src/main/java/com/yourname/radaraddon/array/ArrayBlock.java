package com.yourname.radaraddon.array;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import java.util.List;

public final class ArrayBlock extends BaseEntityBlock {
    public final String model;
    public final boolean core;
    public ArrayBlock(String model,boolean core){super(Properties.of().strength(3,6).sound(SoundType.METAL).noOcclusion());this.model=model;this.core=core;}
    @Override public RenderShape getRenderShape(BlockState state){return RenderShape.ENTITYBLOCK_ANIMATED;}
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return core?new ArrayCoreEntity(p,s):new ArrayPanelEntity(p,s);}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> type){
        return core?createTickerHelper(type,ArrayContent.CORE_ENTITY,ArrayCoreEntity::tick):null;
    }
    @Override public void setPlacedBy(Level l,BlockPos p,BlockState s,LivingEntity who,ItemStack stack){
        if(l.isClientSide||!VsPhysics.isLiveLevel(l))return;
        if(l.getBlockEntity(p) instanceof ArrayPart part){
            float yaw=who==null?0:who.getDirection().getOpposite().toYRot();
            // Minecraft SOUTH=0; the model's neutral front is NORTH.
            yaw=180-yaw;if(yaw>180)yaw-=360;
            part.configure(new ArrayPose(yaw,0,0,0,0,0,1,1),true);
        }
    }
    @Override public InteractionResult use(BlockState s,Level l,BlockPos p,Player who,InteractionHand hand,BlockHitResult hit){
        if(!who.getItemInHand(hand).isEmpty())return InteractionResult.PASS;
        if(l.isClientSide)DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ArrayClient.open(p));
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack,BlockGetter level,List<Component> out,TooltipFlag flag){
        out.add(Component.translatable("array.radaraddon.edit_hint"));
        out.add(Component.translatable(core?"array.radaraddon.core_hint":"array.radaraddon.tile_hint"));
    }
}
