package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.ai.ground.ChunkLineLoaded;
import com.yourname.radaraddon.campaign.soldier.SiegeSoldier;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.util.ArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Current native barrel trajectory, loaded terrain, other hulls and allied infantry. At most eight short segments. */
public final class GroundSecondaryLine {
    private GroundSecondaryLine() {}
    public static boolean clear(ServerLevel level, long ownShip, Vec3[] path) {
        return clear(level,ownShip,path,null);
    }

    static boolean clear(ServerLevel level, long ownShip, Vec3[] path, java.util.UUID supportNpc) {
        if (level == null || path == null || path.length < 2 || path.length > 9) return false;
        AABB box = null;
        for (Vec3 point : path) {
            if (!finite(point)) return false;
            AABB p = new AABB(point, point);
            box = box == null ? p : box.minmax(p);
        }
        // A complete bounded query; do not silently drop friendly bodies when the corridor is overcrowded.
        var friends = new ArrayList<SiegeSoldier>();
        level.getEntities(EntityTypeTest.forClass(SiegeSoldier.class), box.inflate(3),
                s -> s.isAlive() && !s.isRemoved(), friends, 129);
        if (friends.size() > 128) return false;
        double traveled = 0;
        for (int i = 1; i < path.length; i++) {
            Vec3 from = path[i - 1], to = path[i];
            if (!ChunkLineLoaded.all(from.x, from.z, to.x, to.z,
                    (x, z) -> level.getChunkSource().getChunkNow(x, z) != null)) return false;
            var hit = WorldShipRayClip.clip(level, from, to, ownShip);
            if (hit != null && !hit.miss()) return false;
            traveled += from.distanceTo(to);
            double margin = .4 + Math.min(2.5, traveled * .007);
            for (SiegeSoldier soldier : friends) {
                // Only the current support NPC can be exempted. The caller rechecks live faction and identity.
                if (supportNpc != null && supportNpc.equals(soldier.getUUID())) continue;
                AABB body = soldier.getBoundingBox().inflate(margin);
                if (body.contains(from) || body.contains(to) || body.clip(from, to).isPresent()) return false;
            }
        }
        return true;
    }

    static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z)
                && Math.abs(p.x) < 27_000_000 && Math.abs(p.y) < 27_000_000 && Math.abs(p.z) < 27_000_000;
    }
}
