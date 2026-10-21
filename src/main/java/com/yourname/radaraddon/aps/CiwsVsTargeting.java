package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.WeaponFxGate;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;

import javax.annotation.Nullable;

/**
 * 近防炮对 TAOV AI 飞机（常开，125 格）与可选敌队 VS 舰体的扫描 / 命中。
 */
public final class CiwsVsTargeting {

    private CiwsVsTargeting() {}

    public record Aim(long shipId, Vec3 pos, Vec3 velTick, boolean aircraft, double dist) {}

    public static boolean stillValid(ServerLevel level, Vec3 muzzle, long ownShipId, Aim aim,
                                     boolean engageHostileVs) {
        if (aim == null || muzzle == null) return false;
        Aim fresh = snapshot(level, muzzle, ownShipId, aim.shipId, engageHostileVs);
        return fresh != null;
    }

    @Nullable
    public static Aim pick(ServerLevel level, Vec3 muzzle, long ownShipId, long keepId,
                           boolean engageHostileVs) {
        if (level == null || muzzle == null) return null;
        if (keepId != 0L) {
            Aim keep = snapshot(level, muzzle, ownShipId, keepId, engageHostileVs);
            if (keep != null) return keep;
        }
        Aim best = null;
        double bestScore = Double.MAX_VALUE;
        double scanR = CombatRangeConfig.CIWS_AIR_RANGE + 48.0;
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, muzzle, scanR, Double.NEGATIVE_INFINITY)) {
            Aim cand = snapshot(level, muzzle, ownShipId, ship, engageHostileVs);
            if (cand == null) continue;
            Vec3 toMuzzle = muzzle.subtract(cand.pos);
            double closing = 0.0;
            if (cand.velTick.lengthSqr() > 1.0e-8 && toMuzzle.lengthSqr() > 1.0e-8) {
                closing = cand.velTick.normalize().dot(toMuzzle.normalize());
            }
            double score = cand.dist - closing * 40.0;
            if (cand.aircraft) score -= 80.0;
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }
        return best;
    }

    @Nullable
    private static Aim snapshot(ServerLevel level, Vec3 muzzle, long ownShipId, long shipId,
                                boolean engageHostileVs) {
        if (shipId == 0L) return null;
        return VsShipCache.get(level, shipId)
                .map(s -> snapshot(level, muzzle, ownShipId, s, engageHostileVs))
                .orElse(null);
    }

    @Nullable
    private static Aim snapshot(ServerLevel level, Vec3 muzzle, long ownShipId,
                                VsShipCache.CachedShip ship, boolean engageHostileVs) {
        if (ship == null || ship.id() <= 0L) return null;
        if (ownShipId != 0L && ship.id() == ownShipId) return null;
        if (!AiCombatMass.isTaovAi(ship.id())) return null;
        // A player's CIWS (on land or on a ship with no TAOV team) never engages the player side's hired/friendly AI;
        // the team checks below need a registered own team and were skipped entirely off a ship.
        if (!AiCombatMass.isTaovAi(ownShipId) && TaovAllyIff.isPlayerSideAi(level, ship.id())) return null;
        if (ownShipId != 0L) {
            if (IffRegistry.isFriend(level, ownShipId, ship.id())) return null;
            if (TaovAllyIff.isSameTeamOrAlly(level, ownShipId, ship.id())) return null;
        }
        boolean air = TaovAllyIff.isAircraft(level, ship.id());
        if (!air && !engageHostileVs) return null;
        Vec3 pos = aimPoint(level, muzzle, ship);
        if (pos == null) return null;
        double hull = Math.max(0.0, muzzle.distanceTo(pos));
        if (hull > CombatRangeConfig.CIWS_AIR_RANGE + 4.0) return null;
        Vec3 vel = ship.vel() != null ? ship.vel() : Vec3.ZERO;
        return new Aim(ship.id(), pos, vel.scale(1.0 / 20.0), air, hull);
    }

    @Nullable
    private static Vec3 aimPoint(ServerLevel level, Vec3 muzzle, VsShipCache.CachedShip ship) {
        Object raw = VS2ReflectionHelper.getLoadedShipById(level, ship.id());
        if (raw == null) raw = VS2ReflectionHelper.getShipById(level, ship.id());
        AABB box = raw != null ? VS2ReflectionHelper.getShipAABB(raw) : null;
        if (box != null) {
            return closestOnAabb(box, muzzle);
        }
        return ship.pos();
    }

    public static Vec3 closestOnAabb(AABB box, Vec3 p) {
        return new Vec3(
                Mth.clamp(p.x, box.minX, box.maxX),
                Mth.clamp(p.y, box.minY, box.maxY),
                Mth.clamp(p.z, box.minZ, box.maxZ));
    }

    public static boolean clearLos(ServerLevel level, Vec3 from, Vec3 hull, long ownShipId, long targetId) {
        if (from == null || hull == null) return false;
        WorldShipRayHit hit = WorldShipRayClip.clip(level, from, hull, ownShipId);
        if (hit == null || hit.miss()) return true;
        if (hit.kind() == WorldShipRayKind.SHIP) {
            return hit.shipId() == targetId;
        }
        return hit.location().distanceToSqr(hull) < 36.0;
    }

    public static void applyHit(ServerLevel level, Vec3 worldHit, long shipId, boolean aircraft) {
        if (level == null || shipId <= 0L) return;
        AiCombatMass.onCiwsHit(level, shipId, aircraft);
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null || worldHit == null) return;
        BlockPos hull = findHullBlock(level, ship, worldHit);
        if (hull == null || !level.isLoaded(hull)) return;
        BlockState st = level.getBlockState(hull);
        if (com.yourname.radaraddon.munitions.WeaponSolids.passesThrough(st)) return;
        try {
            int added = aircraft ? 12 : 8;
            WeaponFxGate.enterBlockFx();
            try {
                com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(level, hull, added, false);
            } finally {
                WeaponFxGate.leaveBlockFx();
            }
        } catch (Throwable t) {
            long now = System.currentTimeMillis();
            if (now >= nextHitFailLogMs) {
                nextHitFailLogMs = now + 10_000L;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.error(
                        "CIWS hull damage could not be queued at {} on ship {}; further failures muted 10s", hull, shipId, t);
            }
        }
    }

    private static long nextHitFailLogMs;

    @Nullable
    private static BlockPos findHullBlock(ServerLevel level, Object ship, Vec3 worldHit) {
        Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, worldHit.x, worldHit.y, worldHit.z);
        if (yard == null) return null;
        Vec3 comW = VS2ReflectionHelper.getShipPos(ship);
        Vec3 inward = new Vec3(0, 1, 0);
        if (comW != null) {
            Vec3 yardCom = VS2ReflectionHelper.worldPosToShipyard(ship, comW.x, comW.y, comW.z);
            if (yardCom != null && yardCom.distanceToSqr(yard) > 1.0e-4) {
                inward = yardCom.subtract(yard).normalize();
            }
        }
        for (int i = 0; i < 8; i++) {
            BlockPos p = BlockPos.containing(yard.add(inward.scale(i * 0.55)));
            if (!level.isLoaded(p)) continue;
            BlockState st = level.getBlockState(p);
            if (com.yourname.radaraddon.munitions.WeaponSolids.passesThrough(st)) continue;
            float h = st.getDestroySpeed(level, p);
            if (h < 0f) continue;
            return p;
        }
        BlockPos fallback = BlockPos.containing(yard);
        return level.isLoaded(fallback) ? fallback : null;
    }
}
