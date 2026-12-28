package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** One shooter reference per scan. A ground station must not use zero as a hull/team ID. */
public record TargetIff(long hull, int code) {
    public static TargetIff at(ServerLevel level, Vec3 origin) {
        Object ship = VsPhysics.shipAt(level, BlockPos.containing(origin));
        return at(level, ship == null ? 0 : VsPhysics.shipId(ship), origin);
    }

    public static TargetIff at(ServerLevel level, long hull, Vec3 origin) {
        return new TargetIff(hull, IncomingMunitionFilter.defenderCode(level, hull, origin, 0));
    }

    public boolean friendly(ServerLevel level, long target) {
        if (target == 0) return false;
        if (target == hull) return true;
        if (hull != 0 && (IffRegistry.isFriend(level, hull, target)
                || TaovAllyIff.isSameTeamOrAlly(level, hull, target))) return true;
        return code > 0 && MunitionIffRule.sameCode(code, IffRegistry.get(level, target));
    }

    /** Check launcher -> target as well as the stamp. A team alliance may be directional. */
    public static boolean friendlyLaunch(ServerLevel level, Entity missile, long target) {
        if (target == 0) return false;
        long origin = IncomingMunitionFilter.resolveLaunchShip(level, missile);
        if (origin == 0) origin = LaunchIdentity.hostShip(missile);
        if (origin == 0) origin = LaunchIdentity.fromShip(missile);
        int stamp = LaunchIdentity.stampCode(missile);
        if (new TargetIff(origin, stamp).friendly(level, target)) return true;
        if (origin != 0 || stamp != 0) return false;
        int targetCode = IffRegistry.get(level, target);
        return targetCode != 0 && MunitionIffRule.friendly(LaunchIdentity.facts(level, target, targetCode, missile));
    }
}
