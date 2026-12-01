package com.yourname.radaraddon.pbk;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

public final class PbkRackLaunch {
    private PbkRackLaunch(){}
    public static boolean fire(Level l,BlockPos p){
        if(com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(l,p))return false;
        if(!(l instanceof ServerLevel sl)||!VsPhysics.isLiveLevel(sl)||!sl.hasChunkAt(p)||!(sl.getBlockState(p).getBlock() instanceof PbkRackBlock loadedRack))return false;
        if(!(sl.getBlockEntity(p) instanceof PbkRackBlockEntity rack)||rack.launching)return false;
        rack.launching=true;
        try {
        var state=sl.getBlockState(p);
        var launch=RackVsLaunch.resolveBombDrop(sl,p.getX(),p.getY(),p.getZ());
        var bomb=loadedRack.createRound(sl);
        bomb.setPos(launch.x(),launch.y(),launch.z());
        RackVsLaunch.tagBombDrop(bomb,sl,p,launch);
        configure(bomb,sl,p);
        if(!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(sl,p,bomb))return false;
        // Reentrant entity-join callbacks may have already changed the rack. Never erase a new block.
        if(sl.getBlockState(p).equals(state))com.yourname.radaraddon.bread.cannon.RackStateSwap.setKeepingData(sl,p,MountableWeaponRack.copyFacing(state,MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState()));
        sl.playSound(null,bomb.getX(),bomb.getY(),bomb.getZ(),SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF,SoundSource.BLOCKS,1,.7f);
        return true;
        } finally {rack.launching=false;}
    }
    public static void configure(PbkBombEntity bomb,ServerLevel sl,BlockPos p){
        var be=sl.hasChunkAt(p)?sl.getBlockEntity(p):null;
        if(be!=null){
            var n=be.getPersistentData();
            if(n.getBoolean("坐标模式")&&n.contains("target_x")&&n.contains("target_y")&&n.contains("target_z"))
                bomb.setTarget(n.getDouble("target_x"),n.getDouble("target_y"),n.getDouble("target_z"));
        }
        Object ship=VsPhysics.shipAt(sl,p);
        bomb.setLaunchShip(VsPhysics.shipId(ship));
    }
}
