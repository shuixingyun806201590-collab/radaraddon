package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.bread.block.*;
import com.yourname.radaraddon.bread.cannon.SmokeLauncherOps;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.rcws.RcwsCrewControl;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.tank.TankInputPacket.*;

/** No virtual magazine. Every shot is submitted to the actual weapon and heat rises only on accepted fire. */
final class TankSecondary {
    private RcwsStationBlockEntity station;
    private TankWeaponScan catalog;
    private int primary,secondary;
    void command(TankTopology rig,ServerPlayer player,int keys,Vec3 point,long now,TankWeaponScan scan,int a,int b){
        catalog=scan;primary=a;secondary=b;
        step(rig,player,keys,point,now,null,true);
        catalog=null;
    }
    private boolean overheated;
    private long smokeUntil;
    float heat;

    void release() {
        if(station!=null && !station.isRemoved() && station.getLevel() instanceof net.minecraft.server.level.ServerLevel sl
                && !RcwsCrewControl.manual(station)) RcwsCrewControl.end(station,sl);
        station=null;
    }

    void step(TankTopology vehicle,ServerPlayer player,int keys,Vec3 point,long now) {
        step(vehicle,player,keys,point,now,null,false);
    }

    void step(TankTopology vehicle,ServerPlayer player,int keys,Vec3 point,long now,String selected,boolean onRing) {
        heat=Math.max(0,heat-.006f);
        if(heat<.4f) overheated=false;
        if((keys&SMOKE)!=0 && now>=smokeUntil) {
            for(var tube:vehicle.smoke)
                if(vehicle.valid(tube)) SmokeLauncherOps.tryFireCommanded(vehicle.level,tube.getBlockPos());
            smokeUntil=now+SmokeLauncherOps.FIRE_INTERVAL;
        }
        if(point==null || (onRing && selected==null && catalog==null)) { release();return; }
        if(station!=null && (!vehicle.valid(station) || RcwsCrewControl.manual(station))) release();
        boolean trigger=(keys&SECONDARY)!=0 && !overheated;
        for(var be:vehicle.secondaries) {
            if(!vehicle.valid(be) || CrewGun.crewOwnsMount(vehicle.level,be.getBlockPos())) continue;
            if(vehicle.standalone!=null && be!=vehicle.standalone)continue;
            if(onRing && com.yourname.radaraddon.turret.TurretFrames.ringAt(vehicle.level,be.getBlockPos())!=vehicle.ring) continue;
            if(selected!=null && (be instanceof BreadHmgGun ? !"hmg".equals(selected) : !"rcws".equals(selected))) continue;
            if(catalog!=null){
                var group=vehicle.ring.groupAt(be.getBlockPos());
                String key=group!=null?"g/"+group.name:be instanceof BreadHmgGun?"hmg":"rcws";
                boolean left=TankSelection.has(catalog.primaries(),primary,key);
                boolean right=TankSelection.has(catalog.secondaries(),secondary,key);
                if(!left && !right)continue;
                trigger=!overheated && ((left && (keys&TankInputPacket.FIRE)!=0) || (right && (keys&SECONDARY)!=0));
            }
            boolean shot;
            if(be instanceof BreadHmgGun gun && gun.operator()==null) {
                if(gun.belt()==0 && gun.reloadUntil()==Long.MIN_VALUE && BreadHmgAmmo.boxes(gun.items())>0) {
                    gun.setReloadUntil(now+BreadHmgRules.RELOAD_TICKS);
                    be.setChanged();
                }
                if(gun.belt()==0) continue;
                release();
                shot=aimGun(vehicle,gun,be,point,trigger);
            } else if(be instanceof RcwsStationBlockEntity st && st.gunAmmo()>0 && !RcwsCrewControl.manual(st)) {
                if(station!=st) {
                    release();
                    station=st;
                    RcwsCrewControl.begin(st,vehicle.level);
                }
                RcwsCrewControl.aim(st,vehicle.level,point,now);
                RcwsCrewControl.service(st);
                int before=st.gunAmmo();
                if(trigger && st.gunLeft()==0) st.fireGun(vehicle.level,player);
                shot=st.gunAmmo()<before;
            } else continue;
            if(shot) {
                heat=Math.min(1f,heat+.045f);
                overheated=heat>=1;
            }
            if(catalog==null)return;
        }
        if(catalog==null)release();
    }

    private static boolean aimGun(TankTopology vehicle,BreadHmgGun gun,BlockEntity be,Vec3 point,boolean trigger) {
        var pos=be.getBlockPos();
        var state=be.getBlockState();
        var facing=state.getValue(BreadHmgBlock.FACING);
        Vec3 origin=BreadHmgAim.pose(vehicle.level,pos,facing,gun.aimYaw(),gun.aimPitch())[0];
        Vec3 built=BreadHmgAim.toBuilt(vehicle.level,pos,point.subtract(origin).normalize());
        var angles=BreadHmgRules.relAim(built.x,built.y,built.z,facing.toYRot());
        var limited=BreadHmgRules.clampAim(angles[0],angles[1]);
        if(Math.abs(limited[0]-gun.aimYaw())>.1 || Math.abs(limited[1]-gun.aimPitch())>.1) {
            gun.setAim(limited[0],limited[1]);
            BreadHmgAccess.changed(be);
        }
        return trigger && BreadHmgFire.fire(vehicle.level,pos,state,be);
    }
}
