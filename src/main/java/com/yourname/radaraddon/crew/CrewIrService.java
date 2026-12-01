package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.crew.backend.CrewRackTarget;
import com.yourname.radaraddon.eo.OpticalWeaponService;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.guidance.ir.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Crew controls for the native IR head. Neither radar tracks nor the client can manufacture a capture. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CrewIrService {
    private static final Map<ServerLevel,Map<BlockPos,CrewIrSession>> WORLDS=new IdentityHashMap<>();
    private static final ThreadLocal<CrewIrLaunchScope> ACTIVE=new ThreadLocal<>();
    private CrewIrService() {}
    public static boolean supports(int kind) { int base=FleetRackKinds.base(kind);return base==13||base==16; }
    private static boolean live(CrewIrSession s) {
        if(!VsPhysics.isLiveLevel(s.level)||s.level.getGameTime()<s.updated)return false;
        var p=s.level.getServer().getPlayerList().getPlayer(s.operator);
        if(p==null||p.serverLevel()!=s.level||!CrewGun.seekerAccess(p,s.vehicle,s.epoch,s.mount.position()))return false;
        var state=s.mount.state();var slot=s.mount.opticalSlot();
        return state!=null&&state.getBlock()==s.physical&&slot!=null&&slot.loaded()&&slot.count()>0&&slot.kind()==s.kind;
    }
    private static CrewIrSession get(ServerLevel level,BlockPos source) {
        if(!VsPhysics.isLiveLevel(level)||source==null)return null;
        var map=WORLDS.get(level);var s=map==null?null:map.get(source);return s!=null&&live(s)?s:null;
    }
    public static boolean enabled(ServerLevel level,BlockPos source) { return get(level,source)!=null; }
    private static boolean fresh(CrewIrSession s,IrRackView v) {
        long now=s.level.getGameTime();return v!=null&&v.captured()&&now>=v.tick&&now-v.tick<=IrRackSeeker.FRESH_TICKS;
    }
    public static boolean ready(ServerLevel level,BlockPos source) { var s=get(level,source);return s!=null&&fresh(s,s.view); }
    public static CrewWeaponSensorState indication(ServerLevel level,BlockPos source) {
        var s=get(level,source);int code=s==null?IrCaptureRules.NONE:statusCode(s);
        return new CrewWeaponSensorState(CrewWeaponSensorState.IR,s!=null,code,
            s!=null&&code!=IrCaptureRules.STALE&&s.view!=null?(float)s.view.signal:0,0);
    }
    public static void toggle(ServerPlayer p,long vehicle,long epoch,CrewRackTarget mount) {
        if(mount==null||!mount.ir()||mount.irFrame()==null||!CrewGun.seekerAccess(p,vehicle,epoch,mount.position()))return;
        var level=p.serverLevel();var map=WORLDS.computeIfAbsent(level,k->new HashMap<>());var old=get(level,mount.position());
        if(old!=null&&!old.operator.equals(p.getUUID()))return;
        if(old!=null) { map.remove(mount.position());publish(old,false); }
        else {
            for(var it=map.values().iterator();it.hasNext();) { var s=it.next();if(!live(s)) { publish(s,false);it.remove(); } }
            var s=new CrewIrSession(p,vehicle,epoch,mount);map.put(mount.position(),s);observe(s);publish(s,true);
        }
        CrewGun.weaponToolsChanged(vehicle);
    }
    private static void observe(CrewIrSession s) {
        s.frame=s.mount.irFrame();s.updated=s.level.getGameTime();
        if(s.frame==null) { s.view=null;return; }
        var p=s.level.getServer().getPlayerList().getPlayer(s.operator);
        var cue=CrewGun.sensorDirection(p,s.vehicle,s.epoch,s.mount.position());
        s.view=IrRackSeeker.observe(s.level,s.key,s.frame.origin(),s.frame.forward(),cue,
            IrSeekerSpec.forRack(FleetRackKinds.base(s.kind)),s.vehicle,s.operator,true);
    }
    public static boolean fire(ServerLevel level,BlockPos source,ServerPlayer operator,BooleanSupplier nativeFire) {
        var s=get(level,source);
        if(s==null||operator==null||!s.operator.equals(operator.getUUID())||operator.serverLevel()!=level
            ||CrewGun.mountOperator(level,source)!=operator||!CrewGun.crewHolds(level,source)||ACTIVE.get()!=null||PendingPgBind.active())return false;
        observe(s);if(!fresh(s,s.view))return false;
        var scope=new CrewIrLaunchScope(s,IrLaunchCueService.nextShot());ACTIVE.set(scope);
        PendingPgBind.begin(null,scope.capture.cue.shipOrZero(),scope.shot,scope.capture.cue);
        boolean fired=false;
        try {
            boolean result=nativeFire.getAsBoolean();
            fired=result&&scope.admitted!=null&&!scope.admitted.isRemoved()&&PendingPgBind.spawned()==scope.admitted&&PendingPgBind.committed();
            IrShotTrace.note(scope.shot,"crew",fired?"committed":"rejected");return fired;
        } finally {
            if(!fired&&scope.admitted!=null) cleanup(level,scope.admitted);
            PendingPgBind.end();ACTIVE.remove();
            if(fired)spent(s,operator);
        }
    }
    private static void spent(CrewIrSession s,ServerPlayer operator) {
        var map=WORLDS.get(s.level);if(map==null||map.get(s.mount.position())!=s)return;
        map.remove(s.mount.position());publish(s,false);
        // The next rail has a different head, even when the round's kind is identical. Warm up a fresh native session.
        if(s.mount.ir()&&CrewGun.seekerAccess(operator,s.vehicle,s.epoch,s.mount.position())) {
            var next=new CrewIrSession(operator,s.vehicle,s.epoch,s.mount);map.put(s.mount.position(),next);observe(next);publish(next,true);
        }
        CrewGun.weaponToolsChanged(s.vehicle);
    }
    /** Only this exact native factory result can receive the captured hotspot, before its Join listeners. */
    public static boolean acceptsBind(Entity entity) {
        var scope=ACTIVE.get();return scope==null||entity!=null&&entity==scope.prepared&&entity.level()==scope.session.level;
    }
    public static boolean admit(ServerLevel level,BlockPos source,Entity entity,BooleanSupplier nativeAdd) {
        var scope=ACTIVE.get();if(scope==null)return nativeAdd.getAsBoolean();
        var s=scope.session;
        if(scope.admitting||scope.prepared!=null||level!=s.level||!s.mount.position().equals(source)||!live(s)||!fresh(s,scope.capture)
            ||entity==null||entity.level()!=level||entity.isRemoved()||OpticalWeaponService.owns(entity)
            ||AamKind.fromEntity(entity)!=AamKind.IR_FOX2||!IrSeekerFlight.owns(entity))return false;
        var operator=level.getServer().getPlayerList().getPlayer(s.operator);
        if(CrewGun.mountOperator(level,source)!=operator)return false;
        MissileGuidanceSystem.releaseToBreadGps(entity);
        entity.getPersistentData().remove("radaraddon_gps_only");
        entity.getPersistentData().remove("坐标模式");
        entity.getPersistentData().remove("锁定模式");
        if(entity instanceof Projectile projectile)projectile.setOwner(operator);
        scope.prepared=entity;
        PendingPgBind.onSpawned(entity);
        boolean accepted=false;scope.admitting=true;
        try {
            accepted=nativeAdd.getAsBoolean()&&!entity.isRemoved();
            if(accepted) { PendingPgBind.acceptAdded(entity);scope.admitted=entity; }
            return accepted;
        } finally {
            scope.admitting=false;
            if(!accepted) { PendingPgBind.reject();cleanup(level,entity); }
        }
    }
    private static void cleanup(ServerLevel level,Entity entity) { MissileGuidanceSystem.releaseToBreadGps(entity);ActiveMissileIndex.remove(level,entity.getUUID()); }
    private static int statusCode(CrewIrSession s) {
        var v=s.view;long now=s.level.getGameTime();return v!=null&&now>=v.tick&&now-v.tick<=IrRackSeeker.FRESH_TICKS?v.code:IrCaptureRules.STALE;
    }
    private static void publish(CrewIrSession s,boolean on) {
        var v=s.view;boolean recent=v!=null&&s.level.getGameTime()>=v.tick&&s.level.getGameTime()-v.tick<=IrRackSeeker.FRESH_TICKS;
        int code=!on?IrCaptureRules.NONE:statusCode(s);
        s.publishedCode=code;
        if(!CrewGun.primarySensor(s.level,s.vehicle,s.epoch,s.mount.position()))return;
        var packet=new CrewIrStatePacket(s.vehicle,s.epoch,on,code,recent?(float)v.signal:0,
            on&&recent&&s.frame!=null?s.frame.origin():null,on&&recent?v.axis:null);
        for(var p:s.level.players()) {
            if(!(p.getVehicle() instanceof CrewSeatEntity seat)||seat.seatPos()==null
                ||(seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER&&seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER))continue;
            var ship=VsPhysics.shipAt(s.level,seat.seatPos());if(ship!=null&&VsPhysics.shipId(ship)==s.vehicle)
                CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);
        }
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel level)||!VsPhysics.isLiveLevel(level))return;
        var map=WORLDS.get(level);if(map==null)return;
        for(var it=map.values().iterator();it.hasNext();) {
            var s=it.next();if(!live(s)) { publish(s,false);CrewGun.weaponToolsChanged(s.vehicle);it.remove();continue; }
        }
        // A denied native budget attempt is not an observation. Oldest real samples go first next time.
        var heads=new ArrayList<>(map.values());
        if(level.getGameTime()%IrRackSeeker.STEP_TICKS==0)
            heads.sort(Comparator.comparingLong((CrewIrSession s)->s.view==null?Long.MIN_VALUE:s.view.tick)
                .thenComparingLong(s->s.mount.position().asLong()));
        for(var s:heads) {
            if(level.getGameTime()%IrRackSeeker.STEP_TICKS==0)observe(s);
            if(level.getGameTime()%4==0||statusCode(s)!=s.publishedCode)publish(s,true);
        }
        if(map.isEmpty())WORLDS.remove(level);
        if(level.getGameTime()%200==0)IrRackSeeker.prune(level.getGameTime());
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { if(event.getLevel() instanceof ServerLevel level)WORLDS.remove(level); }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { WORLDS.clear();ACTIVE.remove(); }
}
