package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.farshell.FarTargets;
import com.yourname.radaraddon.radionet.AirSupportHulls;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.*;
import java.util.*;

final class HeliContacts {
    static boolean clear(ServerLevel l,Vec3 from,GaTarget g){
        return g!=null && GaSense.clear(l,from,g.pos) &&
                !SoldierSmoke.blocks(OpticalObscurants.transmission(l,from,g.pos,OpticalChannel.TV));
    }

    static GaTarget refresh(ServerLevel l,HeliPilot p,Vec3 own,GaTarget g){
        if(g==null)return null;
        if(g.player!=null && l.getEntity(g.player) instanceof SoldierMob mob)
            return !mob.isAlive()?null:foot(mob,own);
        if(g.shipId>0){
            if(protectedCrew(l,p.shipId,g.shipId) || g.player==null && crew(l,g.shipId)
                    && (p.support!=null || CampaignAiPilots.flies(p.shipId)))return null;
            var far=FarTargets.get(l,g.shipId);
            if(far!=null && far.faction>=0 && p.support!=null){
                if(HeliFarSight.current(l,g.shipId)!=far ||
                        FriendlyArmor.armorSide(l,g.shipId)>0 || AirSupportHulls.contains(g.shipId) ||
                        com.yourname.radaraddon.IffRegistry.isFriend(l,p.shipId,g.shipId))return null;
                return new GaTarget(g.shipId,null,far.center,HeliFarSight.velocity(far),far.center.distanceTo(own));
            }
        }
        return HeliSense.now(l,p.shipId,g,own);
    }

    static GaTarget foot(SoldierMob m,Vec3 own){
        var at=m.getBoundingBox().getCenter();
        return new GaTarget(0,m.getUUID(),at,m.getDeltaMovement().scale(20),own.distanceTo(at));
    }

