package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.deadlystrike.DsContactKind;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.combat.TargetIff;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

import javax.annotation.Nullable;

/**
 * AI 近防炮目标：玩家飞机 + 玩家导弹。顶层类，禁止内部 record。
 */
public final class AiCiwsTargeting {

    private AiCiwsTargeting() {}

    public static boolean isRealPlayer(@Nullable Entity e) {
        if (!(e instanceof Player p) || e instanceof FakePlayer) return false;
        String cn = e.getClass().getName();
        return !cn.contains("FakePlayer") && !cn.contains("AiBound");
    }

    public static boolean isPlayerMissile(ServerLevel level, long ownShipId, Vec3 muzzle, Entity e) {
        if (e == null || !e.isAlive() || level == null) return false;
        if (e.getPersistentData().getBoolean("ai_controlled")) return false;
        if (!ApsInterceptorGuidance.isValidThreat(e)) return false;
        if (IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, muzzle, e)) return false;
        long launch = IncomingMunitionFilter.resolveLaunchShip(level, e);
        if (launch != 0L && launch == ownShipId) return false;
        if (launch != 0L && AiCombatMass.isTaovAi(launch)) return false;
        if (e instanceof Projectile proj) {
            Entity owner = proj.getOwner();
            if (isRealPlayer(owner)) return true;
            if (owner != null && AiCombatMass.isTaovAi(launch)) return false;
        }
        if (launch != 0L && !AiCombatMass.isTaovAi(launch)) return true;
        return isRealPlayer(e.getControllingPassenger());
    }

    @Nullable
    public static CiwsVsTargeting.Aim pickAircraft(ServerLevel level, Vec3 muzzle, long ownShipId, long keepId) {
        if (level == null || muzzle == null) return null;
        TargetIff station = TargetIff.at(level, ownShipId, muzzle);
        if (keepId != 0L) {
            CiwsVsTargeting.Aim keep = snapshotAir(level, muzzle, station, keepId);
            if (keep != null) return keep;
        }
        CiwsVsTargeting.Aim best = null;
        double bestScore = Double.MAX_VALUE;
        double scanR = CombatRangeConfig.CIWS_AIR_RANGE + 48.0;
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, muzzle, scanR, Double.NEGATIVE_INFINITY)) {
            CiwsVsTargeting.Aim cand = snapshotAir(level, muzzle, station, ship);
            if (cand == null) continue;
            Vec3 toMuzzle = muzzle.subtract(cand.pos());
            double closing = 0.0;
            if (cand.velTick().lengthSqr() > 1.0e-8 && toMuzzle.lengthSqr() > 1.0e-8) {
                closing = cand.velTick().normalize().dot(toMuzzle.normalize());
            }
            double score = cand.dist() - closing * 40.0;
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }
        return best;
    }

    @Nullable
    private static CiwsVsTargeting.Aim snapshotAir(ServerLevel level, Vec3 muzzle, TargetIff station, long shipId) {
        if (shipId == 0L) return null;
        return VsShipCache.get(level, shipId)
                .map(s -> snapshotAir(level, muzzle, station, s))
                .orElse(null);
    }

    @Nullable
    private static CiwsVsTargeting.Aim snapshotAir(ServerLevel level, Vec3 muzzle, TargetIff station,
                                                   VsShipCache.CachedShip ship) {
        if (ship == null || ship.id() <= 0L) return null;
        if (station.friendly(level, ship.id())) return null;
        if (AiCombatMass.isTaovAi(ship.id())) return null;
        Object raw = VS2ReflectionHelper.getLoadedShipById(level, ship.id());
        if (raw == null) raw = VS2ReflectionHelper.getShipById(level, ship.id());
        if (raw == null) return null;
        int kind = DsContactKind.of(level, station.hull(), ship.id(), raw, ship.pos(), 48.0);
        String slug = VS2ReflectionHelper.getShipSlug(raw);
        boolean air = DsContactKind.air(kind)
                || TaovAllyIff.isAircraft(level, ship.id())
                || looksAirName(slug);
        Vec3 pos = ship.pos();
        AABB box = VS2ReflectionHelper.getShipAABB(raw);
        if (!air && pos != null && pos.y > 85.0) air = true;
        if (!air && pos != null && pos.y > 70.0 && hasRealPlayerAboard(level, ship.id())) {
            double longest = 0.0;
            if (box != null) {
                longest = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
            }
            if (longest < 48.0) air = true;
        }
        if (!air) return null;
        Vec3 aim = CiwsVsTargeting.closestOnAabb(
                box != null ? box : new AABB(pos, pos).inflate(2.0),
                muzzle);
        if (aim == null) aim = pos;
        if (aim == null) return null;
        double hull = Math.max(0.0, muzzle.distanceTo(aim));
        if (hull > CombatRangeConfig.CIWS_AIR_RANGE + 4.0) return null;
        Vec3 vel = ship.vel() != null ? ship.vel() : Vec3.ZERO;
        return new CiwsVsTargeting.Aim(ship.id(), aim, vel.scale(1.0 / 20.0), true, hull);
    }

    private static boolean hasRealPlayerAboard(ServerLevel level, long shipId) {
        if (level == null || shipId == 0L) return false;
        for (var p : level.players()) {
            if (!isRealPlayer(p)) continue;
            Object s = VS2ReflectionHelper.getShipManagingPos(level, p.blockPosition());
            long id = s == null ? 0L : VS2ReflectionHelper.getShipId(s);
            if (id == shipId) return true;
        }
        return false;
    }

    private static boolean looksAirName(String slug) {
        if (slug == null || slug.isEmpty()) return false;
        String t = slug.toLowerCase();
        return t.contains("plane") || t.contains("aircraft") || t.contains("fighter")
                || t.contains("heli") || t.contains("bomber") || t.contains("jet")
                || t.contains("noxes") || t.contains("rseji");
    }
}
