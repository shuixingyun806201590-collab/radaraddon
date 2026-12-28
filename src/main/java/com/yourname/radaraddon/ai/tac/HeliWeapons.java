package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.ai.BvrShotWindow;
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/** Helicopter AGM: one observed target and one flight owner; never a frozen GPS point plus ship guidance. */
final class HeliWeapons {
    private HeliWeapons() {}

    /** One shared solve for attitude and release; never aim at an already compensated virtual point. */
    static Vec3 rocketLay(ServerLevel level, Object ship, Vec3 own, Vec3 nose, GaTarget target, int side) {
        if (!VsPhysics.isLiveLevel(level) || target == null || nose == null) return null;
        Vec3 at = GaWeapons.muzzle(level, ship, own, nose, side);
        TacV d = GaBallistics.solve(GaBallistics.POD, TacSense.v(at), TacSense.v(VsPhysics.pointVelocity(ship,at)),
                TacSense.v(target.pos), TacSense.v(target.vel), null);
        return d == null ? null : new Vec3(d.x,d.y,d.z);
    }
    static boolean rocket(ServerLevel level, Object ship, Vec3 own, Vec3 nose, GaTarget target, int side) {
        Vec3 d = rocketLay(level,ship,own,nose,target,side);
        if (d == null || nose.dot(d) < Math.cos(HeliPlanner.ROCKET_CONE)) return false;
        return GaWeapons.podRocket(level,ship,GaWeapons.muzzle(level,ship,own,nose,side),d,side);
    }

    static OpticalObservation observe(ServerLevel level,Object ship,long host,GaTarget target,OpticalChannel channel) {
        Vec3 nose=VsPhysics.directionToWorld(ship,new Vec3(0,0,1),false);
        Vec3 origin=nose==null?null:GaWeapons.gunMuzzle(ship,nose.normalize());
        if(origin==null)return null;
        var far=target.shipId>0?com.yourname.radaraddon.farshell.FarTargets.get(level,target.shipId):null;
        if(far!=null){
            if(!OpticalRayBudget.of(level).tryCharge(1))return null;
            var o=HeliFarSight.acquire(level,origin,far,channel,host);
            return o!=null && o.target()!=null && o.target().kind()==OpticalTargetKind.WORLD_POINT
                    && o.target().shipId()==target.shipId && o.position()!=null && o.visibility().clear()
                    && o.quality()>=.1 ? o : null;
        }
        Vec3 line=target.pos.subtract(origin);
        for(int i=0;i<4;i++){
            if(!OpticalRayBudget.of(level).tryCharge(1))return null;
            Vec3 ray=switch(i){
                case 0 -> line;
                case 1 -> line.add(0,1.4,0);
                default -> line.add(new Vec3(line.z,0,-line.x).normalize().scale(i==2?1.4:-1.4));
            };
            var o=OpticalVisibilityService.acquire(level,origin,ray,ray.length()+32,channel,host);
            if(o==null||o.target()==null||o.position()==null||!o.visibility().clear()||o.quality()<.1)continue;
            if(target.shipId>0 && o.target().kind()==OpticalTargetKind.SHIP && o.target().shipId()==target.shipId
                    || target.player!=null && o.target().kind()==OpticalTargetKind.ENTITY && target.player.equals(o.target().entityId()))return o;
        }
        return null;
    }

    static boolean imaging(ServerLevel level,long host,GaTarget g,OpticalObservation o,HeliRack rack) {
        boolean infrared=rack.type==HeliPlanner.KIND_KH;
        var kind=infrared?com.yourname.radaraddon.fleet.FleetRound.KH38MT:com.yourname.radaraddon.fleet.FleetRound.SPIKE;
        var mode=infrared?WeaponSeekerMode.INFRARED:WeaponSeekerMode.VISIBLE;
        var origin=OpticalWeaponService.rackOrigin(level,rack.pos);
        if(origin==null || o==null || o.position()==null)return false;
        var dir=o.position().subtract(origin).normalize();
        var context=new WeaponLaunchContext(null,rack.pos,mode,o.target(),o.position(),g.vel,
                o.tick(),null,OpticalTuning.DEFAULT_LASER_CODE,1);
        return OpticalWeaponService.fireUsing(level,rack.pos,context,()->{
            var round=com.yourname.radaraddon.fleet.FleetLaunch.create(level,kind);
            if(round==null)return false;
            round.getPersistentData().putBoolean("ai_controlled",true);
            round.getPersistentData().putLong("radaraddon_host_ship",host);
            return com.yourname.radaraddon.fleet.FleetLaunch.spawn(level,round,rack.pos,origin,dir);
        })!=null;
    }

    static boolean agm(ServerLevel level,Object ship,long host,GaTarget target,OpticalObservation o,java.util.UUID source) {
        if(o==null || !VsPhysics.isLiveLevel(level))return false;
        Vec3 nose=VsPhysics.directionToWorld(ship,new Vec3(0,0,1),false);
        Vec3 origin=nose==null?null:GaWeapons.gunMuzzle(ship,nose.normalize());
        if(origin==null || nose.normalize().dot(o.position().subtract(origin).normalize())<Math.cos(HeliPlanner.AGM_CONE))return false;
        var context=new WeaponLaunchContext(null,null,WeaponSeekerMode.LASER,
                o.target(),o.position(),target.vel,level.getGameTime(),source,OpticalTuning.DEFAULT_LASER_CODE,1);
        var round=McreatorArrow.of(new MissiletansheEntity(MianbaosModernwarfareModEntities.MISSILETANSHE.get(),level),20,5);
        Vec3 dir=o.position().subtract(origin).normalize();
        round.setPos(origin.x,origin.y,origin.z);
        round.shoot(dir.x,dir.y,dir.z,2.8f,0);
        BvrShotWindow.lookAlong(round,dir);
        if(round instanceof AbstractArrow arrow){arrow.pickup=AbstractArrow.Pickup.DISALLOWED;arrow.setNoGravity(true);}
        round.getPersistentData().putBoolean("ai_controlled",true);
        round.getPersistentData().putLong("radaraddon_host_ship",host);
        round.getPersistentData().putFloat(TaovHeBlast.NBT_AI_HE,TaovHeBlast.AGM1_POWER);
        var brain=TacSense.brainPos(ship);
        if(brain==null)return false;
        RackVsLaunch.stampShipVelocityBeforeSpawn(round,level,brain);
        round.getPersistentData().putBoolean("heli_laser",true);
        if(!OpticalWeaponService.bindObservedAgm(round,context))return false;
        // Binding precedes Join; no register/PendingPgBind may replace this contract with a radar/GPS lock.
        if(!level.addFreshEntity(round))return false;
        var sound=net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(new net.minecraft.resources.ResourceLocation("radaraddon","missile_launcher"));
        if(sound!=null)level.playSound(null,origin.x,origin.y,origin.z,sound,net.minecraft.sounds.SoundSource.BLOCKS,4.5f,.85f);
        return true;
    }
}
