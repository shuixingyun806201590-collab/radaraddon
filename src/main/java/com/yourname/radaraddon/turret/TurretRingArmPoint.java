package com.yourname.radaraddon.turret;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.cannon.MountedAircraftCannonContraption;
import com.yourname.radaraddon.cannon.giant.MountedGiantContraption;
import com.yourname.radaraddon.cannon.naval.NavalCannonIds;
import com.yourname.radaraddon.crew.backend.CrewQfBreech;
import com.yourname.radaraddon.rcws.*;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.cannon_control.contraption.*;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.CannonMountPoint;

public final class TurretRingArmPoint extends ArmInteractionPoint {
    public TurretRingArmPoint(TurretRingArmInteractionPointType type,Level level,BlockPos pos,BlockState state){
        super(type,level,pos,state);
    }
    @Override public Vec3 getInteractionPositionVector(){return VecHelper.getCenterOf(pos);}
    private TurretRingBlockEntity ring(){
        var ring=TurretRingBlock.resolveMaster(level,pos);
        return ring!=null && ring.active() && !ring.stowing()?ring:null;
    }
    @Override public int getSlotCount(){
        var ring=ring();
        return ring==null?0:ring.mountedCannonsView().size();
    }
    @Override public ItemStack extract(int slot,int amount,boolean simulate){
        var ring=ring();
        if(ring==null || amount<=0 || slot<0 || slot>=ring.mountedCannonsView().size())return ItemStack.EMPTY;
        var entity=ring.mountedCannonsView().get(slot).entity();
        return CrewQfBreech.ejectSpent(CrewQfBreech.of(entity),simulate);
    }
    @Override public ItemStack insert(ItemStack stack,boolean simulate){
        var ring=ring();
        if(ring==null || stack.isEmpty())return stack;
        for(var rc:ring.mountedCannonsView()){
            var entity=rc.entity();
            if(entity==null || !entity.isAlive() || entity.level()!=level)continue;
            ItemStack left;
            var gun=entity.getContraption();
            if(gun instanceof MountedAircraftCannonContraption aircraft)left=aircraft.insertFromMount(stack,simulate);
            else if(gun instanceof MountedGiantContraption giant)left=giant.insertShells(entity,stack.copy(),simulate);
            else if(gun instanceof MountedBigCannonContraption big){
                if(NavalCannonIds.isNavalContraption(big))left=RingChargeLoader.insert(ring,big,entity,stack,simulate);
                else if(NavalCannonIds.isNavalMunition(Block.byItem(stack.getItem())))continue;
                else left=CannonMountPoint.bigCannonInsert(stack.copy(),simulate,big,entity);
            }else if(gun instanceof MountedAutocannonContraption auto)
                left=CannonMountPoint.autocannonInsert(stack.copy(),simulate,auto,entity);
            else left=ContraptionRackAccess.tryInsert(entity,stack.copy(),simulate);
            if(left!=null && !ItemStack.matches(left,stack))return left;
        }
        for(var cell:ring.liveCells()){
            var be=ExistingBlockEntities.get(level,cell);
            if(be instanceof DualTurretEntity dual){
                var left=dual.insert(stack,simulate);
                if(left.getCount()<stack.getCount())return left;
            }else if(be instanceof RcwsStationBlockEntity station && load(station,stack,simulate)){
                var left=stack.copy();left.shrink(1);return left;
            }
        }
        return stack;
    }
    private boolean load(RcwsStationBlockEntity station,ItemStack stack,boolean simulate){
        int rounds;
        if(station.heavy()){
            var id=ForgeRegistries.ITEMS.getKey(stack.getItem());
            if(id==null || !(id.getNamespace().equals("radaraddon") || id.getNamespace().equals("mianbaos_modernwarfare")))return false;
            if(id.getPath().equals("antitankmissile_2"))
                return !station.pod() && station.heatAmmo()<RcwsStationBlockEntity.HEAT_CAP && (simulate || station.loadHeat());
            if(!id.getPath().equals("ammobox_1"))return false;
            rounds=stack.isDamageableItem()?stack.getMaxDamage()-stack.getDamageValue():RcwsStationBlockEntity.CANNON_BOX;
        }else rounds=MgRcwsBlock.boxRounds(stack);
        return rounds>0 && station.gunAmmo()==0 && (simulate || station.loadGun(rounds));
    }
}
