package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.munitions.heavy.HeavyBombEntity;
import com.yourname.radaraddon.munitions.heavy.HeavyBombType;
import com.yourname.radaraddon.munitions.kg.KgBombType;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** Admission and detonation are distinct receipts, for disjoint classes of conventional ordnance. */
public final class DispatchAir {
    private DispatchAir() {}

    /** Only the two largest KG high-explosive marks. A release says nothing about impact or damage. */
    public static void released(ServerLevel level, Projectile bomb, KgBombType type, boolean bay) {
        if (type != KgBombType.KG540 && type != KgBombType.KG870) return;
        if (!VsPhysics.isLiveLevel(level) || bomb.isRemoved()) return;
        String actor = operator(level, bomb);
        if (actor.isEmpty()) actor = bay ? "航空炸弹舱" : "航弹挂架";
        DispatchWire.report(level, "bomb", bomb.getUUID().toString(), actor, bomb.position(),
                "投下 " + type.tntKg + " 公斤当量航弹");
    }

    /** HeavyBombOps calls once after the accepted main burst, never for any of its child blasts. */
    public static void detonated(ServerLevel level, HeavyBombEntity bomb, HeavyBombType type, Vec3 at) {
        if (!VsPhysics.isLiveLevel(level)) return;
        Vec3 world = CampaignIntel.inWorld(at) ? at : BlastWorldPoint.worldOrNull(level, at);
        if (world == null) return;
        String model = switch (type) {
            case FAB3000 -> "FAB-3000";
            case FAB9000 -> "FAB-9000";
            case GBU57 -> "GBU-57";
            case FAB3000_UMPK -> "FAB-3000 UMPK";
            case FAB9000_UMPK -> "FAB-9000 UMPK";
        };
        String actor = operator(level, bomb);
        DispatchWire.report(level, "heavy", bomb.getUUID().toString(), actor.isEmpty() ? model : actor, world,
                actor.isEmpty() ? "重型航弹起爆" : "投下的 " + model + " 重型航弹起爆");
    }

    /** A passenger currently aboard the carrier may not have triggered the release. */
    private static String operator(ServerLevel level, Projectile bomb) {
        var player = LaunchIdentity.ownerPlayer(bomb);
        return player == null ? "" : DispatchWire.actor(level, player.getUUID());
    }
}
