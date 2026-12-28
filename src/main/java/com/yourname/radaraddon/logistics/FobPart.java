package com.yourname.radaraddon.logistics;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Invisible collision cells share the core's lifetime. Only the root has an item. */
final class FobPart extends Block {
    static final IntegerProperty X=IntegerProperty.create("x",0,1),Y=IntegerProperty.create("y",0,1),Z=IntegerProperty.create("z",0,1);
    FobPart(){super(BlockBehaviour.Properties.of().strength(1.5f,3f).noOcclusion().noLootTable());}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(X,Y,Z);}
    static BlockPos root(BlockPos p,BlockState s){return p.offset(-s.getValue(X),-s.getValue(Y),-s.getValue(Z));}
    @Override public RenderShape getRenderShape(BlockState s){return RenderShape.INVISIBLE;}
    @Override public InteractionResult use(BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){
        BlockPos main=root(p,s);
        if(!l.hasChunkAt(main))return InteractionResult.PASS;
        BlockState core=l.getBlockState(main);
        return core.is(LogisticsRegistry.FOB.get())?core.use(l,player,hand,hit.withPosition(main)):InteractionResult.PASS;
    }
    @Override public void onRemove(BlockState s,Level world,BlockPos pos,BlockState next,boolean moving){
        if(next.getBlock()!=this&&world instanceof ServerLevel l&&PostSites.live(l)){
            BlockPos main=root(pos,s);
            if(l.hasChunkAt(main)){
                if(l.getBlockState(main).is(LogisticsRegistry.FOB.get()))l.removeBlock(main,false);
            }else PostSites.deferLoss(l,main);
        }
        super.onRemove(s,world,pos,next,moving);
    }
    static void erase(ServerLevel l,BlockPos main){
        for(int i=1;i<8;i++){
            BlockPos p=main.offset(i&1,i>>1&1,i>>2);
            if(!l.hasChunkAt(p)){PostSites.deferCell(l,p);continue;}
            BlockState b=l.getBlockState(p);
            if(b.is(LogisticsRegistry.PART.get())&&main.equals(root(p,b)))l.removeBlock(p,false);
        }
    }
}
