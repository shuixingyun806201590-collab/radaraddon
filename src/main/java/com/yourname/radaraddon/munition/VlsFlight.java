package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionFlightBudget;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * 垂发：把单元格油量写到弹体，按油量包线自毁；旧档无油量按满油。
 */
public final class VlsFlight {

    public static final String NBT_FUEL = "radar_vls_fuel";
    public static final String NBT_MAX_FLY = "radar_vls_max_fly";
    public static final String NBT_UP_X = "radar_vls_ux";
    public static final String NBT_UP_Y = "radar_vls_uy";
    public static final String NBT_UP_Z = "radar_vls_uz";
    public static final int AGE_CAP = 24000;
    public static final double TUBE_CLEAR_M = 25.0;
    private static final double LEAVE_ALONG = 6.0;
    private static final double HARD_ALONG = 16.0;
    private static final int UNSTICK_MAX_TICKS = 180;

    private VlsFlight() {}

    /** @return false = 无油，不应发射 */
    public static boolean prepare(Entity missile, LevelAccessor world, BlockPos cell) {
        if (missile == null || world == null || cell == null) return false;
        int pct = MunitionLoad.vlsFuelPct(world, cell);
        if (pct <= 0) return false;
        double maxFly = CombatRangeConfig.vlsFullFly(missile) * (pct / 100.0);
        CompoundTag tag = missile.getPersistentData();
        tag.putInt(NBT_FUEL, pct);
        tag.putDouble(NBT_MAX_FLY, maxFly);
        return true;
    }

    public static double maxFly(Entity e) {
        if (e == null) return CombatRangeConfig.VLS_HE_FLY;
        CompoundTag tag = e.getPersistentData();
        if (tag.contains(NBT_MAX_FLY)) {
            double v = tag.getDouble(NBT_MAX_FLY);
            return v > 0 ? v : CombatRangeConfig.vlsFullFly(e);
        }
        return CombatRangeConfig.vlsFullFly(e);
    }

