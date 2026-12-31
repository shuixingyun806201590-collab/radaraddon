package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.sfx.hit.HitSfxCaliber;
import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.sfx.hit.HitSfxRules;
import com.yourname.radaraddon.sfx.hit.HitSfxService;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.WeaponFxGate;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;

import java.util.UUID;

/**
 * 重机炮实弹。穿甲走 CBC 机炮同一套裂纹：铁块韧性 9，累计到 90 才碎，每发 40，两发 80 将穿、第三发必碎。
 * 裂纹每秒回落 3，连射不影响三发。硬度不超过 2 的软块一发直接拆，不比机枪慢。
 * 近炸：进到 3 格不炸；贴到 1 格才炸；若只贴近到 1 格以外又拉开、重新越过 3 格，在拉开时炸。
 */
public final class RcwsShellFlight {

    public static final double SPEED = 4.2;
    private static final int LIFE = 48;
    private static final int AP = 40;
    private static final float SOFT = 2.0F;
    private static final double ARM = 3.0;
    private static final double HARD = 1.0;

    private RcwsShellFlight() {}

    public static boolean launch(ServerLevel level, Vec3 from, Vec3 look, boolean prox, long ownShip, UUID owner) {
        return RcwsRoundService.launch(level, from, look, false, prox, ownShip, owner);
    }

    public static void tick(MinecraftServer server) {
        RcwsRoundService.tick(server);
    }

    static boolean prox(ServerLevel level, RcwsRound round, Vec3 at) {
        RcwsShell shell = view(round);
        boolean boom = proxShell(level, shell, at);
        round.inBand = shell.inBand;
        round.best = shell.best;
        return boom;
    }

    private static RcwsShell view(RcwsRound round) {
        Vec3 pos = new Vec3(round.pos.x(), round.pos.y(), round.pos.z());
        Vec3 vel = new Vec3(round.velMps.x(), round.velMps.y(), round.velMps.z()).scale(1.0 / 20.0);
        RcwsShell shell = new RcwsShell(pos, vel, round.prox, round.ownShip, round.owner);
        shell.inBand = round.inBand;
        shell.best = round.best;
        shell.age = round.age;
        shell.learnShot = round.learnShot;
        return shell;
    }

    static void impact(ServerLevel level, RcwsRound round, WorldShipRayHit hit) {
        impact(level, view(round), hit);
    }

    private static boolean proxShell(ServerLevel level, RcwsShell shell, Vec3 at) {
        double dist = nearest(level, shell, at);
        if (dist <= HARD) {
            burst(level, shell, at);
            return true;
        }
        if (dist <= ARM) {
            shell.inBand = true;
            if (dist < shell.best) shell.best = dist;
            return false;
        }
        if (shell.inBand) {
            burst(level, shell, at);
            return true;
        }
        return false;
    }

