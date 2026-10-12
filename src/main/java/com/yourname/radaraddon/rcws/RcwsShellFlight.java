package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.WeaponFxGate;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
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

import java.util.ArrayList;
import java.util.List;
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
    private static final List<RcwsShell> FLYING = new ArrayList<>();

    private RcwsShellFlight() {}

    public static void launch(ServerLevel level, Vec3 from, Vec3 look, boolean prox, long ownShip, UUID owner) {
        if (level == null || from == null || look == null || look.lengthSqr() < 1.0E-8) return;
        if (Math.abs(from.x) > 8.0E6 || Math.abs(from.z) > 8.0E6) return;
        if (FLYING.size() > 48) FLYING.remove(0);
        Vec3 dir = look.normalize();
        Vec3 pos = from.add(dir.scale(0.45));
        RcwsShell shell = new RcwsShell(pos, dir.scale(SPEED), prox, ownShip, owner);
        shell.levelKey = level.dimension().location().toString();
        FLYING.add(shell);
        RcwsFireFx.cannonMuzzle(level, from, dir);
        level.playSound(null, pos.x, pos.y, pos.z,
                com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds.NEW_AUTOCANNON_FIRE.get(),
                SoundSource.BLOCKS, 2.0F, 1.0F);
    }

    public static void tick(MinecraftServer server) {
        if (server == null || FLYING.isEmpty()) return;
        for (int i = FLYING.size() - 1; i >= 0; i--) {
            RcwsShell shell = FLYING.get(i);
            ServerLevel level = levelOf(server, shell.levelKey);
            if (level == null || !step(level, shell)) {
                FLYING.remove(i);
            }
        }
    }

    private static boolean step(ServerLevel level, RcwsShell shell) {
        shell.age++;
        if (shell.age > LIFE) return false;
        if (Math.abs(shell.pos.x) > 8.0E6 || Math.abs(shell.pos.z) > 8.0E6) return false;
        Vec3 next = shell.pos.add(shell.vel);
        WorldShipRayHit hit = null;
        boolean block = false;
        if (shell.age > 2) {
            hit = WorldShipRayClip.clip(level, shell.pos, next, shell.ownShip);
            block = hit != null && !hit.miss() && hit.location() != null
                    && hit.location().distanceToSqr(shell.pos) <= shell.vel.lengthSqr() + 0.2;
        }
        Vec3 end = block ? hit.location() : next;
        Vec3 body = RcwsGuns.strikeLiving(level, shell.pos, end, null, shell.owner, 8.0F);
        if (body != null) {
            level.playSound(null, body.x, body.y, body.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 0.45F, 1.5F);
            RcwsFireFx.cannonHit(level, body, false);
            return false;
        }
        if (block) {
            impact(level, shell, hit);
            return false;
        }
        if (shell.age > 2 && shell.prox && prox(level, shell, next)) return false;
        shell.pos = next;
        if ((shell.age & 1) == 0) RcwsFireFx.cannonTrail(level, shell.pos);
        return true;
    }

    private static boolean prox(ServerLevel level, RcwsShell shell, Vec3 at) {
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
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, at, 1.0E6, Double.NEGATIVE_INFINITY)) {
            if (ship.id() == shell.ownShip) continue;
            AABB box = shipBox(ship);
            if (box == null) continue;
            double dist = Math.sqrt(box.distanceToSqr(at));
            if (dist > ARM + 1.0) continue;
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
            AiCombatMass.onCiwsHit(level, hit.shipId(), aircraft);
        }
        BlockPos pos = hit.blockPos() != null ? hit.blockPos() : BlockPos.containing(at);
        if (level.isLoaded(pos)) {
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && state.getDestroySpeed(level, pos) >= 0.0F) {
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
        if (shipId > 0L && shipDist <= ARM + 0.6) {
            AiCombatMass.onCiwsHit(level, shipId, aircraft);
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
            living.hurt(level.damageSources().explosion(null, null), Math.max(2.0F, damage * scale));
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
        WeaponFxGate.enterBlockFx();
        try {
            if (state.getDestroySpeed(level, pos) <= SOFT && !state.is(RadarAddonMod.AMMO_MAGAZINE.get())) {
                level.destroyBlock(pos, false);
                return;
            }
            CreateBigCannons.BLOCK_DAMAGE.damageBlock(pos, AP, state, level);
        } catch (Throwable ignored) {
            level.destroyBlock(pos, false);
        } finally {
            WeaponFxGate.leaveBlockFx();
        }
    }

    private static ServerLevel levelOf(MinecraftServer server, String key) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().toString().equals(key)) return level;
        }
        return null;
    }
}
