package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.cannon.naval.NavalCannonIds;
import com.yourname.radaraddon.munitions.big_cannon.NavalPowderChargeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.*;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;
import java.util.*;

final class RingChargeLoader {
    private RingChargeLoader(){}
    static ItemStack insert(TurretRingBlockEntity ring,MountedBigCannonContraption gun,PitchOrientedContraptionEntity entity,
                            ItemStack stack,boolean simulate){
        Block item=Block.byItem(stack.getItem());
        BlockPos at=gun.getStartPos();
        if(!NavalCannonIds.isNavalMunition(item) || !(item instanceof BigCannonMunitionBlock ammo) || at==null
                || ring.getLevel().getGameTime()<ring.nextCharge)return stack;
        var face=gun.initialOrientation();
        StructureBlockInfo next=ammo.getHandloadingInfo(stack.copy(),at,face);
        var chain=new ArrayList<BigCannonBehavior>();
        var payload=new ArrayList<StructureBlockInfo>();
        Set<BlockPos> cells=new HashSet<>();
        boolean projectile=false;
        for(int i=0;i<gun.getBlocks().size();i++,at=at.relative(face)){
            if(!(gun.presentBlockEntities.get(at) instanceof IBigCannonBlockEntity be))break;
            BigCannonBehavior cell=be.cannonBehavior();
            var old=cell.block();
            boolean empty=old==null || old.state().isAir();
            if(!empty && (!NavalCannonIds.isNavalMunition(old.state().getBlock()) || projectile))return stack;
            if(!empty && !(old.state().getBlock() instanceof NavalPowderChargeBlock))projectile=true;
            if(i>8 || !be.blockCanHandle(next))return stack;
            chain.add(cell);cells.add(at);
            payload.add(new StructureBlockInfo(at,next.state(),next.nbt()));
            if(empty){
                if(projectile!=(item instanceof NavalPowderChargeBlock))return stack;
                if(!simulate){
                    for(int j=chain.size()-1;j>=0;j--)chain.get(j).loadBlock(payload.get(j));
                    BigCannonBlock.writeAndSyncMultipleBlockData(cells,entity,gun);
                    ring.nextCharge=ring.getLevel().getGameTime()+10;
                }
                var left=stack.copy();left.shrink(1);return left;
            }
            next=old;
        }
        return stack;
    }
}
