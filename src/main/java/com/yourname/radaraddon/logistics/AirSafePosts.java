package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Existing, operational friendly sites only. Never create a post or load its chunks. */
public final class AirSafePosts {
    private AirSafePosts() {}

    public static boolean covers(ServerLevel level, ServerPlayer pilot, Vec3 at) {
        if (!PostSites.live(level)) return false;
        var book=SupplyBook.get(level);
        if (book.locked()) return false;
        for (var post:book.posts.values()) {
            if (!post.online()) continue;
            Vec3 center=post.airfield()?post.world(level,post.pad()):post.world(level);
            if (center==null || Math.hypot(center.x-at.x,center.z-at.z)>(post.airfield()?1200:600)) continue;
            if (pilot.getUUID().equals(post.owner)
                    || level.getPlayerByUUID(post.owner) instanceof ServerPlayer owner && pilot.isAlliedTo(owner)
                    || post.sea() && TaovAllyIff.isFriendlyPlayer(level,post.ship,pilot)) return true;
        }
        return false;
    }
}
