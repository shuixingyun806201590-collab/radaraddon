package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Nearest contact before the first solid voxel. Shared by live rounds and the sight. */
record CannonContact(WorldShipRayHit block, Entity entity, Vec3 point) {
    static boolean target(Entity e, UUID owner, long sourceShip, CannonVtTargets vt) {
        if (e.getUUID().equals(owner) || !e.isPickable() || !e.isAlive() || e.isSpectator()) return false;
        if (vt != null) return !vt.protectedTarget(e);
        return sourceShip == 0 || !e.isPassenger() || VsPhysics.shipId(VsPhysics.seatedShip(e)) != sourceShip;
    }

    static Vec3 entityEntry(AABB bounds, Vec3 start, Vec3 stop) {
        AABB box=bounds.inflate((double).06f);
        return box.contains(start) ? start : box.clip(start,stop).orElse(null);
    }

    static CannonContact first(Level level, Vec3 start, Vec3 end, long ship, Predicate<Entity> target) {
        var hit=WorldShipRayClip.clip(level,start,end,ship);
        Vec3 stop=hit.location();
        Entity contact=null;
        for (Entity e:level.getEntities((Entity)null,new AABB(start,stop).inflate(.5),target)) {
            Vec3 entry=entityEntry(e.getBoundingBox(),start,stop);
            if (entry!=null) {
                stop=entry;
                contact=e;
            }
        }
        return new CannonContact(hit,contact,stop);
    }
}
