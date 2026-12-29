package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.factory.FactoryLink;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;

final class SupplyBlock extends HorizontalDirectionalBlock implements EntityBlock {
    final int type;
    SupplyBlock(int type){
        super(BlockBehaviour.Properties.of().strength(type==2?1.5f:3f,3f).noOcclusion().noLootTable());
        this.type=type;registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING);}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new SupplyAnchor(pos,state);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        Level level=ctx.getLevel();BlockPos pos=ctx.getClickedPos();
        if(level.dimension()!=Level.OVERWORLD||ctx.getPlayer()==null||!VsPhysics.isLiveLevel(level))return null;
        if(VsPhysics.isShipyardBlock(level,pos)&&(type==2||level instanceof ServerLevel
                &&VsPhysics.shipId(VsPhysics.shipAt(level,pos))<=0))return null;
        if(level instanceof ServerLevel l&&!PostSites.canPlace(l,pos))return null;
        if(type==2)for(BlockPos p:BlockPos.betweenClosed(pos,pos.offset(1,1,1))){
            if(p.equals(pos))continue;
            if(level.isOutsideBuildHeight(p)||!level.getWorldBorder().isWithinBounds(p)||!level.hasChunkAt(p)
                    ||!level.getBlockState(p).isAir()||!level.mayInteract(ctx.getPlayer(),p))return null;
        }
        return defaultBlockState().setValue(FACING,ctx.getHorizontalDirection().getOpposite());
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity entity,ItemStack stack){
        if(!(level instanceof ServerLevel l)||!(entity instanceof ServerPlayer p)||!PostSites.live(l))return;
        if(!(l.getBlockEntity(pos) instanceof SupplyAnchor be))return;
        if(type==2){
            Block part=LogisticsRegistry.PART.get();
            for(int i=1;i<8;i++){
                int x=i&1,y=i>>1&1,z=i>>2;
                BlockPos at=pos.offset(x,y,z);
                if(!l.hasChunkAt(at)||!l.getBlockState(at).isAir()||!l.setBlock(at,part.defaultBlockState()
                      .setValue(FobPart.X,x).setValue(FobPart.Y,y).setValue(FobPart.Z,z),Block.UPDATE_ALL)){
                    l.removeBlock(pos,false);return;
                }
            }
        }
        PostSites.place(l,be,p.getUUID(),type);
    }
    @Override public InteractionResult use(BlockState s,Level l,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit){
        if(hand!=InteractionHand.MAIN_HAND||p.isShiftKeyDown()&&"create:wrench".equals(Warehouse.key(p.getMainHandItem())))return InteractionResult.PASS;
        if(p instanceof ServerPlayer sp&&PostSites.live(l)){
            var held=sp.getMainHandItem();
            String cargo=Warehouse.key(held);
            if(SupplyRules.MATERIALS.equals(cargo)||SupplyRules.FUEL.equals(cargo)){
                String receipt=SupplyServer.submit(sp,pos,cargo,p.isShiftKeyDown()?0:held.getCount());
                sp.displayClientMessage(net.minecraft.network.chat.Component.literal(receipt),true);
            }else FactoryLink.open(sp,pos);
        }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    @Override public void playerWillDestroy(Level level,BlockPos pos,BlockState s,Player player){
        if(!player.isCreative()&&!level.isClientSide && player.hasCorrectToolForDrops(s))
            popResource(level,pos,new ItemStack(this));
        super.playerWillDestroy(level,pos,s,player);
    }
    @Override public void onRemove(BlockState state,Level world,BlockPos pos,BlockState next,boolean moving){
        if(next.getBlock()!=this && world instanceof ServerLevel l&&PostSites.live(l)){
            if(l.getBlockEntity(pos) instanceof SupplyAnchor anchor)PostSites.remove(l,pos,anchor.base);
            if(type==2)FobPart.erase(l,pos);
        }
        super.onRemove(state,world,pos,next,moving);
    }
}
