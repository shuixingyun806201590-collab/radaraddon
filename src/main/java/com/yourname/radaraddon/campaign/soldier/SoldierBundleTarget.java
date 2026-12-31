package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** A fresh sighting of a loaded ground vehicle. No memory or fallback to a nearby hull. */
record SoldierBundleTarget(long ship, SoldierGrenadePlan plan) {
    static boolean hostile(ServerLevel level,int side,long actual){
        long id=AiCombatMass.canonical(level,actual);
        if(id<=0 || !VsPhysics.isShipInDimension(level,VsPhysics.loadedShipById(level,id)))return false;
        int armor=FriendlyArmor.armorSide(level,id);
        var unit=CampaignRuntime.unit(level,id);
        if(unit!=null){
            if(!unit.alive() || !unit.live() || unit.shell || unit.shipId!=id
                    || unit.kind!=CampaignKind.ARMOR && unit.kind!=CampaignKind.TRUCK)return false;
            if(armor==0)armor=-1;
        }
        if(side==SoldierSide.ENEMY){
            for(var p:level.players()){
                if(CampaignIntel.playerShip(p)!=id)continue;
                if(CampaignIntel.exempt(CampaignSavedData.get(level),p))return false;
                if(armor==0 && VsPhysics.wheelControllerIfPresent(VsPhysics.loadedShipById(level,id))!=null)armor=1;
            }
        }
        return SoldierGrenadeRules.hostileHull(side,armor);
    }

    static SoldierBundleTarget select(ServerLevel level,SoldierMob actor,long previous,boolean reload){
        Vec3 eye=actor.getEyePosition();
        int tried=0;
        for(var hull:VsShipCache.queryAround(level,eye,32,eye.y-12)){
            if(previous>0 && previous!=hull.id() || !hostile(level,actor.side(),hull.id()))continue;
            if(++tried>3 || !SoldierPathBudget.ray(level.getGameTime(),2))break;
            Vec3 at=SoldierFire.visibleHull(level,eye,hull.id(),hull.pos(),actor.member());
            if(at==null)continue;
            var sight=SoldierGrenadeWorld.clip(level,eye,at);
            if(sight==null || sight.shipId()!=hull.id() || sight.blockPos()==null
                    || !SoldierGrenadeRules.bundleRange(eye.distanceTo(sight.location()),reload))continue;
            // Aim just inside the visible flank. The descending arc may intersect the roof first.
            var plan=SoldierGrenadeThrow.bundle(level,actor,at,hull.id());
            if(plan!=null)return new SoldierBundleTarget(hull.id(),plan);
        }
        return null;
    }
}
