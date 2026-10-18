package com.yourname.radaraddon.array;

import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Copy the neighbouring orientation and snap shared edges when placing tiles; sneak opts out. */
public final class ArrayBlockItem extends BlockItem {
    public ArrayBlockItem(ArrayBlock b){super(b,new Item.Properties());}
    @Override public InteractionResult place(BlockPlaceContext context){
        BlockPos target=context.getClickedPos(), source=target.relative(context.getClickedFace().getOpposite());
        ArrayPose aligned=null;
        if(!context.getLevel().isClientSide&&VsPhysics.isLiveLevel(context.getLevel())
                &&context.getPlayer()!=null&&!context.getPlayer().isShiftKeyDown()&&getBlock()!=ArrayContent.PATRIOT){
            BlockEntity be=AntennaIndex.existingBlockEntity(context.getLevel(),source);
            if(be instanceof ArrayPart part&&!(be instanceof ArrayCoreEntity core&&core.patriot())){
                aligned=part.pose().adjacent(target.getX()-source.getX(),target.getY()-source.getY(),target.getZ()-source.getZ());
                if(aligned==null){context.getPlayer().displayClientMessage(Component.translatable("array.radaraddon.stagger"),true);return InteractionResult.FAIL;}
            }else{
                // A tilted wall's backing voxels may touch diagonally; inspect only the 26 loaded neighbours.
                double best=Double.POSITIVE_INFINITY;
                for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
                    if(x==0&&y==0&&z==0)continue;
                    BlockEntity nearby=AntennaIndex.existingBlockEntity(context.getLevel(),target.offset(x,y,z));
                    if(!(nearby instanceof ArrayPart part)||(nearby instanceof ArrayCoreEntity core&&core.patriot()))continue;
                    ArrayPose candidate=part.pose().adjacent(-x,-y,-z);if(candidate==null)continue;
                    double score=candidate.x()*candidate.x()+candidate.y()*candidate.y()+candidate.z()*candidate.z();
                    if(score<best){best=score;aligned=candidate;}
                }
            }
        }
        InteractionResult result=super.place(context);
        if(result.consumesAction()&&!context.getLevel().isClientSide&&aligned!=null
                &&AntennaIndex.existingBlockEntity(context.getLevel(),target) instanceof ArrayPart part)part.configure(aligned,true);
        return result;
    }
}
