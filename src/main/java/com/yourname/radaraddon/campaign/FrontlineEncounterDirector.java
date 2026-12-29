package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.bombsight.NordenCcipService;
import com.yourname.radaraddon.eo.EoStations;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.sounds.SoundSource;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Per-save, transient observations. No player, level or VS object is retained. */
final class FrontlineEncounterDirector {
    private final CampaignSavedData data;
    private final Map<UUID,FrontObservation> players=new HashMap<>();
    private CampaignFronts fronts;
    private CampaignConvoyData convoys;
    private CampaignLift lift;
    private boolean high,low,land,strike;

    FrontlineEncounterDirector(CampaignSavedData data){this.data=data;}
    void ensureBound(ServerLevel l){if(fronts==null)bind(l);}
    private void bind(ServerLevel l){
        fronts=CampaignSiegeData.get(l).fronts;
        lift=CampaignLift.get(l);
        convoys=CampaignConvoyData.get(l);
    }

    void tick(ServerLevel l){
        bind(l);
        high=low=land=strike=false;
        boolean enabled=CampaignCitySiege.enabled(data)&&!CampaignPacTest.active(data);
        for(var p:l.players()){
            if(!p.isAlive()||CampaignIntel.exempt(data,p)||p instanceof net.minecraftforge.common.util.FakePlayer)continue;
            Vec3 at=CampaignIntel.playerPos(p);
            if(!CampaignIntel.inWorld(at))continue;
            UUID id=p.getUUID();
            var o=players.computeIfAbsent(id,key->new FrontObservation());
            Vec3 front=enabled?fronts.nearestFront(l,at,FrontLayer.CAS):null;
            int sector=front==null?-1:data.zoneCount()==1?0:fronts.nearestFrontZone(at,FrontLayer.CAS);
            double range=front==null?Double.POSITIVE_INFINITY:CampaignFront.flat(front,at);
            int surface=CampaignVillages.surface(l,(int)Math.floor(at.x),(int)Math.floor(at.z));
            double floor=surface>l.getMinBuildHeight()?surface:
                    front!=null&&Double.isFinite(front.y)?front.y:l.getSeaLevel();
            double agl=Math.max(0,at.y-floor);
            Object hull=CampaignPlayerShip.ship(p);
            boolean fast=false,aim=false;
            if(hull!=null&&front!=null&&agl>400&&agl<=data.config.get("cas_max_agl")){
                Vec3 v=VsPhysics.linearVelocity(hull),spin=VsPhysics.angularVelocity(hull);
                fast=v.horizontalDistanceSqr()>=45*45 && Math.abs(v.y)<6 && spin.lengthSqr()<.10*.10;
                long ship=CampaignIntel.playerShip(p);
                aim=CraftSessions.noseDown(p,ship,hull)||EoStations.viewing(p,ship)||NordenCcipService.watching(p);
            }
            o.sample(data.clock,data.config,sector,range,agl,hull!=null,fast,aim);
            o.front=front==null||!Double.isFinite(front.y)?null:front;
            o.trench=o.heli?fronts.nearestTrench(l,at,650):null;
            if(o.front!=null){
                if(data.clock>=o.nextDistant){
                    o.nextDistant=data.clock+240+Math.floorMod(id.hashCode()+data.clock,160);
                    p.playNotifySound(ModSounds.FRONT_DISTANT.get(),SoundSource.AMBIENT,.24f,1f);
                }
                if(data.clock>=o.nextFlyby)for(var u:data.units.values()){
                    if(u.kind!=CampaignKind.FIGHTER || !u.live() || !u.alive() || u.shell
                            || u.pos.distanceToSqr(at)>600*600 || u.vel.lengthSqr()<35*35
                            || u.vel.dot(at.subtract(u.pos))<=0)continue;
                    o.nextFlyby=data.clock+160;
                    p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                            ModSounds.FRONT_FLYBY.getHolder().orElseThrow(),SoundSource.HOSTILE,u.pos.x,u.pos.y,u.pos.z,.65f,1f,data.clock));
                    break;
                }
            }
            high|=o.cap;low|=o.heli&&!o.ground;land|=o.ground;strike|=o.cas;
        }
        players.values().removeIf(o->o.at!=data.clock);
    }
    void flak(ServerLevel l,Vec3 at){
        for(var p:l.players()){
            var o=players.get(p.getUUID());
            if(o==null||data.clock<o.nextFlak||CampaignIntel.playerPos(p).distanceToSqr(at)>520*520)continue;
            o.nextFlak=data.clock+8;
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    ModSounds.FRONT_FLAK.getHolder().orElseThrow(),SoundSource.HOSTILE,at.x,at.y,at.z,.62f,1f,data.clock));
        }
    }
    boolean ground(UUID id){var o=players.get(id);return o!=null&&o.ground;}
    boolean cas(UUID id){var o=players.get(id);return o!=null&&o.cas;}
    boolean heli(UUID id){var o=players.get(id);return o!=null&&o.heli;}
    boolean cap(UUID id){var o=players.get(id);return o!=null&&o.cap;}
    Vec3 front(UUID id){var o=players.get(id);return o==null?null:o.front;}
    Vec3 trench(UUID id){var o=players.get(id);return o==null?null:o.trench;}
    int zone(UUID id){var o=players.get(id);return o==null?-1:o.zone;}
    double agl(UUID id){var o=players.get(id);return o==null?Double.POSITIVE_INFINITY:o.agl;}

    // Count the actual owners of hulls, including pending construction and airlift hand-offs.
    int frontArmor(){return (fronts==null?0:fronts.physicalArmor())+(lift==null?0:lift.frontBodies());}
    int otherArmor(){
        int count=lift==null?0:lift.carriedBodies();
        for(var patrol:data.patrols.rows)if(patrol!=null)
            for(var hull:patrol.tanks)if(hull!=null)count++;
        for(var u:data.units.values())if(u.kind==CampaignKind.ARMOR
                && (u.shipId>0||u.gvBuild>0||CampaignGroundTanks.building(u)))count++;
        return count;
    }
    int auxiliary(){return trucks()+(lift==null?0:lift.carriers());}
    int trucks(){
        int count=0;
        if(convoys!=null)for(var c:convoys.convoys)for(var v:c.vehicles)
            if(v.build!=null||v.unit.shipId>0||v.unit.gvBuild>0)count++;
        return count;
    }
    // Absolute front quota, including occupied seats. Return empty seats to other layers.
    int armorRoom(){
        int total=(int)data.config.get("live_limit")-auxiliary()-CampaignShell.mobile(data,null);
        return Math.max(0,Math.min((int)data.config.get("ground_armor_cap"),total)-otherArmor());
    }
    boolean wantsArmor(){
        return (land||strike)&&frontArmor()==0&&otherArmor()<data.config.get("ground_armor_cap");
    }
    boolean admitArmor(){return frontArmor()<armorRoom();}
    int priority(CampaignUnit u){
        if(u.task.equals("SUPPLY"))return 0;
        if(!high&&!low&&!land&&!strike)return 1;
        return switch(u.kind){
            case FIGHTER -> high?0:2;
            case HELI -> low||land?0:2;
            case BOMBER -> strike?1:2;
            default -> 1;
        };
    }
    boolean yieldSlot(CampaignUnit u){
        return priority(u)==2 && !u.task.equals("RAID") && !u.task.equals("EGRESS")
                && !AirRoute.runwayMotion(u) && (u.hostile==null||!players.containsKey(u.hostile));
    }
}
