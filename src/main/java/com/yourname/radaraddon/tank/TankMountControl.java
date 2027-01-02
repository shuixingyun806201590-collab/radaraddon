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
    private final java.util.List<TankMountControl> followers;
    private boolean pressed;
    TankMountControl(BlockEntity block,TankMountBank bank){
        this.block=block;
        followers=bank==null?java.util.List.of():bank.mounts().stream().filter(b->b!=block).map(TankMountControl::new).toList();
    }
    boolean matches(BlockEntity be,TankMountBank bank){
        return be==block && (bank==null?followers.isEmpty():bank.mounts().size()==followers.size()+1
            && followers.stream().allMatch(f->bank.mounts().contains(f.block)));
    }
    void release(ServerLevel level,java.util.UUID owner){
        idle();
        for(var f:followers)com.yourname.radaraddon.cannon.CannonScopeOccupancy.release(level,f.block.getBlockPos(),owner);
    }
    void drive(net.minecraft.server.level.ServerPlayer player,double yaw,double elevation,boolean fire){
        var level=player.serverLevel();
        if(command(level,yaw,elevation)) trigger(player,fire);
        else idleSelf();
        for(var f:followers){
            if(f.command(level,yaw,elevation)) f.trigger(player,fire);
            else f.idleSelf();
        }
    }
    private void trigger(net.minecraft.server.level.ServerPlayer player,boolean fire){
        var gun=CannonScopeAim.contraptionOf(block);
        if(gun!=null && gun.getContraption() instanceof com.yourname.radaraddon.cannon.MountedAircraftCannonContraption ac){
            if(!fire || player==null){
                if(pressed){
                    var level=block.getLevel() instanceof ServerLevel sl?sl:gun.level() instanceof ServerLevel sl?sl:null;
                    if(level!=null)ac.releaseTrigger(level,gun,gun.getController());
                }
                pressed=false;
            }else if(!pressed || !ac.triggerPowered())
                pressed=ScopeTaovBridge.tryFire(player,player.serverLevel(),block.getBlockPos());
        }else{
            pressed=false;
            if(fire && player!=null) ScopeTaovBridge.tryFire(player,player.serverLevel(),block.getBlockPos());
        }
    }
    int cooling(){
        var gun=CannonScopeAim.contraptionOf(block);
        int value=gun!=null && gun.getContraption() instanceof com.yourname.radaraddon.cannon.MountedAircraftCannonContraption ac?ac.coolingPercent():0;
        for(var f:followers)value=Math.max(value,f.cooling());
        return value;
    }

    TankMountControl(BlockEntity block){this(block,null);}

    void idle(){
        for(var f:followers)f.idle();
        idleSelf();
    }

    private void idleSelf(){
        if(pressed)trigger(null,false);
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
