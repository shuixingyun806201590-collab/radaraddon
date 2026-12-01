package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.turret.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.crew.backend.CrewCampaignUnits;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import java.util.*;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.sensor.SensorCore;
import com.yourname.radaraddon.sensor.RadarJamRules;
import net.minecraftforge.network.PacketDistributor;

/** Vehicle radar power is independent of weapon choice, and only applies to occupied automatic crew turrets. */
public final class CrewRadar {
    private CrewRadar() {}
    private static final Map<Long,CrewRadarSession> SESSIONS=new HashMap<>();
    private static long nextEpoch;
    private static List<RadarAntennaBlockEntity> antennas(ServerLevel level,Object ship) {
        if(!VsPhysics.isLiveLevel(level)) return List.of();
        return TurretGunPort.all(level,ship).stream().filter(TurretRingBlockEntity::crewAutomatic)
            .flatMap(r->TurretBearings.bearings(r).stream()).filter(b->b instanceof RadarAntennaBlockEntity)
            .map(b->(RadarAntennaBlockEntity)b).filter(b->!b.isRemoved()).distinct()
            .sorted(Comparator.comparing(RadarAntennaBlockEntity::getBlockPos)).toList();
    }
    public static int flags(ServerLevel level,Object ship) {
        var antennas=antennas(level,ship);
        return antennas.isEmpty()?0:CrewGunStatusPacket.C_RADAR | (antennas.stream().anyMatch(RadarAntennaBlockEntity::crewRadarOn)?CrewGunStatusPacket.C_RADAR_ON:0);
    }
    public static void toggle(ServerPlayer p,long expectedShip) {
        Object ship=vehicle(p,expectedShip);if(ship==null) return;
        var antennas=antennas(p.serverLevel(),ship);
        if(antennas.isEmpty()) return;
        long now=p.serverLevel().getGameTime();
        if(antennas.stream().anyMatch(a->now-a.crewSwitchAt()<5)) return;
        boolean on=antennas.stream().noneMatch(RadarAntennaBlockEntity::crewRadarOn);
        for(var ant:antennas) ant.setCrewRadarOn(on);
        var session=SESSIONS.get(expectedShip);
        if(session!=null && session.level==p.serverLevel()) { emission(session,false);stop(session);session.memory.clear();session.epoch=++nextEpoch; }
        p.displayClientMessage(Component.translatable(on?"crew.radaraddon.radar_on":"crew.radaraddon.radar_off"),true);
    }

