package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.network.SiegeFxPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Cosmetics use the combat ray after it has been clipped. No extra block or entity trace. */
public final class SoldierFx {
    private SoldierFx() {}

    public static void shot(ServerLevel l, Vec3 from, Vec3 dir, Vec3 at, boolean hit) {
        shot(l, from, dir, at, hit ? SoldierShot.BODY : SoldierShot.MISS, false, false);
    }

    static void shot(ServerLevel l, Vec3 from, Vec3 dir, Vec3 at, int met, boolean machineGun, boolean musket) {
        if (l == null || from == null || dir == null || dir.lengthSqr() < 1e-8) return;
        int detail = machineGun ? SiegeFxPacket.MG : 0;
        if (musket) detail |= SiegeFxPacket.DELEGATED;
        else if (met == SoldierShot.HULL || met == SoldierShot.BLOCK) detail |= SiegeFxPacket.WALL;
        else if (met == SoldierShot.BODY) detail |= SiegeFxPacket.HIT;
        SiegeAtmosphere.shot(l, from, at == null ? from.add(dir) : at, detail);
    }
}
