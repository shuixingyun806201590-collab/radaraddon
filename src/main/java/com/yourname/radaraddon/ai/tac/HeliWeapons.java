package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.ai.BvrShotWindow;
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import java.util.function.Predicate;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/** Helicopter AGM: one observed target and one flight owner; never a frozen GPS point plus ship guidance. */
final class HeliWeapons {
    private HeliWeapons() {}

    /** One shared solve for attitude and release; never aim at an already compensated virtual point. */
    static Vec3 rocketLay(ServerLevel level, Object ship, Vec3 own, Vec3 nose, GaTarget target, int side) {
        if (!VsPhysics.isLiveLevel(level) || target == null || nose == null) return null;
        Vec3 at = GaWeapons.muzzle(level, ship, own, nose, side);
        return GaWeapons.laid(GaBallistics.POD, ship, at, target.pos, target.vel);
    }
    static boolean rocket(ServerLevel level, Object ship, Vec3 own, Vec3 nose, Vec3 d, int side) {
        if (d == null || nose.dot(d) < Math.cos(HeliPlanner.ROCKET_CONE)) return false;
        return GaWeapons.podRocket(level,ship,GaWeapons.muzzle(level,ship,own,nose,side),d,side);
    }

    // A narrow optical hit through branches is not enough clearance for launch.
    static boolean endsClear(Vec3 from,Vec3 to,Predicate<BlockPos> blocked){
        Vec3 delta=to.subtract(from), step=delta.normalize().scale(Math.min(26,delta.length()*.5));
        Vec3 flank=new Vec3(delta.z,0,-delta.x).normalize().scale(.55);
        for(int side=-1;side<=1;side++){
            Vec3 a=from.add(flank.scale(side)), b=to.add(flank.scale(side));
            if(!free(a,a.add(step),blocked) || !free(b.subtract(step),b,blocked))return false;
        }
        return free(to,to.add(0,6,0),blocked);
    }

    private static boolean free(Vec3 from,Vec3 to,Predicate<BlockPos> blocked){
        return BlockGetter.traverseBlocks(from,to,blocked,(test,pos)->test.test(pos)?Boolean.FALSE:null,unused->Boolean.TRUE);
    }

    private static boolean clearLaunch(ServerLevel l,Vec3 from,long host,long target,Vec3 to){
        if(to==null || !OpticalRayBudget.of(l).tryCharge(1))return false;
        var hit=WorldShipRayClip.clip(l,from,to,host);
        if(hit==null || !hit.miss() && (target<=0 || hit.shipId()!=target))return false;
        return endsClear(from,to,pos->{
            var state=LoadedBlocks.state(l,pos);
            return state==null || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
                    || !state.isAir() && !state.getCollisionShape(l,pos).isEmpty();
        });
    }

    static OpticalObservation observe(ServerLevel level,Object ship,long host,GaTarget target,OpticalChannel channel) {
        Vec3 nose=VsPhysics.directionToWorld(ship,new Vec3(0,0,1),false);
        Vec3 origin=nose==null?null:GaWeapons.gunMuzzle(ship,nose.normalize());
        if(origin==null)return null;
        boolean laser=channel==OpticalChannel.LASER;
        var far=target.shipId>0?com.yourname.radaraddon.farshell.FarTargets.get(level,target.shipId):null;
        if(far!=null){
            if(!OpticalRayBudget.of(level).tryCharge(1))return null;
            var o=HeliFarSight.acquire(level,origin,far,channel,host);
            return o!=null && o.target()!=null && o.target().kind()==OpticalTargetKind.WORLD_POINT
                    && o.target().shipId()==target.shipId && o.position()!=null && o.visibility().clear()
                    && o.quality()>=.1 && (!laser || clearLaunch(level,origin,host,target.shipId,o.position())) ? o : null;
        }
        Vec3 line=target.pos.subtract(origin);
        var bounds=laser && target.shipId>0?VsPhysics.worldBounds(VsPhysics.loadedShipById(level,target.shipId)):null;
        for(int i=bounds==null?0:-1;i<4;i++){
            if(!OpticalRayBudget.of(level).tryCharge(1))return null;
            Vec3 ray=switch(i){
                case -1 -> new Vec3(bounds.getCenter().x,bounds.maxY-.4,bounds.getCenter().z).subtract(origin);
                case 0 -> line;
                case 1 -> line.add(0,1.4,0);
                default -> line.add(new Vec3(line.z,0,-line.x).normalize().scale(i==2?1.4:-1.4));
            };
            var o=OpticalVisibilityService.acquire(level,origin,ray,ray.length()+32,channel,host);
            if(o==null||o.target()==null||o.position()==null||!o.visibility().clear()||o.quality()<.1)continue;
            if((target.shipId>0 && o.target().kind()==OpticalTargetKind.SHIP && o.target().shipId()==target.shipId
                    || target.player!=null && o.target().kind()==OpticalTargetKind.ENTITY && target.player.equals(o.target().entityId()))
                    && (!laser || clearLaunch(level,origin,host,target.shipId,o.position())))return o;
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
        if(origin==null || !clearLaunch(level,origin,host,target.shipId,o.position())
                || nose.normalize().dot(o.position().subtract(origin).normalize())<Math.cos(HeliPlanner.AGM_CONE))return false;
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
