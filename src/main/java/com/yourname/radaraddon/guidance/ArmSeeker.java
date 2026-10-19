package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.RadarRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 反辐射自主截获：前向锥内寻找辐射源（优先搜索雷达，排除本舰）。
 * 若本舰正被敌火控照射，优先打照射源。
 */
public final class ArmSeeker {

    /** 自主寻源最大距离（格） */
    public static final double AUTO_RANGE = 4000.0;
    /** 前向半锥角（度） */
    public static final double AUTO_HALF_CONE_DEG = 55.0;
    /** 末端硬锁：进入该距离后不再因关机失锁 */
    public static final double COMMIT_RANGE = 50.0;

    /** 发射瞬间挂架朝向（世界系单位向量），优先于速度作寻源轴 */
    public static final String NBT_SEEK_DX = "radaraddon_arm_seek_dx";
    public static final String NBT_SEEK_DY = "radaraddon_arm_seek_dy";
    public static final String NBT_SEEK_DZ = "radaraddon_arm_seek_dz";
    /** 火控可选：优先打击该舰上的辐射源 */
    public static final String NBT_PREFER_SHIP = "radaraddon_arm_prefer_ship";

    private ArmSeeker() {}

    public static void storeSeekDir(Entity missile, Vec3 dir) {
        if (missile == null || dir == null || dir.lengthSqr() < 1e-10) return;
        Vec3 n = dir.normalize();
        CompoundTag nbt = missile.getPersistentData();
        nbt.putDouble(NBT_SEEK_DX, n.x);
        nbt.putDouble(NBT_SEEK_DY, n.y);
        nbt.putDouble(NBT_SEEK_DZ, n.z);
    }

    public static void storeSeekDir(Entity missile, double dx, double dy, double dz) {
        storeSeekDir(missile, new Vec3(dx, dy, dz));
    }

    /**
     * @return true 已有 ARM 目标或新截获成功
     */
    public static boolean tryAutonomousAcquire(Entity missile) {
        if (missile == null || missile.level().isClientSide()) return false;
        if (!AntiRadiationHelper.isArmCapable(missile)) return false;
        if (AntiRadiationHelper.isArm(missile) && !AntiRadiationHelper.hasLostLock(missile)) {
            return true;
        }
        if (!(missile.level() instanceof ServerLevel sl)) return false;

        BreadMissileVsSafety.rememberLaunchContext(missile);
        long launch = BreadMissileVsSafety.launchShipId(missile);

        Vec3 pos = missile.position();
        Vec3 dir = seekAxis(missile);
        if (dir == null) return false;

        long preferShip = missile.getPersistentData().getLong(NBT_PREFER_SHIP);

        // 1) 优先：火控指定舰上的辐射源（可略放宽锥）
        if (preferShip != 0L && preferShip != launch) {
            BlockPos onShip = pickOnShipInCone(sl, preferShip, pos, dir, 80.0);
            if (onShip != null) return lockEmitter(sl, missile, onShip);
        }

        // 2) 本舰被敌火控照射 → 优先打照射源
        BlockPos prefer = pickIlluminatorInCone(sl, launch, pos, dir, AUTO_HALF_CONE_DEG);
        if (prefer != null) {
            return lockEmitter(sl, missile, prefer);
        }

        // 3) 锥内搜索：55° → 80° → 飞行一段时间后 110°（红石盲射容错）
        double half = AUTO_HALF_CONE_DEG;
        double fadongji = missile.getPersistentData().getDouble("fadongji1");
        if (fadongji >= 40) half = 110.0;
        else if (fadongji >= 16) half = 80.0;

        BlockPos pick = pickBestInCone(sl, launch, pos, dir, half);
        if (pick == null && half < 110.0) {
            pick = pickBestInCone(sl, launch, pos, dir, 110.0);
        }
        return pick != null && lockEmitter(sl, missile, pick);
    }

    @Nullable
    private static Vec3 seekAxis(Entity missile) {
        CompoundTag nbt = missile.getPersistentData();
        if (nbt.contains(NBT_SEEK_DX)) {
            Vec3 d = new Vec3(nbt.getDouble(NBT_SEEK_DX), nbt.getDouble(NBT_SEEK_DY), nbt.getDouble(NBT_SEEK_DZ));
            if (d.lengthSqr() > 1e-10) return d.normalize();
        }
        Vec3 vel = missile.getDeltaMovement();
        if (vel.lengthSqr() > 1e-8) return vel.normalize();
        Vec3 look = missile.getLookAngle();
        if (look.lengthSqr() > 1e-8) return look.normalize();
        return null;
    }

