package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** The contact is the sortie. A materialized ship, far shell or pending assembly never creates a second flight. */
final class PatrolAir {
    static final int LIMIT=3, ENDURANCE=12000, SERVICE=1200;
    private PatrolAir(){}
    static boolean jet(String key){return key!=null && (key.equals("default:jh17")||key.startsWith("default:jh17-"));}
    static int count(CampaignSavedData d){
        int n=0;
        for(var u:d.units.values())if((u.alive()||u.shipId>0) && jet(u.blueprint))n++;
        return n;
    }
    static boolean room(CampaignSavedData d,int town){
        if(count(d)>=LIMIT)return false;
        for(var u:d.units.values())if(u.supportTown==town && (u.alive()||u.shipId>0))return false;
        return true;
    }
    static boolean blocked(CampaignSavedData d,String key){
        if(!jet(key)||count(d)<LIMIT)return false;
        if(d.clock%200==0)RadarAddonMod.LOGGER.info("[PatrolAir] waiting {} global JH-17 limit {}",key,LIMIT);
        return true;
    }
    private static AirBase capital(ServerLevel level,CampaignSavedData d){
        var cities=CampaignCityData.get(level);
        for(var b:d.air.bases.values()){
            if(!AirCommand.constructed(cities,b.slot)||cities.seed[b.slot]!=b.seed
                    || !CampaignCitySiege.capital(cities,b.slot)||CampaignCitySiege.taken(level,b.slot))continue;
            if(b.refresh(level,d.clock))d.setDirty();
            if(b.state<AirRules.CLOSED && b.length>0 && b.axis().lengthSqr()==1)return b;
        }
        return null;
    }
    static void request(ServerLevel level,CampaignSavedData d,CityRoadPatrol p,ServerPlayer viewer){
        if(d.clock<p.nextAir || d.air.protectedPlayer(d,viewer))return;
        p.nextAir=d.clock+200;
        if(!room(d,p.town)){
            if(count(d)>=LIMIT)RadarAddonMod.LOGGER.info("[PatrolAir] town={} waiting JH-17 global 3/3",p.town);
            return;
        }
        var b=capital(level,d);
        if(b==null || !b.ready(d.clock)){
            RadarAddonMod.LOGGER.debug("[PatrolAir] town={} capital runway unavailable",p.town);
            return;
        }
        var node=CampaignSiegeTanks.owner(d,b.x,b.z);
        if(node==null)return;
        String key=null;
        for(String candidate:AirCorps.JETS)if(CampaignBodies.spawnable(candidate)!=null){key=candidate;break;}
        if(key==null){RadarAddonMod.LOGGER.warn("[PatrolAir] no JH-17 schematic town={}",p.town);return;}
        var u=CampaignRuntime.newUnit(d,node,CampaignKind.FIGHTER,b.start().add(0,145,0));
        u.blueprint=key;
        u.home=u.pos;
        u.supportTown=p.town;
        u.supportBase=b.slot;
        u.supportUntil=d.clock+ENDURANCE;
        u.reinforcement=true;
        u.hostile=viewer.getUUID();
        u.task="REINFORCE";
        u.lastSeen=d.clock;
        u.lastKnown=new Vec3(p.x,CampaignIntel.playerPos(viewer).y,p.z);
        u.vel=b.axis().scale(u.kind.speed);
        u.rotation=CampaignShell.heading(b.axis());
        b.nextLaunch=d.clock+(b.state==AirRules.DAMAGED?130:65);
        d.setDirty();
        RadarAddonMod.LOGGER.info("[PatrolAir] town={} unit={} runway={} fuelUntil={} active={}",p.town,u.contact,b.slot,u.supportUntil,count(d));
    }
    static boolean expired(CampaignUnit u,long now){return now>=u.supportUntil;}
    static void tick(ServerLevel level,CampaignSavedData d,CampaignUnit u){
        var p=d.patrols.rows[u.supportTown];
        boolean returning="RETURN".equals(u.task);
        if(!returning && (expired(u,d.clock)||p==null||p.home||p.state==CityPatrolState.WIPED||!p.active()
                ||p.pair==null||!p.pair.has(CityCorps.AIR_ASSAULT))){
            u.task="RETURN";u.hostile=null;returning=true;
            u.supportExit=d.clock+Math.max(2400,(long)(u.pos.distanceTo(u.home)*40/u.kind.speed)+1200);
            var base=capital(level,d);
            if(base==null || base.slot!=u.supportBase){
                u.supportBase=-1;
                u.home=u.pos.add(0,120,1600);
            }
            RadarAddonMod.LOGGER.info("[PatrolAir] town={} unit={} {} clock={} deadline={}",u.supportTown,u.contact,
                    u.supportBase<0?"evacuate":"RTB",d.clock,u.supportUntil);
            d.setDirty();
        }
        // Native GA supplies a fresh pass loadout. Keep the generic strategic bingo logic out of this role.
        u.fuel=returning?120:120+Math.max(0,u.supportUntil-d.clock)*.05;
        if(!returning){
            u.ammo=Math.max(1,u.ammo);
            if((d.clock%20)==0){
                u.lastKnown=new Vec3(p.x,u.lastKnown.y,p.z);
                u.lastSeen=d.clock;
                if(CampaignFront.flat(u.pos,u.lastKnown)<600)u.task="ENGAGE";
            }
        } else if(u.pos.distanceTo(u.home)<180 || u.supportExit>0 && d.clock>=u.supportExit){
            if(u.live() && (d.clock%20!=0 || !CampaignBodies.virtualize(level,d,u)))return;
            if(u.shipId!=0 || !"VIRTUAL".equals(u.representation))return;
            var base=capital(level,d);
            boolean service=base!=null && base.slot==u.supportBase && u.pos.distanceTo(u.home)<180;
            if(p!=null)p.nextAir=d.clock+SERVICE;
            u.retired=true;
            d.setDirty();
            RadarAddonMod.LOGGER.info("[PatrolAir] town={} unit={} {}",u.supportTown,u.contact,service?"capital service":"withdrawn");
        }
    }
    static Vec3 goal(CampaignUnit u){return "RETURN".equals(u.task)?u.home:u.lastKnown.add(0,160,0);}
    static void move(CampaignUnit u,long now){
        Vec3 delta=goal(u).subtract(u.pos);
        if(delta.lengthSqr()<100 && !"RETURN".equals(u.task)){
            double a=now*.005;
            delta=new Vec3(Math.cos(a),0,Math.sin(a));
        }
        u.vel=delta.normalize().scale(u.kind.speed);
        u.pos=u.pos.add(u.vel.scale(.05));
        if(u.vel.horizontalDistanceSqr()>.01)u.rotation=CampaignShell.heading(u.vel.normalize());
    }
}