    public static boolean shouldKill(Entity e) {
        if (e == null) return true;
        MunitionFlightBudget.rememberLaunch(e);
        if (MunitionFlightBudget.overEnvelope(e, maxFly(e))) return true;
        if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(e, 0)) return true;
        return e.getPersistentData().getDouble("fadongji1") >= AGE_CAP;
    }

    /** 包线耗尽：通知火控结算后 discard（不再 3D 斜距提前自杀）。 */
    public static boolean consumeIfSpent(Entity e) {
        if (!shouldKill(e)) return false;
        if (e.level() != null && !e.level().isClientSide()) {
            try {
                com.yourname.radaraddon.FcrStrikeTracker.notifyImpact(e, e.position());
            } catch (Throwable ignored) {
            }
            e.discard();
        }
        return true;
    }

    public static boolean inBoostWindow(Entity e) {
        if (e == null) return false;
        double age = e.getPersistentData().getDouble("fadongji1");
        return age >= 50 && !shouldKill(e);
    }

    public static Vec3 up(Entity e) {
        if (e == null) return new Vec3(0.0, 1.0, 0.0);
        CompoundTag nbt = e.getPersistentData();
        if (!nbt.contains(NBT_UP_X)) return new Vec3(0.0, 1.0, 0.0);
        Vec3 u = new Vec3(nbt.getDouble(NBT_UP_X), nbt.getDouble(NBT_UP_Y), nbt.getDouble(NBT_UP_Z));
        return u.lengthSqr() > 1e-10 ? u.normalize() : new Vec3(0.0, 1.0, 0.0);
    }

    public static void stampUp(Entity e, Vec3 up) {
        if (e == null || up == null) return;
        Vec3 n = up.lengthSqr() > 1e-10 ? up.normalize() : new Vec3(0.0, 1.0, 0.0);
        CompoundTag tag = e.getPersistentData();
        tag.putDouble(NBT_UP_X, n.x);
        tag.putDouble(NBT_UP_Y, n.y);
        tag.putDouble(NBT_UP_Z, n.z);
    }

    /**
     * {@code addFreshEntity} 之后立刻沿 up 传送并发包，避免第一帧生成包还在井里。
     */
    public static void leaveTube(Entity e, RackLaunchSpawn launch) {
        if (e == null || e.level() == null || e.level().isClientSide()) return;
        Vec3 up = launch != null && launch.dir().lengthSqr() > 1e-10
                ? launch.dir().normalize() : up(e);
        stampUp(e, up);
        e.noCulling = true;
        if (e instanceof AbstractArrow arrow) {
            BreadMissileVsSafety.clearInGround(arrow);
            arrow.setNoPhysics(true);
            arrow.setNoGravity(true);
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        }
        BreadMissileVsSafety.markLaunchNoclip(e);
        Vec3 from = launch != null ? launch.pos() : e.position();
        Vec3 dest = from.add(up.scale(LEAVE_ALONG));
        Vec3 cur = e.getDeltaMovement();
        double along = cur.dot(up);
        if (along < 2.2) {
            e.setDeltaMovement(cur.add(up.scale(2.4 - Math.max(0.0, along))));
        }
        forceWorldPos(e, dest);
        MunitionFlightBudget.resetLaunch(e);
        BreadMissileVsSafety.alignLookToFlight(e, true);
    }

    public static void forceWorldPos(Entity e, Vec3 dest) {
        if (e == null || dest == null) return;
        e.setPos(dest.x, dest.y, dest.z);
        BreadMissileVsSafety.snapOldTransform(e);
        e.hasImpulse = true;
        e.hurtMarked = true;
        if (e.level() instanceof ServerLevel sl) {
            sl.getChunkSource().broadcastAndSend(e, new ClientboundTeleportEntityPacket(e));
        }
    }

    /** 出管后被方块/VS 盒卡成几乎不动：teleportTo 顶出去（setPos 会被下一 tick move 吃掉）。 */
    public static void unstickIfStalled(Entity e) {
        if (e == null || e.level() == null || e.level().isClientSide()) return;
        if (e.tickCount > UNSTICK_MAX_TICKS) return;
        var nbt = e.getPersistentData();
        Vec3 spawn = nbt.contains(BreadMissileVsSafety.NBT_SPAWN_X)
                ? new Vec3(nbt.getDouble(BreadMissileVsSafety.NBT_SPAWN_X),
                nbt.getDouble(BreadMissileVsSafety.NBT_SPAWN_Y),
                nbt.getDouble(BreadMissileVsSafety.NBT_SPAWN_Z))
                : e.position();
        double dist = e.position().distanceTo(spawn);
        if (dist >= TUBE_CLEAR_M) return;
        e.noCulling = true;
        Vec3 up = up(e);
        if (e instanceof AbstractArrow arrow) {
            BreadMissileVsSafety.clearInGround(arrow);
            arrow.setNoPhysics(true);
        }
        Vec3 v = e.getDeltaMovement();
        if (v.dot(up) < 1.35) {
            Vec3 side = v.subtract(up.scale(v.dot(up))).scale(0.12);
            v = up.scale(1.65).add(side);
            e.setDeltaMovement(v);
        }
        Vec3 dest;
        if (e.tickCount >= 2 && dist < 6.0) {
            dest = spawn.add(up.scale(HARD_ALONG));
        } else if (e.tickCount <= 2) {
            dest = e.position().add(up.scale(3.25));
        } else {
            dest = e.position().add(v);
        }
        forceWorldPos(e, dest);
        BreadMissileVsSafety.alignLookToFlight(e, false);
    }

    /** 火控离垫子 >32m 时 world.addParticle 到不了客户端。 */
    public static void puffFar(Entity e) {
        if (e == null || !(e.level() instanceof ServerLevel sl)) return;
        Vec3 p = e.position();
        var smoke = com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.NEWSMOKE_4.get();
        var trail = com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_4.get();
        sl.sendParticles(trail, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
        sl.sendParticles(smoke, p.x, p.y, p.z, 2, 0.16, 0.22, 0.16, 0.04);
    }

    public static boolean shouldRenderFar(double distSqr) {
        return distSqr < 384.0 * 384.0;
    }
}
