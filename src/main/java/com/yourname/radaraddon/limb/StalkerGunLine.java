package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.bread.block.BreadHmgImpact;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayTarget;
import java.util.ArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** S50 has no shared gunner. Every shot must clear its own barrel, hull, sight and flight path. */
final class StalkerGunLine {
    private static final EntityTypeTest<Entity,LivingEntity> LIVING=EntityTypeTest.forClass(LivingEntity.class);
    private static final int MAX_BODIES=48;
    private final ArrayList<LivingEntity> nearby=new ArrayList<>();
    private final ArrayList<WorldShipRayTarget> ships=new ArrayList<>();
    private final Vec3[] path=new Vec3[4+(StalkerGunAim.FLIGHT_TICKS+1)/2];

    boolean clear(ServerLevel level,Object ship,Vec3 start,Vec3 muzzle,Vec3 spawn,Vec3 launch,double ticks,
                  LivingEntity target,StalkerGunTargets targets,Vec3 at,long hull) {
        if (!(ticks>0 && ticks<=StalkerGunAim.FLIGHT_TICKS) || !StalkerGuns.finite(start) || !StalkerGuns.finite(launch)) return false;
        var own=new WorldShipRayTarget(ship,VsPhysics.shipId(ship),VsPhysics.worldBounds(ship));
        if (own.bounds()==null) return false;
        try (ShipRayQuery ignored=ShipRayQuery.open()) {
            // Cut the line at the outside of the gun block, not at the muzzle on the far side of a wall.
            if (!visible(level,own,start,muzzle)) return false;
            // The sensor sees a voxel surface. Cross it slightly to verify the gun's own first contact.
            Vec3 end=hull>0 ? at.add(at.subtract(muzzle).normalize().scale(.5)) : at;
            if (BreadHmgImpact.firstShip(level,own,muzzle,end,ships)!=hull) return false;
            int last=2+(int)Math.ceil(ticks/2);
            path[0]=start;
            path[1]=muzzle;
            path[2]=spawn;
            AABB area=new AABB(start,muzzle).minmax(new AABB(muzzle,spawn));
            var p=StalkerGuns.v(spawn);
            var v=StalkerGuns.v(launch);
            // Segments span at most two CBC ticks, bounding the gravity approximation along the full shot.
            for (int i=3;i<=last;i++) {
                Vec3 point=StalkerGuns.mc(GunPodBallistics.position(p,v,ticks*(i-2)/(last-2)));
                if (!(point.distanceToSqr(muzzle)<=StalkerGunAim.MAX_PATH*StalkerGunAim.MAX_PATH)) return false;
                path[i]=point;
                area=area.minmax(new AABB(path[i-1],point));
            }
            for (int i=2;i<=last;i++) {
                long contact=BreadHmgImpact.firstShip(level,own,path[i-1],path[i],ships);
                if (contact==0) continue;
                if (contact!=hull || i==2) return false;
                break;
            }
            // Check beyond the intended impact too. Protected bodies veto, including captured infantry.
            Vec3 extra=path[last].subtract(path[last-1]).normalize().scale(8);
            path[last+1]=path[last].add(extra);
            level.getEntities(LIVING,area.expandTowards(extra).inflate(2),
                    body -> body!=target && body.isAlive() && !body.isRemoved(),nearby,MAX_BODIES+1);
            if (nearby.size()>MAX_BODIES) return false;
            for (int i=1;i<=last+1;i++) {
                Vec3 a=path[i-1], b=path[i];
                double pad=.45+.008*start.distanceTo(b);
                for (int j=0;j<nearby.size();j++) {
                    LivingEntity body=nearby.get(j);
                    AABB box=body.getBoundingBox().inflate(pad);
                    if ((box.contains(a) || box.contains(b) || box.clip(a,b).isPresent())
                            && !targets.allowed(body)) return false;
                }
            }
            return true;
        } finally {
            nearby.clear();
            ships.clear();
        }
    }

    private boolean visible(ServerLevel level,WorldShipRayTarget own,Vec3 a,Vec3 b) {
        return BreadHmgImpact.clear(level,own,a,b,ships);
    }
}
