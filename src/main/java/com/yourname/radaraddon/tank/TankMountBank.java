package com.yourname.radaraddon.tank;

import com.verr1.taov.blocks.cannon_companion.CannonCompanionBlockEntity;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import java.util.*;

record TankMountBank(BlockEntity primary, List<BlockEntity> mounts, AbstractContraptionEntity shell) {
    static TankMountBank of(ServerLevel level,CannonCompanionBlockEntity companion) {
        BlockPos pivot=companion.getBlockPos();
        var primary=ExistingBlockEntities.get(level,pivot.relative(companion.leftDirection()));
        if(!CannonScopeAim.isMount(primary))return null;
        var list=new LinkedHashSet<BlockEntity>();
        list.add(primary);
        for(var offset:companion.getMountPos()){
            if(list.size()>=12)break;
            if(offset.getY()!=0 || offset.distSqr(BlockPos.ZERO)>288)continue;
            var other=ExistingBlockEntities.get(level,pivot.offset(offset));
            if(CannonScopeAim.isMount(other))list.add(other);
        }
        var shells=level.getEntitiesOfClass(AbstractContraptionEntity.class,new AABB(pivot).inflate(3),companion::isAttachedTo);
        return new TankMountBank(primary,List.copyOf(list),shells.isEmpty()?null:shells.get(0));
    }

    // A handheld binding can address a secondary directly, without a seat scan.
    static TankMountBank find(ServerLevel level,BlockEntity mount){
        if(!CannonScopeAim.isMount(mount))return null;
        var at=mount.getBlockPos();
        for(int r=1;r<=12;r++)for(var d:net.minecraft.core.Direction.Plane.HORIZONTAL){
            if(ExistingBlockEntities.get(level,at.relative(d,r)) instanceof CannonCompanionBlockEntity c){
                var bank=of(level,c);
                if(bank!=null && bank.mounts.contains(mount))return bank;
            }
        }
        return null;
    }
}
