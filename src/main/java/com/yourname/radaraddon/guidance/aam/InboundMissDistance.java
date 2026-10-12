package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 对锁定舰：找最近来袭制导弹的 CPA。
 */
public final class InboundMissDistance {

    private InboundMissDistance() {}

    public static MissDistance.Cpa bestAgainstShip(ServerLevel level, long shipId, Vec3 shipPos, Vec3 shipVel) {
        if (level == null || shipId == 0 || shipPos == null) {
            return new MissDistance.Cpa(Double.POSITIVE_INFINITY, -1, false);
        }
        MissDistance.Cpa best = new MissDistance.Cpa(Double.POSITIVE_INFINITY, -1, false);
        for (var entry : ActiveMissileIndex.query(level, shipPos, 600.0)) {
            Entity m = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, entry.id());
            if (m == null || !m.isAlive()) continue;
            long tid = m.getPersistentData().getLong("target_ship");
            if (tid == 0) tid = m.getPersistentData().getLong("ai_target_ship");
            if (tid != shipId) continue;
            if (!AamKind.fromEntity(m).isAam() && !m.getPersistentData().getBoolean("radaraddon_guided")) continue;
            MissDistance.Cpa c = MissDistance.compute(m.position(), m.getDeltaMovement(), shipPos, shipVel);
            if (c.missMeters() < best.missMeters()) best = c;
        }
        return best;
    }

    public static String format(MissDistance.Cpa c) {
        if (c == null || !Double.isFinite(c.missMeters()) || c.missMeters() > 1e6) return "CPA --";
        if (c.timeToCpaSec() < 0) return String.format("CPA %.0fm", c.missMeters());
        return String.format("CPA %.0fm / %.1fs%s",
                c.missMeters(), c.timeToCpaSec(), c.closing() ? "" : " (开)");
    }
}
