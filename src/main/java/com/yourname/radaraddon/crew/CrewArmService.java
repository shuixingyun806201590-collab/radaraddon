package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.crew.backend.CrewRackTarget;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

/** A passive receiver on the selected physical weapon. Only loaded, emitting sources are observations. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CrewArmService {
    private static final Map<ServerLevel,Map<BlockPos,CrewArmSession>> WORLDS=new IdentityHashMap<>();
    private CrewArmService() {}
    public static boolean supports(int kind) { return FleetRackKinds.base(kind)==15; }
    private static boolean live(CrewArmSession s) {
        if(!VsPhysics.isLiveLevel(s.level)||s.level.getGameTime()<s.observedAt)return false;
        var p=s.level.getServer().getPlayerList().getPlayer(s.operator);
        if(p==null||p.serverLevel()!=s.level||!CrewGun.seekerAccess(p,s.vehicle,s.epoch,s.mount.position()))return false;
        var state=s.mount.state();var slot=s.mount.opticalSlot();
        return state!=null&&state.getBlock()==s.physical&&slot!=null&&slot.loaded()&&slot.count()>0&&slot.kind()==s.kind;
    }
    static CrewArmSession get(ServerLevel level,BlockPos source) {
        if(!VsPhysics.isLiveLevel(level)||source==null)return null;
        var map=WORLDS.get(level);var s=map==null?null:map.get(source);return s!=null&&live(s)?s:null;
    }
    public static boolean ready(ServerLevel level,BlockPos source) { var s=get(level,source);return s!=null&&s.head.ready(level.getGameTime()); }
    public static CrewWeaponSensorState indication(ServerLevel level,BlockPos source) {
        var s=get(level,source);long now=level.getGameTime();
        return new CrewWeaponSensorState(CrewWeaponSensorState.ARM,s!=null,s==null?0:s.head.state(now),0,
            s!=null&&now>=s.observedAt&&now-s.observedAt<=10?s.head.visible().size():0);
    }
    /** No worldPos lookup for silent/unloaded entries: their last measured point must remain frozen. */
    static List<CrewArmContact> signals(ServerLevel level,long ownShip) {
        if(!VsPhysics.isLiveLevel(level))return List.of();
        var out=new ArrayList<CrewArmContact>();
        for(var e:RadiatingEmitterIndex.all(level).values()) {
            if(e.shipId()!=0&&e.shipId()==ownShip||!level.isLoaded(e.pos())||!level.isLoaded(e.rf())||!EmitterWatch.isRadiating(level,e.pos()))continue;
            var point=RadiatingEmitterIndex.worldPos(level,e.pos());
            if(CrewArmHead.finite(point))out.add(new CrewArmContact(e.pos(),e.rf(),e.shipId(),e.kind().ordinal(),point));
        }
        return out;
    }
    static void observe(CrewArmSession s) {
        s.frame=s.mount.seekerFrame();s.observedAt=s.level.getGameTime();
        s.head.observe(s.frame==null?List.of():signals(s.level,s.vehicle),s.frame==null?null:s.frame.origin(),s.frame==null?null:s.frame.forward(),s.observedAt);
    }
    public static void action(ServerPlayer p,long vehicle,long epoch,CrewRackTarget mount,int action,boolean open) {
        if(mount==null||!mount.arm()||!CrewGun.seekerAccess(p,vehicle,epoch,mount.position()))return;
        var level=p.serverLevel();var map=WORLDS.computeIfAbsent(level,k->new HashMap<>());var s=get(level,mount.position());
        if(s==null||!s.operator.equals(p.getUUID())) {
            // Authority has already been checked; takeover never inherits somebody else's selection.
            for(var it=map.values().iterator();it.hasNext();) {var old=it.next();if(!live(old)){publish(old,false);it.remove();}}
            s=new CrewArmSession(p,vehicle,epoch,mount);map.put(mount.position(),s);
        }
        observe(s);
        if(action==CrewArmActionPacket.CYCLE)s.head.cycle();
        else if(action==CrewArmActionPacket.CLEAR)s.head.clear();
        publish(s,true);
        if(open)CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),picture(s,true,true));
        CrewGun.weaponToolsChanged(vehicle);
    }
    private static CrewArmStatePacket picture(CrewArmSession s,boolean valid,boolean open) {
        var frame=valid?s.frame:null;var selected=valid?s.head.selected():null;
        var contacts=frame==null?List.<CrewArmBearing>of():s.head.visible().stream().limit(CrewArmStatePacket.MAX_SHOWN)
            .map(c->new CrewArmBearing(c.point().subtract(frame.origin()).normalize(),c.kind())).toList();
        return new CrewArmStatePacket(s.vehicle,s.epoch,open,valid?s.head.state(s.level.getGameTime()):0,selected==null?-1:selected.kind(),
            frame==null?null:frame.origin(),frame==null?null:frame.forward(),selected==null?null:s.head.bearing(),contacts);
    }
    private static void publish(CrewArmSession s,boolean valid) {
        if(!CrewGun.primarySensor(s.level,s.vehicle,s.epoch,s.mount.position()))return;
        var packet=picture(s,valid,false);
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
            var s=it.next();if(!live(s)){publish(s,false);CrewGun.weaponToolsChanged(s.vehicle);it.remove();continue;}
            if(level.getGameTime()%5==0){observe(s);publish(s,true);}
        }
        if(map.isEmpty())WORLDS.remove(level);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){if(event.getLevel() instanceof ServerLevel level)WORLDS.remove(level);}
    @SubscribeEvent public static void stop(ServerStoppedEvent event){WORLDS.clear();}
}