    private static boolean available(RadarAntennaBlockEntity ant) { return ant!=null && !ant.isRemoved() && ant.linkConsoles().isEmpty(); }
    private static void stop(CrewRadarSession s) {
        if(s.drove && available(s.antenna)) s.antenna.endStare();
        s.drove=false;s.previous=Float.NaN;
    }
    private static void bind(CrewRadarSession s,RadarAntennaBlockEntity ant) {
        emission(s,false);stop(s);s.antenna=ant;s.memory.clear();s.epoch=++nextEpoch;s.lastScan=Long.MIN_VALUE/2;
        s.state=CrewRadarFramePacket.UNAVAILABLE;s.range=0;
    }
    private static void emission(CrewRadarSession s,boolean on) {
        if(s.antenna==null) return;
        var pos=s.antenna.getBlockPos();
        if(on) com.yourname.radaraddon.guidance.RadiatingEmitterIndex.upsert(s.level,pos,VsPhysics.shipId(s.ship),
            s.memory.locked()==0?com.yourname.radaraddon.guidance.RadiatingEmitterKind.SEARCH:com.yourname.radaraddon.guidance.RadiatingEmitterKind.TRACKING,true,pos);
        else if(s.emitting) com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(s.level,pos);
        if(s.emitting!=on) com.yourname.radaraddon.guidance.EmitterWatch.invalidate(s.level,pos);
        s.emitting=on;
    }
    public static void tick(ServerLevel level,Object ship,List<CrewGunCand> occupants) {
        if(!VsPhysics.isLiveLevel(level)) return;
        long id=VsPhysics.shipId(ship),now=level.getGameTime();
        if(CrewCampaignUnits.campaignUnit(level,id)) { forget(id);return; }
        var s=SESSIONS.get(id);
        if(s==null || s.level!=level) { forget(id);s=new CrewRadarSession(level);SESSIONS.put(id,s);s.epoch=++nextEpoch; }
        var ants=antennas(level,ship);
        if(s.antenna!=null&&!ants.contains(s.antenna) || s.antenna==null&&!ants.isEmpty())
            bind(s,ants.stream().filter(CrewRadar::available).findFirst().orElse(ants.isEmpty()?null:ants.get(0)));
        if(now<s.lastTick) bind(s,s.antenna);
        s.ship=ship;s.lastTick=now;s.memory.expire(now);
        var ant=s.antenna;
        int state=ant==null?CrewRadarFramePacket.NONE:!ant.crewRadarOn()?CrewRadarFramePacket.OFF:
            !available(ant)?CrewRadarFramePacket.BUSY:!ant.hasFeed()?CrewRadarFramePacket.NO_FEED:
            !ant.crewOperational()||!SensorCore.enabled()?CrewRadarFramePacket.UNAVAILABLE:CrewRadarFramePacket.ACTIVE;
        if(state!=CrewRadarFramePacket.ACTIVE) {
            if(s.state==CrewRadarFramePacket.ACTIVE || s.state==CrewRadarFramePacket.JAMMED || s.state==CrewRadarFramePacket.FLOODED) {
                stop(s);s.memory.clear();s.epoch=++nextEpoch;
            }
            s.state=state;s.range=0;
        } else {
            var track=s.memory.contact(s.memory.locked());
            if(track!=null) {
                ant.commandStare(RadarAntennaBlockEntity.PRI_TRACK_STARE,ant.headingToward(track.predict(now)),null);
                s.drove=true;
            } else {
                if(s.drove) stop(s);
                ant.commandSpin(RadarAntennaBlockEntity.PRI_SEARCH_SCAN,null);
            }
            if(now-s.lastScan>=2) {
                var ctx=ScanContext.forEcs(level,occupants.get(0).seat(),ant,
                    (int)com.yourname.radaraddon.combat.CombatRangeConfig.SEARCH_MAX,s.previous);
                s.origin=ctx.origin;s.range=(int)ctx.maxRange;s.previous=(float)ctx.headingDeg;s.lastScan=now;
                if(!CrewRadarMemory.finite(ctx.origin) || !CrewRadarMemory.finite(ctx.beamDir)) state=CrewRadarFramePacket.UNAVAILABLE;
                else if(ctx.searchFlooded()) state=CrewRadarFramePacket.FLOODED;
                else {
                    var frame=SensorScanOps.vehicleFrame(level,ctx,s.memory.locked());
                    if(RadarJamRules.suppressed(frame.jam)) state=CrewRadarFramePacket.JAMMED;
                    else for(var span:frame.spans) {
                        s.memory.observe(span,id,now,s.memory.locked()!=0);
                        if(s.memory.contact(span.shipId)!=null && s.memory.contact(span.shipId).seenAt()==now && !span.friend)
                            com.yourname.radaraddon.ScanExposureRegistry.register(level,span.shipId,ant.getBlockPos());
                    }
                }
                s.state=state;
                if(state!=CrewRadarFramePacket.ACTIVE) { s.memory.unlock();stop(s); }
            }
        }
        // Receiver jamming is not transmitter silence: ARM/HOJ must still see this real RF source.
        emission(s,s.state==CrewRadarFramePacket.ACTIVE || s.state==CrewRadarFramePacket.JAMMED);
        Set<UUID> viewers=new HashSet<>();
        for(var c:occupants) if(role(c.role())) {
            viewers.add(c.player().getUUID());
            if(now%5==0) send(c.player(),id,s,ants.size());
        }
        s.pages.keySet().retainAll(viewers);s.actions.keySet().retainAll(viewers);
    }
    private static boolean role(int role) { return role==CrewSeatAssign.ROLE_GUNNER || role==CrewSeatAssign.ROLE_COMMANDER; }
    private static Object vehicle(ServerPlayer p,long expected) {
        if(!p.isAlive() || p.isSpectator() || !VsPhysics.isLiveLevel(p.serverLevel())
            || !(p.getVehicle() instanceof CrewSeatEntity seat) || seat.seatPos()==null || !role(seat.seatRole())) return null;
        if(!p.serverLevel().hasChunkAt(seat.seatPos())
            || !(p.serverLevel().getBlockState(seat.seatPos()).getBlock() instanceof CrewSeatBlock block) || !role(block.role())) return null;
        Object ship=VsPhysics.shipAt(p.serverLevel(),seat.seatPos());
        return ship!=null && VsPhysics.shipId(ship)==expected && !CrewCampaignUnits.campaignUnit(p.serverLevel(),expected)?ship:null;
    }
    public static void action(ServerPlayer p,CrewRadarActionPacket packet) {
        Object ship=vehicle(p,packet.ship());if(ship==null) return;
        var s=SESSIONS.get(packet.ship());long now=p.serverLevel().getGameTime();
        if(s==null || s.level!=p.serverLevel() || now<s.lastTick || now-s.lastTick>2
            || packet.action()<0 || packet.action()>CrewRadarActionPacket.NEXT_ANTENNA) return;
        long last=s.actions.getOrDefault(p.getUUID(),Long.MIN_VALUE/2);
        if(now-last<(packet.action()==CrewRadarActionPacket.QUERY?5:2)) return;
        s.actions.put(p.getUUID(),now);
        var ants=antennas(p.serverLevel(),ship);
        if(packet.action()==CrewRadarActionPacket.QUERY) s.pages.put(p.getUUID(),CrewRadarFramePacket.page(packet.page(),s.memory.contacts(now).size()));
        else if(packet.epoch()==s.epoch && packet.revision()==s.memory.revision()) {
            if(packet.action()==CrewRadarActionPacket.NEXT_ANTENNA && !ants.isEmpty()) bind(s,ants.get((ants.indexOf(s.antenna)+1)%ants.size()));
            else if(packet.action()==CrewRadarActionPacket.UNLOCK) { s.memory.unlock();stop(s); }
            else if(s.state==CrewRadarFramePacket.ACTIVE && available(s.antenna) && s.antenna.hasFeed()
                && s.antenna.crewRadarOn() && s.antenna.crewOperational()) {
                switch(packet.action()) {
                    case CrewRadarActionPacket.SELECT -> s.memory.select(packet.target(),now);
                    case CrewRadarActionPacket.NEXT -> s.memory.next(now);
                    case CrewRadarActionPacket.LOCK -> s.memory.lock(now);
                    default -> { }
                }
            }
        }
        send(p,packet.ship(),s,ants.size());
    }
    private static void send(ServerPlayer p,long id,CrewRadarSession s,int ants) {
        long now=s.level.getGameTime();var contacts=s.memory.contacts(now);
        int page=CrewRadarFramePacket.page(s.pages.getOrDefault(p.getUUID(),0),contacts.size());s.pages.put(p.getUUID(),page);
        var rows=new ArrayList<CrewRadarOption>();
        for(int i=page*CrewRadarFramePacket.PAGE_SIZE;i<Math.min(contacts.size(),(page+1)*CrewRadarFramePacket.PAGE_SIZE);i++) {
            var c=contacts.get(i);var delta=c.position().subtract(s.origin);
            rows.add(new CrewRadarOption(c.id(),(float)delta.length(),(float)Math.toDegrees(Math.atan2(delta.z,delta.x)),
                (float)c.position().y,(float)c.velocity().length(),(int)(now-c.seenAt()),c.friend()));
        }
        String name=s.antenna==null?"":s.antenna.effectiveCallsign();if(name.length()>64) name=name.substring(0,64);
        CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new CrewRadarFramePacket(id,s.epoch,s.memory.revision(),
            s.state,name,ants,s.range,s.memory.phase(now),s.memory.selected(),s.memory.locked(),contacts.size(),page,rows));
    }
    /** Live fire permission is narrower than the displayed/coasting picture. */
    public static CrewRadarSession locked(ServerLevel level,long ship) {
        if(!VsPhysics.isLiveLevel(level)) return null;
        var s=SESSIONS.get(ship);long now=level.getGameTime();
        return s!=null && s.level==level && now>=s.lastTick && now-s.lastTick<=2 && s.state==CrewRadarFramePacket.ACTIVE
            && s.ship!=null && antennas(level,s.ship).contains(s.antenna) && available(s.antenna)
            && s.antenna.crewRadarOn() && s.antenna.hasFeed() && s.antenna.crewOperational()
            && s.memory.fireContact(now)!=null?s:null;
    }
    public static boolean equipped(ServerLevel level,Object ship) { return !antennas(level,ship).isEmpty(); }
    public static void retain(Set<Long> ships) { for(long id:new ArrayList<>(SESSIONS.keySet())) if(!ships.contains(id)) forget(id); }
    public static void forget(long ship) { var s=SESSIONS.remove(ship);if(s!=null) { emission(s,false);stop(s); } }
    public static void clear() { for(var s:SESSIONS.values()) { emission(s,false);stop(s); }SESSIONS.clear(); }
}