    private static double nearest(ServerLevel level, RcwsShell shell, Vec3 at) {
        double best = 99.0;
        double reach = ARM + (shell.vel == null ? 0.0 : shell.vel.length());
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, at, reach + 1.0, Double.NEGATIVE_INFINITY)) {
            if (ship.id() == shell.ownShip) continue;
            AABB box = shipBox(ship);
            if (box == null) continue;
            double dist = Math.sqrt(box.distanceToSqr(at));
            if (dist > reach + 1.0) continue;
            best = Math.min(best, dist);
        }
        AABB scan = new AABB(at, at).inflate(ARM + 0.4);
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, scan, LivingEntity::isAlive)) {
            if (shell.owner != null && shell.owner.equals(living.getUUID())) continue;
            best = Math.min(best, Math.sqrt(living.getBoundingBox().distanceToSqr(at)));
        }
        return best;
    }

    private static void impact(ServerLevel level, RcwsShell shell, WorldShipRayHit hit) {
        Vec3 at = hit.location();
        if (hit.kind() == WorldShipRayKind.SHIP && hit.shipId() > 0L && hit.shipId() != shell.ownShip) {
            boolean aircraft = TaovAllyIff.isAircraft(level, hit.shipId());
            double applied = AiCombatMass.onCiwsHitApplied(level, hit.shipId(), aircraft);
            com.yourname.radaraddon.deadlystrike.DsLearnHits.ship(level, shell.learnShot, hit.shipId(), applied, false);
        }
        BlockPos pos = hit.blockPos() != null ? hit.blockPos() : BlockPos.containing(at);
        if (level.isLoaded(pos)) {
            BlockState state = level.getBlockState(pos);
            if (com.yourname.radaraddon.vehicle.wheel.TrackArmor.isTrack(state)) {
                // TR-4 履带格：武器站机炮弹按机炮穿甲扣履带耐久，不进 CBC 破块
                com.yourname.radaraddon.vehicle.wheel.TrackArmor.hit(level, pos, at,
                        com.yourname.radaraddon.vehicle.wheel.TrackDamage.AUTO_AP, false, shell.vel == null ? null : shell.vel.scale(20.0));
            } else if (com.yourname.radaraddon.vehicle.wheel.WheelArmor.protects(level, pos)) {
                // WD-1 车轮 / 汽车轮胎 / 起落架机轮格：同履带按机炮穿甲扣车轮耐久，不进 CBC 破块
                com.yourname.radaraddon.vehicle.wheel.WheelArmor.hit(level, pos, at,
                        com.yourname.radaraddon.vehicle.wheel.TrackDamage.AUTO_AP, false, shell.vel == null ? null : shell.vel.scale(20.0));
            } else if (!state.isAir() && state.getDestroySpeed(level, pos) >= 0.0F) {
                chip(level, pos, state);
            }
        }
        hurtNear(level, shell, at, 2.4, 8.0F);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 0.55F, 1.35F);
        RcwsFireFx.cannonHit(level, at, false);
    }

    private static void burst(ServerLevel level, RcwsShell shell, Vec3 at) {
        long shipId = 0L;
        boolean aircraft = false;
        double shipDist = 99.0;
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, at, 1.0E6, Double.NEGATIVE_INFINITY)) {
            if (ship.id() == shell.ownShip) continue;
            AABB box = shipBox(ship);
            if (box == null) continue;
            double d = Math.sqrt(box.distanceToSqr(at));
            if (d > ARM + 0.6 || d >= shipDist) continue;
            shipDist = d;
            shipId = ship.id();
            aircraft = TaovAllyIff.isAircraft(level, ship.id());
        }
        if (shipId > 0L && shipDist <= ARM + 0.6
                && !com.yourname.radaraddon.eventplatform.EventPlatform.protectedHull(level,shipId,shell.ownShip,shell.owner)) {
            double applied = AiCombatMass.onCiwsHitApplied(level, shipId, aircraft);
            if (applied > 0) {
                int domain = aircraft ? HitSfxRules.AIRFRAME : HitSfxService.vehicleDomain(level, shipId, HitSfxMaterial.STEEL);
                HitSfxService.armorSound(level, at, domain, HitSfxKind.NONPEN, HitSfxCaliber.MEDIUM);
            }
            com.yourname.radaraddon.deadlystrike.DsLearnHits.ship(level, shell.learnShot, shipId, applied, false);
        }
        hurtNear(level, shell, at, 3.2, 9.0F);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 0.7F, 1.15F);
        RcwsFireFx.cannonHit(level, at, true);
    }

    private static void hurtNear(ServerLevel level, RcwsShell shell, Vec3 at, double radius, float damage) {
        AABB box = new AABB(at, at).inflate(radius);
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            if (shell.owner != null && shell.owner.equals(living.getUUID())) continue;
            double d = Math.sqrt(living.getBoundingBox().distanceToSqr(at));
            if (d > radius) continue;
            float scale = (float) (1.0 - d / radius);
            com.yourname.radaraddon.deadlystrike.DsHurtReceipts.hurtWithShot(shell.learnShot, living,
                    level.damageSources().explosion(null, null), Math.max(2.0F, damage * scale));
        }
    }

    private static AABB shipBox(VsShipCache.CachedShip ship) {
        if (ship == null || ship.pos() == null) return null;
        double hx = ship.dx() * 0.5;
        double hy = ship.dy() * 0.5;
        double hz = ship.dz() * 0.5;
        return new AABB(ship.pos().x - hx, ship.pos().y - hy, ship.pos().z - hz,
                ship.pos().x + hx, ship.pos().y + hy, ship.pos().z + hz);
    }

    /** 铁块三发。CBC 裂纹打满才碎，打不满就留裂纹。弹药库要走 CBC 才会记成穿甲引爆。 */
    private static void chip(ServerLevel level, BlockPos pos, BlockState state) {
        if (StrikeZoneOps.protectsBlocks(level, pos)) return;
        com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(level,pos,AP,true);
    }

    private static ServerLevel levelOf(MinecraftServer server, String key) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().toString().equals(key)) return level;
        }
        return null;
    }
}
