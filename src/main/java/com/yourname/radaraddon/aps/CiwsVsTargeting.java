package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.sfx.hit.HitSfxCaliber;
import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.sfx.hit.HitSfxRules;
import com.yourname.radaraddon.sfx.hit.HitSfxService;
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
        return stillValid(level, muzzle, ownShipId, aim, engageHostileVs, 0);
    }

    /** IFF-1b: {@code stationIff} is the gun's own block code; a ground gun also gets its area code (StationIff). */
    public static boolean stillValid(ServerLevel level, Vec3 muzzle, long ownShipId, Aim aim,
                                     boolean engageHostileVs, int stationIff) {
        if (aim == null || muzzle == null) return false;
        int ownCode = com.yourname.radaraddon.combat.IncomingMunitionFilter.defenderCode(level, ownShipId, muzzle, stationIff);
        Aim fresh = snapshot(level, muzzle, ownShipId, ownCode, aim.shipId, engageHostileVs, false);
        return fresh != null;
    }

    @Nullable
    public static Aim pick(ServerLevel level, Vec3 muzzle, long ownShipId, long keepId,
                           boolean engageHostileVs) {
        return pick(level, muzzle, ownShipId, keepId, engageHostileVs, 0);
    }

    /** IFF-1b: as above with the gun's own IFF code (ground guns had no IFF test against aircraft at all). */
    @Nullable
    public static Aim pick(ServerLevel level, Vec3 muzzle, long ownShipId, long keepId,
                           boolean engageHostileVs, int stationIff) {
        return pick(level, muzzle, ownShipId, keepId, engageHostileVs, stationIff, false);
    }

    /** As above; {@code engageUnknown} = the ECS switch "近防打未知VS" (CiwsUnknownVsRule) is on for this gun. */
    @Nullable
    public static Aim pick(ServerLevel level, Vec3 muzzle, long ownShipId, long keepId,
                           boolean engageHostileVs, int stationIff, boolean engageUnknown) {
        if (level == null || muzzle == null) return null;
        int ownCode = com.yourname.radaraddon.combat.IncomingMunitionFilter.defenderCode(level, ownShipId, muzzle, stationIff);
        if (keepId != 0L) {
            Aim keep = snapshot(level, muzzle, ownShipId, ownCode, keepId, engageHostileVs, engageUnknown);
            if (keep != null) return keep;
        }
        Aim best = null;
        double bestScore = Double.MAX_VALUE;
        double scanR = CombatRangeConfig.CIWS_AIR_RANGE + 48.0;
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, muzzle, scanR, Double.NEGATIVE_INFINITY)) {
            Aim cand = snapshot(level, muzzle, ownShipId, ownCode, ship, engageHostileVs, engageUnknown);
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

    /**
     * A hull that is not a TAOV AI vehicle: engaged only with the ECS switch on (CiwsUnknownVsRule). Airborne (counts as an
     * aircraft for hit chance) when its centre is at least AIR_CLEARANCE above the loaded terrain under it.
     */
    @Nullable
    private static Aim unknownSnapshot(ServerLevel level, Vec3 muzzle, long ownShipId, int ownCode,
                                       VsShipCache.CachedShip ship, boolean engageUnknown) {
        if (!engageUnknown || ship.pos() == null) return null;
        boolean touches = false;
        boolean ally = false;
        if (ownShipId != 0L) {
            var own = VsShipCache.get(level, ownShipId).orElse(null);
            if (own != null && own.pos() != null) {
                double gap = CiwsUnknownVsRule.ATTACH_GAP;
                touches = Math.abs(own.pos().x - ship.pos().x) <= (own.dx() + ship.dx()) / 2 + gap
                        && Math.abs(own.pos().y - ship.pos().y) <= (own.dy() + ship.dy()) / 2 + gap
                        && Math.abs(own.pos().z - ship.pos().z) <= (own.dz() + ship.dz()) / 2 + gap;
            }
            ally = IffRegistry.isFriend(level, ownShipId, ship.id()) || TaovAllyIff.isSameTeamOrAlly(level, ownShipId, ship.id());
        }
        double extent = Math.max(ship.dx(), Math.max(ship.dy(), ship.dz()));
        if (!CiwsUnknownVsRule.engage(true, false, touches, ownCode, IffRegistry.get(level, ship.id()), ally, extent)) return null;
        Vec3 pos = aimPoint(level, muzzle, ship);
        if (pos == null) return null;
        double hull = Math.max(0.0, muzzle.distanceTo(pos));
        if (hull > CombatRangeConfig.CIWS_AIR_RANGE + 4.0) return null;
        boolean air = airborne(level, ship.pos());
        Vec3 vel = ship.vel() != null ? ship.vel() : Vec3.ZERO;
        return new Aim(ship.id(), pos, vel.scale(1.0 / 20.0), air, hull);
    }

    /** Unknown hull centre this far above the terrain = airborne. */
    static final double AIR_CLEARANCE = 6.0;

    /** A non-TAOV hull counts as airborne when its centre is AIR_CLEARANCE above the loaded terrain (BAL-2 reuses it). */
    public static boolean airborne(ServerLevel level, Vec3 centre) {
        if (level == null || centre == null) return false;
        int gx = net.minecraft.util.Mth.floor(centre.x), gz = net.minecraft.util.Mth.floor(centre.z);
        return level.hasChunk(gx >> 4, gz >> 4)
                && centre.y - level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, gx, gz) >= AIR_CLEARANCE;
    }

    @Nullable
    private static Aim snapshot(ServerLevel level, Vec3 muzzle, long ownShipId, int ownCode, long shipId,
                                boolean engageHostileVs, boolean engageUnknown) {
        if (shipId == 0L) return null;
        return VsShipCache.get(level, shipId)
                .map(s -> snapshot(level, muzzle, ownShipId, ownCode, s, engageHostileVs, engageUnknown))
                .orElse(null);
    }

    @Nullable
    private static Aim snapshot(ServerLevel level, Vec3 muzzle, long ownShipId, int ownCode,
                                VsShipCache.CachedShip ship, boolean engageHostileVs, boolean engageUnknown) {
        if (ship == null || ship.id() <= 0L) return null;
        if (ownShipId != 0L && ship.id() == ownShipId) return null;
        if (!AiCombatMass.isTaovAi(ship.id())) return unknownSnapshot(level, muzzle, ownShipId, ownCode, ship, engageUnknown);
        // PL-014 R6: a player-summoned support aircraft is judged as that player's own aircraft by player CIWS (IFF / team / the
        // unknown-VS switch), not exempted as player-side AI; AI-owned CIWS keep the TAOV path below.
        if (!AiCombatMass.isTaovAi(ownShipId) && com.yourname.radaraddon.radionet.AirSupportHulls.contains(ship.id()))
            return unknownSnapshot(level, muzzle, ownShipId, ownCode, ship, engageUnknown);
        // A player's CIWS (on land or on a ship with no TAOV team) never engages the player side's hired/friendly AI;
        // the team checks below need a registered own team and were skipped entirely off a ship.
        if (!AiCombatMass.isTaovAi(ownShipId) && TaovAllyIff.isPlayerSideAi(level, ship.id())) return null;
        // IFF-1b: same non-zero code = friend, on a hull or on the ground (code 0 never matches).
        if (ownCode != 0 && IffRegistry.get(level, ship.id()) == ownCode) return null;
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
        applyHit(level, null, worldHit, shipId, aircraft);
    }

    /**
     * CV-1: a counted CIWS hit. The aim point is the target's AABB point nearest the muzzle, which on a sparse
     * airframe (wings, booms, an open frame) is empty air; the old 4.4-block walk inward from there often found no
     * block, so a hit on a non-TAOV ship (a player's aircraft, under an AI CIWS) did nothing and left no line. The struck
     * voxel now comes from a ray from the muzzle through the ship's centre (then through the aim point), the old walk
     * stays the last fallback, and a hit that changes nothing is logged.
     */
    public static void applyHit(ServerLevel level, @Nullable Vec3 muzzle, Vec3 worldHit, long shipId, boolean aircraft) {
        applyHit(level,muzzle,worldHit,shipId,aircraft,null);
    }

    public static void applyHit(ServerLevel level, @Nullable Vec3 muzzle, Vec3 worldHit, long shipId, boolean aircraft, @Nullable BlockPos from) {
        if (level == null || shipId <= 0L) return;
        long source=0;
        if(from!=null && com.yourname.radaraddon.eventplatform.EventPlatform.active(level.getServer())){
            var ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,from);
            source=com.yourname.radaraddon.vs2.VsPhysics.shipId(ship);
            if(com.yourname.radaraddon.eventplatform.EventPlatform.protectedHull(level,shipId,source,null))return;
        }
        double debited = AiCombatMass.onCiwsHitApplied(level, shipId, aircraft);
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null || worldHit == null) {
            noDamage(level, shipId, debited, "no_ship", worldHit);
            return;
        }
        BlockPos hull = struckVoxel(level, ship, shipId, muzzle, worldHit);
        String via = hull != null ? "ray" : "walk";
        if (hull == null) hull = findHullBlock(level, ship, worldHit);
        if (hull == null || !level.isLoaded(hull)) {
            noDamage(level, shipId, debited, "no_hull_block", worldHit);
            return;
        }
        BlockState st = level.getBlockState(hull);
        if (com.yourname.radaraddon.munitions.WeaponSolids.passesThrough(st) || st.isAir()) {
            noDamage(level, shipId, debited, "hull_" + via + "_air", worldHit);
            return;
        }
        try {
            int added = aircraft ? com.yourname.radaraddon.combat.CombatRangeConfig.CIWS_AIR_CELL_DAMAGE : 8;
            boolean queued;
            WeaponFxGate.enterBlockFx();
            try {
                queued = com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(level, hull, added, false,source,null);
            } finally {
                WeaponFxGate.leaveBlockFx();
            }
            if (!queued) noDamage(level, shipId, debited, "cell_refused_" + via, worldHit);
            else {
                // A queued contact does not prove the plate was opened.
                int domain = aircraft ? HitSfxRules.AIRFRAME : HitSfxService.vehicleDomain(level, shipId, HitSfxMaterial.STEEL);
                HitSfxService.armorSound(level, Vec3.atCenterOf(hull), domain, HitSfxKind.NONPEN, HitSfxCaliber.MEDIUM);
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

    /** First real hull voxel on the line muzzle -> ship centre (through the hull), else -> aim point, else -> centre +-1.5 y. */
    @Nullable
    static BlockPos struckVoxel(ServerLevel level, Object ship, long shipId, @Nullable Vec3 muzzle, Vec3 aim) {
        if (muzzle == null) return null;
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        double reach = box == null ? 16.0 : Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) + 4.0;
        Vec3 centre = VS2ReflectionHelper.getShipPos(ship);
        // Centre, the aim point, then just above / below the centre (an open frame or a biplane gap has no voxel there).
        Vec3 up = centre == null ? null : centre.add(0, 1.5, 0), down = centre == null ? null : centre.add(0, -1.5, 0);
        for (Vec3 through : new Vec3[] { centre, aim, up, down }) {
            if (through == null) continue;
            Vec3 d = through.subtract(muzzle);
            if (d.lengthSqr() < 1.0e-8) continue;
            Vec3 to = through.add(d.normalize().scale(reach));
            var contact = com.yourname.radaraddon.vs2.ShipAimContact.raycast(level, shipId, muzzle, to);
            if (contact != null && contact.shipyardBlock() != null) return contact.shipyardBlock();
        }
        return null;
    }

    /** A counted hit that took no TAOV HP and broke into no block: one throttled line per reason. */
    private static void noDamage(ServerLevel level, long shipId, double debited, String why, @Nullable Vec3 at) {
        if (debited > 0.0) return; // the TAOV bar took it; the block part is a bonus
        com.yourname.radaraddon.destruction.TerminalDiag.note("ciws:" + why, String.format(java.util.Locale.ROOT,
                "ciws hit applied nothing reason=%s ship=%d taovAi=%s at=%s", why, shipId, AiCombatMass.isTaovAi(shipId),
                at == null ? "null" : String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f", at.x, at.y, at.z)));
    }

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
