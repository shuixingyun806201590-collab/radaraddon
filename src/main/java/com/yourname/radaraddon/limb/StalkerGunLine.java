package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.ai.ground.ChunkLineLoaded;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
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
    private static final int MAX_BODIES=48, MAX_SHIPS=16;
    private final ArrayList<LivingEntity> nearby=new ArrayList<>();
    private final ArrayList<WorldShipRayTarget> ships=new ArrayList<>();
    private final Vec3[] path=new Vec3[10];

    boolean clear(ServerLevel level,Object ship,Vec3 start,Vec3 muzzle,Vec3 spawn,Vec3 launch,double ticks,
                  LivingEntity target,StalkerGunTargets targets) {
        if (!(ticks>0 && ticks<=12) || !StalkerGuns.finite(start) || !StalkerGuns.finite(launch)) return false;
        var own=new WorldShipRayTarget(ship,VsPhysics.shipId(ship),VsPhysics.worldBounds(ship));
        if (own.bounds()==null) return false;
        try (ShipRayQuery ignored=ShipRayQuery.open()) {
            // Cut the line at the outside of the gun block, not at the muzzle on the far side of a wall.
            if (!visible(level,own,start,muzzle) || !visible(level,own,muzzle,target.getBoundingBox().getCenter())) return false;
            int last=2+(int)Math.ceil(ticks/2);
            path[0]=start;
            path[1]=muzzle;
            path[2]=spawn;
            AABB area=new AABB(start,muzzle).minmax(new AABB(muzzle,spawn));
            var p=StalkerGuns.v(spawn);
            var v=StalkerGuns.v(launch);
            // Segments span at most two CBC ticks, bounding the gravity approximation at short range.
            for (int i=3;i<=last;i++) {
                Vec3 point=StalkerGuns.mc(GunPodBallistics.position(p,v,ticks*(i-2)/(last-2)));
                if (!(point.distanceToSqr(muzzle)<=80*80)) return false;
                path[i]=point;
                area=area.minmax(new AABB(path[i-1],point));
            }
            for (int i=2;i<=last;i++) if (!visible(level,own,path[i-1],path[i])) return false;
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
        if (!ChunkLineLoaded.all(a.x,a.z,b.x,b.z,(x,z) -> level.getChunkSource().getChunkNow(x,z)!=null)) return false;
        ships.clear();
        ships.add(own);
        for (Object ship:VsPhysics.rayShips(level,a,b)) {
            long id=VsPhysics.shipId(ship);
            if (id==own.id()) continue;
            if (id<=0 || ships.size()>=MAX_SHIPS) return false;
            ships.add(new WorldShipRayTarget(ship,id,VsPhysics.worldBounds(ship)));
        }
        var hit=WorldShipRayClip.clipMunition(level,a,b,0,ships);
        return hit.complete() && hit.hit().miss();
    }
}
