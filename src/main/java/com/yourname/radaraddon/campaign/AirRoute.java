package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;


/** Fly campaign orders through the existing virtual/shell/full-body lifecycle. */
final class AirRoute {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("radaraddon");
    static boolean allied(CampaignUnit a,CampaignUnit b){
        return a!=null&&b!=null&&a!=b&&(a.air!=null||b.air!=null)&&a.faction==b.faction
                &&a.live()&&b.live()&&a.alive()&&b.alive();
    }
    static boolean taxi(CampaignUnit u){return u.air!=null&&u.air.taxi();}
    static boolean landing(CampaignUnit u){return u.air!=null&&u.air.landingTick>0&&"RETURN".equals(u.task);}
    static boolean runwayMotion(CampaignUnit u){return taxi(u)||landing(u);}
    static final int FINAL=240, ROLL=100, STOP=FINAL+ROLL+40;
    private static Vec3 finalPoint(CampaignUnit u){return u.home.subtract(u.air.runway.scale(460)).add(0,115,0);}
    private static boolean joinFinal(CampaignSavedData d,CampaignUnit u){
        var m=u.air;
        var b=d.air.bases.get(m.base);
        if(b==null||b.state>=AirRules.CLOSED||b.length<100||d.clock<b.nextLaunch)return false;
        if(CampaignFront.flat(u.pos,finalPoint(u))>200||u.pos.y<u.home.y-5||u.pos.y>u.home.y+400)return false;
        for(var v:d.units.values())if(v!=u&&v.alive()&&v.air!=null&&v.air.base==m.base&&runwayMotion(v))return false;
        m.entry=u.pos;
        m.tangent=u.vel.horizontalDistanceSqr()<1?m.runway:new Vec3(u.vel.x,0,u.vel.z).normalize();
        m.touchdown=Math.min(260,(b.length-50)*.45);
        m.landingTick=1;
        b.nextLaunch=Math.max(b.nextLaunch,d.clock+STOP+20);
        d.setDirty();
        return true;
    }
    // Same kinematic shell as takeoff. Join the runway smoothly, decelerate on
    // the ground, then park for two seconds before returning one stock unit.
    static void land(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        var m=u.air;int tick=m.landingTick;
        if(tick>STOP){
            LOG.info("[airport] parked ship={} flight={} base={}",u.shipId,m.flight,m.base);
            retire(l,d,u);return;
        }
        Vec3 touch=u.home.add(m.runway.scale(m.touchdown)).add(0,-5,0);
        double roll=Math.min(145,m.touchdown*.75);
        Vec3 next;
        if(tick<FINAL){
            double t=tick/(double)FINAL,k=1-t;
            next=m.entry.lerp(touch,t*t*(3-2*t))
                    .add(m.tangent.scale(440*t*k*k))
                    .subtract(m.runway.scale(2*roll*FINAL/ROLL*t*t*k));
        }else{
            double t=Math.min(1,(tick-FINAL)/(double)ROLL);
            next=touch.add(m.runway.scale(roll*t*(2-t)));
        }
        u.vel=next.subtract(u.pos).scale(20);
        u.pos=next;
        u.rotation=CampaignShell.heading(u.vel.horizontalDistanceSqr()<.01?m.runway:u.vel);
        m.landingTick++;
    }
    static boolean nearRunway(CampaignSavedData d,CampaignUnit u,double gap){
        return taxi(u)&&d.clock>=u.air.departure&&gap>48;
    }
    // A nominal 65-tick separation can be lost while a previous launch waits for chunks.
    static boolean runwayFree(CampaignSavedData d,CampaignUnit u){
        for(CampaignUnit other:d.units.values()){
            if(other==u||other.air==null||other.air.base!=u.air.base||!other.alive())continue;
            if(blocksStart(u,other))return false;
        }
        return true;
    }
    static boolean blocksStart(CampaignUnit u,CampaignUnit other){
        if(other.pos.distanceToSqr(u.pos)>=48*48)return false;
        if(other.live()||"MATERIALIZING".equals(other.representation))return true;
        return taxi(other)&&(other.air.departure<u.air.departure
                ||other.air.departure==u.air.departure&&other.contact<u.contact);
    }
    static boolean departure(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(!taxi(u))return false;
        AirMission m=u.air;var b=d.air.bases.get(m.base);
        if(b==null||b.state>=AirRules.CLOSED||u.task.equals("RETURN")){
            retire(l,d,u);return true;
        }
        if(d.clock<m.departure||!u.live()&&!runwayFree(d,u))return true;
        // Allow the normal, paced spawn queue a chance to show the start to observers.
        if(!u.live()&&d.clock-m.departure<35&&CampaignRuntime.near(l,u.pos)<1200)return true;
        if(!u.live()&&d.clock<u.spawnHoldUntil)return true;
        double speed=Math.min(m.fighter()?115:60,u.vel.horizontalDistance()+1.1);
        double travelled=CampaignFront.flat(u.pos,u.home);
        double climb=Math.min(1,Math.max(0,(travelled-Math.min(145,b.length*.35))/100));
        u.vel=m.runway.scale(speed).add(0,speed*.36*climb,0);
        u.pos=u.pos.add(u.vel.scale(.05));
        u.rotation=CampaignShell.heading(u.vel);
        if(u.pos.y-u.home.y>=72){m.airborneAt=d.clock;d.setDirty();}
        return true;
    }
    static void recall(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        recall(l,d,u,"order");
    }
    private static void recall(ServerLevel l,CampaignSavedData d,CampaignUnit u,String reason){
        LOG.info("[airport] return ship={} flight={} reason={} fuel={} hp={}",u.shipId,u.air.flight,reason,(int)u.fuel,(int)u.hp);
        if(taxi(u)){retire(l,d,u);return;}
        u.air.searchUntil=0;u.air.holding=false;
        u.task="RETURN";u.hostile=null;u.air.assigned=null;u.air.endAt=d.clock+10*AirRules.MINUTE;
        d.setDirty();
    }
    static void retire(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(!u.alive())return;
        var b=d.air.bases.get(u.air.base);
        if(b!=null&&b.state!=AirRules.TAKEN)b.returned(!u.air.fighter()?2:u.ace?1:0);
        CampaignFront.vanish(l,d,u);
    }
    static Vec3 goal(CampaignUnit u){
        AirMission m=u.air;
        if(u.task.equals("RETURN"))return finalPoint(u);
        if(u.task.equals("EGRESS"))return new Vec3(u.lastKnown.x,u.pos.y,u.lastKnown.z);
        if(u.hostile!=null)return u.lastKnown.add(0,m.role==AirMission.HIGH?165:45,0);
        if(m.role==AirMission.BOMBS)return u.lastKnown.add(0,160,0);
        return m.area.add(0,m.role==AirMission.INTERCEPT?60:m.role==AirMission.SUPPORT?85:210,0);
    }
    static double speed(CampaignUnit u,double pace){
        if(u.air==null)return u.kind.speed*pace;
        return AirRules.speed(u.air.fighter(),u.hostile!=null,pace);
    }
    private static boolean valid(ServerLevel l,CampaignSavedData d,CampaignUnit u,ServerPlayer p){
        if(!d.air.fighterPermitted(l,d,u,p))return false;
        long ship=CampaignIntel.playerShip(p);
        return ship>0&&ship!=u.shipId&&!allied(u,d.byShip(ship))
                &&!CampaignGepardGun.campaignSide(l,ship)&&CampaignIntel.airborne(l,p);
    }
    // A sortie keeps one player assignment across both aircraft. Re-check en route, even before acquisition.
    static boolean divert(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        var m=u.air;
        if(!m.defense&&!d.air.cycle.active()){recall(l,d,u,"stand-down");return true;}
        if(!m.intercept()||m.assigned==null)return false;
        var p=l.getServer().getPlayerList().getPlayer(m.assigned);
        if(p==null||p.serverLevel()!=l||d.air.protectedPlayer(d,p)||!AirCommand.airspace(d,m.zone,p)
                ||CampaignIntel.playerShip(p)<=0||!CampaignIntel.airborne(l,p)
                ||m.defense&&!AirCommand.localDefense(d.air.bases.get(m.base),CampaignIntel.playerPos(p))){
            recall(l,d,u,"withdrawal");return true;
        }
        var sector=d.air.space(l,d,p);
        if(sector.safe()){recall(l,d,u,"safe-zone");return true;}
        if(sector.covered()){
            if(m.defense){
                recall(l,d,u,"covered");return true;
            }
            m.holding=true;m.area=sector.orbit(d,u);m.searchUntil=0;
            u.hostile=null;u.trackSeen=-1000;u.task="INVESTIGATE";d.setDirty();
            return true;
        }
        if(m.holding||u.hostile==null&&d.encounters.cap(m.assigned)&&d.clock>=m.nextRedirect){
            m.holding=false;m.area=AirCommand.coarse(CampaignIntel.playerPos(p));
            m.nextRedirect=d.clock+200;d.setDirty();
        }
        return false;
    }
    // Only re-evaluate on loss. Ordinary radar scans remain staggered once per second.
    static void boundary(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        var p=l.getServer().getPlayerList().getPlayer(u.hostile);
        if(p==null||!p.isAlive()||p.serverLevel()!=l||!AirCommand.airspace(d,u.air.zone,p)
                ||d.clock%20==0&&!d.air.fighterPermitted(l,d,u,p))scan(l,d,u);
    }
    static void scan(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        AirMission m=u.air;
        if(m.taxi()||!m.fighter()||u.task.equals("RETURN"))return;
        if(divert(l,d,u))return;
        if(!m.intercept()&&!AirCommand.inside(d,m.zone,u.pos)){
            if(u.hostile!=null||m.approached)recall(l,d,u,"zone-exit");
            return;
        }
        m.approached=true;
        boolean replace=u.hostile!=null;
        if(replace){
            var current=l.getServer().getPlayerList().getPlayer(u.hostile);
            if(valid(l,d,u,current)){
                // Once acquired, retain pursuit until the player leaves the red area.
                u.lastKnown=CampaignIntel.playerPos(current);u.lastSeen=d.clock;u.trackSeen=d.clock;
                return;
            }
            // Losing the seat/airborne signal is not a kill. Drop hostility immediately
            // and search the last reported area briefly, without following an unseen player.
            if(current!=null&&current.serverLevel()==l&&!d.air.protectedPlayer(d,current)
                    &&AirCommand.inside(d,m.zone,CampaignIntel.playerPos(current))){
                m.searchUntil=d.clock+200;
                m.area=AirCommand.coarse(u.lastKnown);
                u.task="INVESTIGATE";
            }
            u.hostile=null;m.assigned=null;d.setDirty();
        }
        for(ServerPlayer p:l.players()){
            if(!valid(l,d,u,p))continue;
            Vec3 pos=CampaignIntel.playerPos(p);
            if(pos.distanceToSqr(u.pos)>(replace?1800*1800:5000*5000))continue;
            if(!CampaignIntel.enemySees(l,u,p,5000))continue;
            m.searchUntil=0;
            LOG.info("[airport] contact ship={} flight={} vehicle={}",u.shipId,m.flight,CampaignIntel.playerShip(p));
            u.hostile=p.getUUID();m.assigned=u.hostile;u.lastKnown=pos;u.lastSeen=d.clock;u.trackSeen=d.clock;
            u.task="ENGAGE";d.setDirty();return;
        }
        if(m.searchUntil>0){
            if(d.clock>=m.searchUntil)recall(l,d,u,"contact-timeout");
        }else if(replace)recall(l,d,u,"contact-ended");
    }
    static void second(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        var m=u.air;
        if(m.fighter()&&!"RETURN".equals(u.task)&&!"EGRESS".equals(u.task)){
            if(!m.taxi()&&(u.fuel<=60||u.hp<u.kind.hp*.25||d.clock-m.airborneAt>=20*AirRules.MINUTE)){
                recall(l,d,u,"fuel-damage-or-duration");return;
            }
            if(divert(l,d,u)&&(!m.taxi()||!u.alive()))return;
        }
        if(m.taxi()){
            if(d.clock-m.departure>3*AirRules.MINUTE && CampaignRuntime.near(l,u.pos)>1800)retire(l,d,u);
            return;
        }
        if(u.task.equals("RETURN")){
            if(m.endAt==0)recall(l,d,u,"external-return");
            if(landing(u)||joinFinal(d,u))return;
            if(d.clock>=m.endAt&&CampaignRuntime.near(l,u.pos)>1800){
                LOG.info("[airport] timeout ship={} flight={} base={}",u.shipId,m.flight,m.base);
                CampaignFront.vanish(l,d,u);
            }
            return;
        }
        if(u.task.equals("EGRESS")){
            if(d.clock>=m.endAt)CampaignFront.vanish(l,d,u);
            return;
        }
        if(u.fuel<=60||u.hp<u.kind.hp*.25||d.clock-m.airborneAt>=20*AirRules.MINUTE){
            recall(l,d,u,"fuel-damage-or-duration");return;
        }
        if(m.role==AirMission.SUPPORT){
            if(m.endAt==0&&CampaignFront.flat(u.pos,m.area)<800)m.endAt=d.clock+2*AirRules.MINUTE;
            if(m.endAt>0&&d.clock>=m.endAt)recall(l,d,u);
            return;
        }
        if(m.town<0){
            if(m.role!=AirMission.BOMBS)return;
            if(CampaignRuntime.near(l,m.area)>650){recall(l,d,u);return;}
        }else if(!CampaignCitySiege.running(l,d,m.town)&&!CampaignCitySiege.besieged(m.town)){recall(l,d,u);return;}
        if(m.role==AirMission.ESCORT){
            for(var plane:d.units.values())if(plane.alive()&&plane.air!=null&&plane.air.town==m.town&&plane.air.role==AirMission.BOMBS
                    &&plane.task.equals("RAID")){m.area=plane.pos;return;}
            recall(l,d,u);return;
        }
        if(m.role==AirMission.ARM){
            // Use the same campaign aircraft AI and contact rule as the existing IL-28ARM siege slot.
            if(m.endAt!=0&&d.clock>=m.endAt){recall(l,d,u);return;}
            if(CampaignFront.flat(u.pos,m.area)<1600){
                if(m.endAt==0)m.endAt=d.clock+2*AirRules.MINUTE;
                for(ServerPlayer p:l.players())if(!d.air.protectedPlayer(d,p)&&CampaignIntel.playerShip(p)!=0
                        &&CampaignFront.flat(CampaignIntel.playerPos(p),m.area)<1200&&CampaignIntel.enemySees(l,u,p,5000)){
                    u.hostile=p.getUUID();u.lastKnown=CampaignIntel.playerPos(p);u.lastSeen=d.clock;u.trackSeen=d.clock;
                    u.task="ENGAGE";return;
                }
            }
            u.hostile=null;u.task="INVESTIGATE";
            return;
        }
        double range=CampaignFront.flat(u.pos,m.area);
        if(range<1100&&!m.approached){
            m.approached=true;
            // One common area per formation. Resolve locally once, never home in on a moving player.
            Vec3 area=occupied(l,d,m.area);
            for(var mate:d.units.values())if(mate.alive()&&mate.air!=null&&mate.air.flight==m.flight&&mate.task.equals("RAID")){
                mate.air.approached=true;mate.lastKnown=area;
            }
        }
        if(!m.approached)return;
        // Each member starts its own pass. A delayed wingman may still be en route.
        double gap=CampaignFront.flat(u.pos,u.lastKnown);
        if(gap<1100&&m.endAt==0)m.endAt=d.clock+900;
        if(gap<240)m.endAt=Math.min(m.endAt,d.clock+180);
        boolean departing=(u.pos.x-u.lastKnown.x)*u.vel.x+(u.pos.z-u.lastKnown.z)*u.vel.z>0;
        if(m.endAt!=0&&(d.clock>=m.endAt||gap>290&&departing))egress(d,u);
    }
    static void egress(CampaignSavedData d,CampaignUnit u){
        CampaignFront.egress(u);u.air.endAt=d.clock+600;d.setDirty();
    }
    private static Vec3 occupied(ServerLevel l,CampaignSavedData d,Vec3 area){
        Vec3 sum=Vec3.ZERO;int count=0;
        for(var p:l.players())if(!d.air.protectedPlayer(d,p)&&CampaignFront.flat(CampaignIntel.playerPos(p),area)<120){
            sum=sum.add(CampaignIntel.playerPos(p));count++;
        }
        if(count==0)for(var s:l.getEntitiesOfClass(SoldierMob.class,new AABB(area,area).inflate(120,70,120),
                s->s.isAlive()&&s.side()==SoldierSide.FRIENDLY)){sum=sum.add(s.position());count++;}
        return count==0?area:new Vec3(sum.x/count,area.y,sum.z/count);
    }
    static Vec3[] slot(CampaignSavedData d,CampaignUnit u){
        AirMission m=u.air;
        if(m.taxi()||m.role==AirMission.ARM||u.hostile!=null||u.task.equals("EGRESS")||u.task.equals("RETURN"))return null;
        CampaignUnit lead=u;
        for(var o:d.units.values())if(o.alive()&&o.air!=null&&o.air.flight==m.flight&&!o.air.taxi()
                &&o.air.index<lead.air.index&&!o.task.equals("RETURN")&&!o.task.equals("EGRESS"))lead=o;
        if(lead==u||lead.hostile!=null||lead.vel.horizontalDistanceSqr()<1)return null;
        Vec3 axis=new Vec3(lead.vel.x,0,lead.vel.z).normalize();
        double side=m.index%2==1?60:-60;
        double height=lead.air.role==AirMission.HIGH?-120+12*m.index:6*m.index;
        return new Vec3[]{lead.pos.add(-axis.z*side,height,axis.x*side).subtract(axis.scale(42)),axis};
    }
    private AirRoute(){}
}
