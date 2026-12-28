package com.yourname.radaraddon.logistics;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

final class SupplyAnchor extends BlockEntity {
    UUID base,owner;
    SupplyAnchor(BlockPos pos,BlockState state){super(LogisticsRegistry.BE.get(),pos,state);}
    void bind(SupplyPost p){base=p.id;owner=p.owner;setChanged();}
    @Override protected void saveAdditional(CompoundTag tag){
        super.saveAdditional(tag);
        if(base!=null&&owner!=null){tag.putUUID("Base",base);tag.putUUID("Owner",owner);}
    }
    @Override public void load(CompoundTag t){
        super.load(t);
        if(t.hasUUID("Base")&&t.hasUUID("Owner")){base=t.getUUID("Base");owner=t.getUUID("Owner");}
    }
    @Override public void onLoad(){
        super.onLoad();
        if(base!=null && level instanceof ServerLevel l && PostSites.live(l)){
            BlockPos pos=worldPosition;
            l.getServer().execute(()->{
                if(!isRemoved()&&l.hasChunkAt(pos)&&l.getBlockEntity(pos)==this)PostSites.reconcile(l,this);
            });
        }
    }
}
