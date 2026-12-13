package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import com.yourname.radaraddon.linecharge.LineChargeLauncherBlock;
import com.yourname.radaraddon.linecharge.LineChargeLauncherBlockEntity;
import com.yourname.radaraddon.linecharge.LineChargePart;
import com.yourname.radaraddon.linecharge.LineChargeServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/** Authorized tank AI uses the physical single-shot bay and its original saved rocket/rope/blast task. */
public final class GroundUr77Guns {
    private static final String PROBE_TICK="RadarAiUr77ProbeTick";
    private static final int PROBE_INTERVAL=20;
    private GroundUr77Guns() {}

    public static boolean supported(BlockEntity be){
        if(!(be instanceof LineChargeLauncherBlockEntity)||be.isRemoved())return false;
        var state=be.getBlockState();var id=ForgeRegistries.BLOCKS.getKey(state.getBlock());
        return id!=null&&"radaraddon".equals(id.getNamespace())&&"ur77_launcher".equals(id.getPath())
                &&state.getBlock() instanceof LineChargeLauncherBlock&&state.getValue(LineChargeLauncherBlock.PART)==LineChargePart.BACK;
    }

    /** The caller has already checked exact ship ownership and manual control, and entered the shared mount scope. */
    public static boolean service(ServerLevel level,long shipId,BlockEntity be,WeaponMount mount,Vec3 target,Vec3 velocity,long now){
        if(!supported(be)||be.getLevel()!=level)return false;
        var state=mount==null?be.getBlockState():mount.state();var pos=mount==null?be.getBlockPos():mount.original();
        if(!state.getValue(LineChargeLauncherBlock.LOADED)){
            if(GroundSecondaryReload.ready(be,now,LineChargeLauncherBlockEntity.RELOAD_TICKS)&&LineChargeLauncherBlock.reload(level,pos))
                GroundSecondaryReload.reset(be);
            return false;
        }
        GroundSecondaryReload.reset(be);
        if(target==null||!GroundSecondaryLine.finite(target)||!GroundSecondaryLine.finite(velocity))return false;
        var data=be.getPersistentData();long prior=data.getLong(PROBE_TICK);
        if(data.contains(PROBE_TICK)&&now>=prior&&now-prior<PROBE_INTERVAL)return false;
        data.putLong(PROBE_TICK,now);be.setChanged();ContraptionWeapons.changed(be);
        var pose=LineChargeServer.launchPose(level,pos,state.getValue(LineChargeLauncherBlock.FACING));
        if(pose==null||pose.shipId()!=shipId||!GroundUr77Corridor.clear(level,pose,target,velocity,now))return false;
        return LineChargeLauncherBlock.fire(level,pos,null);
    }
}
