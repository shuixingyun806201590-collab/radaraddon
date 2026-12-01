package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.munitions.ChaseableMunitions;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

/** Read the existing live munition index; no scans, spawn inference, tickets or aim writes while browsing. */
public final class CrewFlights {
    private static final Map<UUID,CrewFlightWindow> REQUESTS=new HashMap<>();
    private CrewFlights() {}
    static List<Entity> live(ServerPlayer player,long ship) {
        var level=player.serverLevel();long now=level.getGameTime();var result=new ArrayList<Entity>();
        for(var snap:ActiveMissileIndex.all(level)) {
            if(now<snap.tick() || now-snap.tick()>20)continue;
            var e=ActiveMissileIndex.resolve(level,snap.id());
            if(e!=null && e.isAlive() && !e.isRemoved() && CrewFlightOrigins.belongs(level,e,ship)) {
                var at=MunitionKinematics.worldPos(e);var velocity=MunitionKinematics.worldDelta(e);
                if(at!=null&&velocity!=null&&Double.isFinite(at.lengthSqr())&&Double.isFinite(velocity.lengthSqr())&&CrewRules.inWorld(at.x,at.z))result.add(e);
            }
        }
        result.sort(Comparator.comparing(Entity::getUUID));return result;
    }
    private static int state(Entity e,Vec3 eye) {
        if(!ChaseableMunitions.isChaseable(e))return 2;
        Vec3 point=MunitionKinematics.worldPos(e);double dx=point.x-eye.x,dz=point.z-eye.z;
        return dx*dx+dz*dz>8192.0*8192.0?1:0;
    }
    public static void handle(ServerPlayer p,CrewFlightPacket request) {
        if(p==null)return;
        if(request.action()==CrewFlightPacket.PULSE||request.action()==CrewFlightPacket.STOP){
            MissileChaseChunkSupport.crewPulse(p,request.ship(),request.request(),request.selected(),request.action()==CrewFlightPacket.STOP);return;
        }
        if(request.ship()<=0 || request.action()<CrewFlightPacket.QUERY || request.action()>CrewFlightPacket.PREVIOUS || CrewFlightAccess.ship(p)!=request.ship())return;
        var level=p.serverLevel();long now=level.getGameTime();var last=REQUESTS.get(p.getUUID());
        if(last!=null&&last.level()==level&&now>=last.tick()&&now-last.tick()<(request.action()==CrewFlightPacket.QUERY?5:1))return;
        REQUESTS.put(p.getUUID(),new CrewFlightWindow(level,now));
        Vec3 eye=VsPhysics.viewerPosition(p);if(eye==null||!Double.isFinite(eye.lengthSqr())||!CrewRules.inWorld(eye.x,eye.z))return;
        var all=live(p,request.ship());
        Entity chosen=null;
        if(request.action()==CrewFlightPacket.WATCH) {
            for(var e:all)if(e.getUUID().equals(request.selected())){chosen=e;break;}
        } else if(request.action()!=CrewFlightPacket.QUERY) {
            if(!request.selected().equals(MissileChaseChunkSupport.exactTarget(p,request.ship())))return;
            var candidates=all.stream().filter(e->state(e,eye)==0).toList();
            if(!candidates.isEmpty()) {
                int index=-1;for(int i=0;i<candidates.size();i++)if(candidates.get(i).getUUID().equals(request.selected()))index=i;
                int direction=request.action()==CrewFlightPacket.NEXT?1:-1;
                if(index<0)index=direction>0?-1:0;
                chosen=candidates.get(Math.floorMod(index+direction,candidates.size()));
            }
        }
        if(chosen!=null && state(chosen,eye)==0) {
            Vec3 point=MunitionKinematics.worldPos(chosen),dir=MunitionKinematics.worldDelta(chosen);
            if(dir.lengthSqr()<1e-8)dir=chosen.getLookAngle();
            float yaw=(float)Math.toDegrees(Math.atan2(-dir.x,dir.z)),pitch=(float)Math.toDegrees(Math.atan2(-dir.y,Math.hypot(dir.x,dir.z)));
            if(MissileChaseChunkSupport.startExact(level,p,chosen,request.ship(),CrewFlightOrigins.generation(level,request.ship()),request.request())) {
                CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new CrewFlightEnterPacket(request.ship(),request.request(),chosen.getUUID(),chosen.getId(),chosen.getName(),point,yaw,pitch));
                return;
            }
        }
        int page=Math.max(0,Math.min(request.page(),CrewFlightPagePacket.lastPage(all.size()))),start=page*CrewFlightPagePacket.PAGE_SIZE;
        var rows=new ArrayList<CrewFlightOption>();
        for(var e:all.subList(start,start+Math.min(all.size()-start,CrewFlightPagePacket.PAGE_SIZE))) {
            double distance=MunitionKinematics.worldPos(e).distanceTo(eye),speed=MunitionKinematics.worldDelta(e).length()*20;
            if(Double.isFinite(distance)&&Double.isFinite(speed))rows.add(new CrewFlightOption(e.getUUID(),e.getName(),distance,speed,state(e,eye)));
        }
        CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new CrewFlightPagePacket(request.ship(),request.request(),page,all.size(),rows));
    }
    public static void forget(UUID player){REQUESTS.remove(player);}
    public static void clearLevel(net.minecraft.server.level.ServerLevel level){REQUESTS.values().removeIf(window->window.level()==level);}
    public static void clear(){REQUESTS.clear();}
}