    @Nullable
    private static BlockPos pickBestInCone(ServerLevel sl, long launch, Vec3 pos, Vec3 dir, double halfConeDeg) {
        BlockPos bestSearch = null;
        double bestSearchD = Double.MAX_VALUE;
        BlockPos bestOther = null;
        double bestOtherD = Double.MAX_VALUE;

        double rangeSq = AUTO_RANGE * AUTO_RANGE;
        double cosMin = Math.cos(Math.toRadians(halfConeDeg));

        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(sl).values()) {
            if (e.shipId() != 0L && e.shipId() == launch) continue;
            // A destroyed or silent emitter left in the index is not a target (ARMs kept diving on the wreck of the same radar).
            if (!EmitterWatch.isRadiating(sl, e.pos())) continue;

            Vec3 wp = RadiatingEmitterIndex.worldPos(sl, e.pos());
            Vec3 to = wp.subtract(pos);
            double dSq = to.lengthSqr();
            if (dSq > rangeSq || dSq < 1.0) continue;
            double dist = Math.sqrt(dSq);
            double cos = to.normalize().dot(dir);
            if (cos < cosMin) continue;

            if (e.kind() == RadiatingEmitterKind.SEARCH || e.kind() == RadiatingEmitterKind.JAMMER) {
                if (dist < bestSearchD) {
                    bestSearchD = dist;
                    bestSearch = e.pos();
                }
            } else if (dist < bestOtherD) {
                bestOtherD = dist;
                bestOther = e.pos();
            }
        }
        return bestSearch != null ? bestSearch : bestOther;
    }

    @Nullable
    private static BlockPos pickOnShipInCone(ServerLevel sl, long shipId, Vec3 pos, Vec3 dir, double halfConeDeg) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        double rangeSq = AUTO_RANGE * AUTO_RANGE;
        double cosMin = Math.cos(Math.toRadians(halfConeDeg));
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(sl).values()) {
            if (e.shipId() != shipId) continue;
            if (!EmitterWatch.isRadiating(sl, e.pos())) continue;
            Vec3 wp = RadiatingEmitterIndex.worldPos(sl, e.pos());
            Vec3 to = wp.subtract(pos);
            double dSq = to.lengthSqr();
            if (dSq > rangeSq || dSq < 1.0) continue;
            if (to.normalize().dot(dir) < cosMin) continue;
            double d = Math.sqrt(dSq);
            double score = (e.kind() == RadiatingEmitterKind.SEARCH || e.kind() == RadiatingEmitterKind.JAMMER)
                    ? d : d + 50.0;
            if (score < bestD) {
                bestD = score;
                best = e.pos();
            }
        }
        return best;
    }

    @Nullable
    private static BlockPos pickIlluminatorInCone(ServerLevel sl, long launchShipId, Vec3 pos, Vec3 dir,
                                                 double halfConeDeg) {
        if (launchShipId == 0L) return null;
        var illuminators = RadarRegistry.getIlluminators(sl, launchShipId);
        if (illuminators == null || illuminators.isEmpty()) return null;

        double rangeSq = AUTO_RANGE * AUTO_RANGE;
        double cosMin = Math.cos(Math.toRadians(halfConeDeg));
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos ip : illuminators) {
            if (ip == null) continue;
            RadiatingEmitterEntry ent = RadiatingEmitterIndex.all(sl).get(ip.immutable());
            if (ent == null) {
                if (!EmitterWatch.isRadiating(sl, ip)) continue;
            } else if (ent.shipId() == launchShipId) {
                continue;
            }
            Vec3 wp = RadiatingEmitterIndex.worldPos(sl, ip);
            Vec3 to = wp.subtract(pos);
            double dSq = to.lengthSqr();
            if (dSq > rangeSq || dSq < 1.0) continue;
            if (to.normalize().dot(dir) < cosMin) continue;
            double d = Math.sqrt(dSq);
            if (d < bestD) {
                bestD = d;
                best = ip.immutable();
            }
        }
        return best;
    }

    private static boolean lockEmitter(ServerLevel sl, Entity missile, BlockPos emitter) {
        if (emitter == null) return false;
        long shipId = 0L;
        RadiatingEmitterEntry ent = RadiatingEmitterIndex.all(sl).get(emitter.immutable());
        if (ent != null) shipId = ent.shipId();
        if (shipId == 0L) {
            Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(sl, emitter);
            if (ship != null) shipId = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship);
        }
        if (shipId == 0L) {
            Vec3 wp = RadiatingEmitterIndex.worldPos(sl, emitter);
            shipId = com.yourname.radaraddon.VirtualTargetRegistry.createVirtualTarget(sl, emitter, wp);
        }
        if (BreadMissileVsSafety.isSameAsLaunchShip(missile, shipId)) {
            return false;
        }

        AntiRadiationHelper.tagMissile(missile, emitter);
        missile.getPersistentData().putBoolean("radaraddon_arm_commit", false);
        WeaponLockHit hit = new WeaponLockHit(
                shipId, GuidanceMode.PROPORTIONAL, emitter, false,
                TrackFileSource.AUTONOMOUS, emitter);
        long assigned = WeaponAssignment.assign(sl, missile, hit);
        if (assigned == 0L) {
            missile.getPersistentData().putLong("target_ship", shipId);
            AntiRadiationHelper.tagMissile(missile, emitter);
            GuidanceContractSpec spec = GuidanceContract.fromGuidanceMode(
                    0L, shipId, GuidanceMode.PROPORTIONAL, true, emitter, false);
            GuidanceContract.applyToEntity(missile, spec);
        }
        MissileGuidanceSystem.register(missile, assigned != 0L ? assigned : shipId);
        return true;
    }

    public static double distanceToEmitter(ServerLevel level, Entity missile) {
        BlockPos ep = AntiRadiationHelper.getEmitterBlockPos(missile);
        if (ep == null || level == null) return Double.POSITIVE_INFINITY;
        return missile.position().distanceTo(RadiatingEmitterIndex.worldPos(level, ep));
    }
}
