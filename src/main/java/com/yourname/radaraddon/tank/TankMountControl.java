package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.ai.ground.gun.GroundMountServo;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import com.yourname.radaraddon.crew.backend.CrewAutoloaderBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Reuse the mount servo for both bore types, including when no carrier is present. */
final class TankMountControl {
    private final GroundMountServo servo=new GroundMountServo();
    private final BlockEntity block;

    TankMountControl(BlockEntity block){this.block=block;}

    void idle(){
        if(block.isRemoved())return;
        if(block instanceof OrdinanceTelBlockEntity tel){
            tel.taov$setYaw(tel.taov$getYaw());
            tel.taov$setPitch(tel.taov$getPitch());
        }else if(block instanceof ICannonAccess mount)set(mount,0,0);
    }

    boolean command(ServerLevel level,double yaw,double elevation){
        if(block.isRemoved() || !(block instanceof ICannonAccess mount) || !mount.taov$isAssembled())return false;
        var gun=CannonScopeAim.contraptionOf(block);
        if(ScopeTaovBridge.loadHeld(level,block.getBlockPos()) || gun!=null && CrewAutoloaderBlockEntity.windowOn(gun)){
            idle();
            return false;
        }
        if(block instanceof OrdinanceTelBlockEntity tel){
            tel.taov$setYaw((float)yaw);
            tel.taov$setPitch((float)elevation);
        }else{
            var d=mount.taov$getInitialDirection();
            servo.command(yaw,elevation);
            double[] rate=servo.step(mount.taov$getYaw(),mount.taov$getPitch(),0,
                    d!=null && GroundMountServo.pitchFlip(d.getStepX(),d.getStepY(),d.getStepZ()));
            set(mount,(float)rate[0],(float)rate[1]);
        }
        return true;
    }

    private static void set(ICannonAccess mount,float yaw,float pitch){
        var horizontal=mount.taov$getYawInterface();
        var vertical=mount.taov$getPitchInterface();
        if(horizontal!=null)horizontal.setSpeed(yaw);
        if(vertical!=null)vertical.setSpeed(pitch);
    }
}