    static List<GaTarget> scan(ServerLevel l,HeliPilot p,Object ship,Vec3 own){
        boolean campaign=CampaignAiPilots.flies(p.shipId);
        var out=new ArrayList<GaTarget>();
        if(campaign)out.addAll(HeliSense.campaign(l,p.shipId,own));
        var brain=TacSense.brainPos(ship);
        if(brain==null)return out;
        for(Object other:VsPhysics.allShips(l)){
            long id=VsPhysics.shipId(other);
            if(id<=0 || id==p.shipId || !VS2ReflectionHelper.isShipInDimension(other,l))continue;
            Vec3 at=VsPhysics.worldPos(other);
            if(at==null || at.distanceToSqr(own)>1500*1500)continue;
            if(p.support!=null && (AirSupportHulls.contains(id)||p.support.exclude.contains(id)))continue;
            int armor=FriendlyArmor.armorSide(l,id);
            boolean occupied=crew(l,id);
            // Occupied campaign hulls are nominated above, with the crew's exemptions and objective radius.
            if(occupied && (campaign || p.support!=null || protectedCrew(l,p.shipId,id)))continue;
            if(!occupied && armor==0 && !AirSupportHulls.contains(id) && !GaSupport.aiHull(l,other,id)){
                var box=VsPhysics.localBounds(other);
                if(box==null || Math.max(box.getXsize(),Math.max(box.getYsize(),box.getZsize()))<HeliSense.MIN_SPAN
                        || VsPhysics.loadedShipById(l,id)==null)continue;
            }
            if(p.support!=null && (armor>0 || com.yourname.radaraddon.compat.taov.TaovAllyIff.isPlayerSideAi(l,id)))continue;
            var relation=GroundIff.ship(l,p.shipId,id);
            if(relation==GroundRelation.FRIENDLY)continue;
            if(relation!=GroundRelation.HOSTILE && !(p.support!=null && CampaignBodies.member(l,id))
                    && !(campaign && AirSupportHulls.contains(id)))continue;
            if(campaign && relation==GroundRelation.HOSTILE){
                if(com.yourname.radaraddon.IffRegistry.isFriend(l,p.shipId,id)
                        || com.yourname.radaraddon.compat.taov.TaovAllyIff.isSameTeamOrAlly(l,p.shipId,id))continue;
            }else if(!com.yourname.radaraddon.ai.AiMissileTargeting.stillLegalBvr(l,brain,p.shipId,id,1,1500))continue;
            out.add(new GaTarget(id,null,at,VsPhysics.pointVelocity(other,at),at.distanceTo(own)));
            if(out.size()>=64)break;
        }
        if(!campaign && p.support==null && !com.yourname.radaraddon.compat.taov.TaovAllyIff.isPlayerSideAi(l,p.shipId))
            GaSense.players(l,ship,brain,p.shipId,own,out,false,true);
        if(p.support!=null)for(var far:FarTargets.all(l)){
            if(out.size()>=80)break;
            if(far.faction<0 || own.distanceToSqr(far.center)>1500*1500)continue;
            var g=refresh(l,p,own,new GaTarget(far.id,null,far.center,HeliFarSight.velocity(far),0));
            if(g!=null)out.add(g);
        }
        var box=new AABB(own,own).inflate(700,400,700);
        var infantry=new ArrayList<SoldierMob>();
        l.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(SoldierMob.class),box,
                e->e.isAlive() && !e.isPassenger() && (p.support==null || e instanceof SiegeSoldier),infantry,96);
        for(var m:infantry){
            boolean enemy=m instanceof SiegeSoldier;
            if(p.support!=null?!enemy:campaign?enemy:GroundIff.entity(l,p.shipId,m)!=GroundRelation.HOSTILE)continue;
            out.add(foot(m,own));
            if(out.size()>=144)break;
        }
        return out;
    }

    private static boolean crew(ServerLevel l,long id){
        for(var player:l.players())if(CampaignIntel.playerShip(player)==id)return true;
        return false;
    }

    static boolean protectedCrew(ServerLevel l,long sid,long id){
        for(var pl:l.players())if(CampaignIntel.playerShip(pl)==id &&
                (CampaignIntel.exempt(CampaignSavedData.get(l),pl) ||
                        com.yourname.radaraddon.compat.taov.TaovAllyIff.isFriendlyPlayer(l,sid,pl)))return true;
        return false;
    }

    static boolean playerHull(ServerLevel l,GaTarget g){
        return g.shipId>0 && (g.player!=null || crew(l,g.shipId)
                || !CampaignBodies.member(l,g.shipId) && FriendlyArmor.armorSide(l,g.shipId)==0
                && GroundIfvTargets.sourceOwner(l,g.shipId)!=null);
    }

    static boolean flying(ServerLevel level,GaTarget g){
        if(g.shipId>0 && FarTargets.get(level,g.shipId)!=null){
            String kind=FarTargets.kind(level,g.shipId);
            if("ARMOR".equals(kind) || "T72".equals(kind) || "TRUCK".equals(kind) || "SHIP".equals(kind))return false;
        }
        return g.shipId>0 && (HeliDriver.pilot(g.shipId)!=null ||
                g.pos.y-TacSense.ground(level,g.pos.x,g.pos.z)>GaSense.GROUND_AGL);
    }

    static boolean along(HeliPilot p,GaTarget g,HeliOrder route,boolean air){
        double forward=TacSense.v(g.pos).sub(p.body.pos).flat().dot(route.destination(false).sub(p.body.pos).flat().unit());
        return HeliRules.enRoute(forward,g.dist,air,p.agm>0 && g.shipId>0,p.aam>0);
    }

    static GaTarget choose(ServerLevel l,HeliPilot p,Vec3 own,HeliOrder route){
        GaTarget best=null, obscured=null;
        double score=Double.MAX_VALUE;
        var stores=p.stores;
        boolean pod=stores.rounds(HeliPlanner.KIND_RK)>0;
        for(var g:p.seen){
            boolean focus=p.mission.focus!=null;
            if(focus && !g.same(p.mission.focus))continue;
            boolean flying=flying(l,g);
            boolean foot=g.shipId<=0;
            if(!focus && route!=null && !along(p,g,route,flying))continue;
            if(!focus && flying && p.aam==0 && g.dist>500)continue;
            if(!focus && !flying && (foot || p.agm==0) && g.dist>600 && p.support!=null)continue;
            boolean clustered=false;
            if(pod && p.agm==0 && foot){
                int nearby=0;
                for(var t:p.seen)if(t.shipId<=0 && t.pos.distanceToSqr(g.pos)<225 && ++nearby>=3)break;
                clustered=nearby>=3;
            }
            int rank=HeliRules.rank(flying,foot,!foot && HeliSense.span(l,g)<14,clustered,p.aam>0,p.agm>0,pod,playerHull(l,g));
            if(p.combat.illumination(g,l.getGameTime()))rank=-1;
            double value=rank*2000+g.dist-(g.same(p.target)?60:0);
            if(value>=score)continue;
            if(!clear(l,own,g)){
                // Retain a known contact for repositioning only. Never acquire a new one through cover.
                if(!flying && g.same(p.target) && p.seekingSight(l.getGameTime()))obscured=g;
                continue;
            }
            best=g;score=value;
        }
        return best==null?obscured:best;
    }
}
