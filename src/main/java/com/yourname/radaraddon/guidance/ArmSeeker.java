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
 * <p>
 * 10-21 重制：不再是"朝大概方向一扔就精准命中"——
 * 有前置测向（火控/AI 指定舰、本舰被照射）才有大锥远距，盲射只有窄锥近距且不随飞行放宽；
 * 导引头只测得方向（{@link #perceivedAim} 带随距离收敛的测向误差），目标关机后瞄点冻结在最后测得点。
 */
public final class ArmSeeker {

    /** 有前置测向（火控/AI 指定舰、本舰被照射）时的截获距离（格）与前向半锥角（度） */
    public static final double CUED_RANGE = 3000.0;
    public static final double CUED_HALF_CONE_DEG = 30.0;
    /** 盲射（只有挂架朝向）：窄锥近距，不随飞行时间放宽 */
    public static final double BLIND_RANGE = 1200.0;
    public static final double BLIND_HALF_CONE_DEG = 20.0;
    /** 调试锥显示用（客户端 AamConeDebugRenderer） */
    public static final double AUTO_RANGE = CUED_RANGE;
    public static final double AUTO_HALF_CONE_DEG = CUED_HALF_CONE_DEG;
    /** 末端硬锁：进入该距离后不再因关机失锁（瞄点仍是冻结的最后测得点） */
    public static final double COMMIT_RANGE = 25.0;
    public static final double MODERN_COMMIT_RANGE = 72.0;

    public static boolean modern(Entity missile) {
        var round = com.yourname.radaraddon.fleet.FleetRound.of(missile);
        return round != null && round.antiRadiation();
    }

    /** 测向误差（1σ，度）：ERR_NEAR 格内 ERR_NEAR_DEG，ERR_FAR 格外 ERR_FAR_DEG，之间线性；每 ERR_STEP tick 缓慢漂移一次 */
    static final double ERR_FAR_DEG = 1.5, ERR_NEAR_DEG = 0.6, ERR_NEAR = 150.0, ERR_FAR = 1000.0;
    static final int ERR_STEP = 10;
    /** 漂移的记忆系数（新值 = KEEP·旧 + √(1−KEEP²)·N(0,1)，方差保持 1）；单轴最多 ERR_CLAMP σ */
    static final double ERR_KEEP = 0.7, ERR_CLAMP = 2.0;

    static final String NBT_ERR_A = "radaraddon_arm_err_a";
    static final String NBT_ERR_B = "radaraddon_arm_err_b";
    static final String NBT_ERR_T = "radaraddon_arm_err_t";
    /** 最后一次测得（带误差）的辐射源世界坐标；关机后导弹飞向这里 */
    static final String NBT_FIX_X = "radaraddon_arm_fix_x";
    static final String NBT_FIX_Y = "radaraddon_arm_fix_y";
    static final String NBT_FIX_Z = "radaraddon_arm_fix_z";
    public static final String NBT_FROZEN = "radaraddon_arm_frozen";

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
        boolean cued = preferShip != 0L && preferShip != launch;

        // 1) 优先：火控指定舰上的辐射源
        if (cued) {
            BlockPos onShip = pickOnShipInCone(sl, preferShip, pos, dir, CUED_HALF_CONE_DEG);
            if (onShip != null) return lockEmitter(sl, missile, onShip);
        }

        // 2) 本舰被敌火控照射 → 告警已给出方位，按有测向打照射源
        BlockPos prefer = pickIlluminatorInCone(sl, launch, pos, dir, CUED_HALF_CONE_DEG);
        if (prefer != null) {
            return lockEmitter(sl, missile, prefer);
        }

        // 3) 锥内搜索：有测向 30°/3000，盲射 20°/1200，不随飞行时间放宽
        BlockPos pick = cued
                ? pickBestInCone(sl, launch, pos, dir, CUED_RANGE, CUED_HALF_CONE_DEG)
                : pickBestInCone(sl, launch, pos, dir, BLIND_RANGE, BLIND_HALF_CONE_DEG);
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
    private static BlockPos pickBestInCone(ServerLevel sl, long launch, Vec3 pos, Vec3 dir, double range, double halfConeDeg) {
        BlockPos bestSearch = null;
        double bestSearchD = Double.MAX_VALUE;
        BlockPos bestOther = null;
        double bestOtherD = Double.MAX_VALUE;

        double rangeSq = range * range;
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
        double rangeSq = CUED_RANGE * CUED_RANGE;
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

        double rangeSq = CUED_RANGE * CUED_RANGE;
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

    /** 发射前已由飞行员导引头锁定的源：直接锁这个（不走锥内自寻）。 */
    public static boolean lockSpecific(ServerLevel sl, Entity missile, BlockPos emitter) {
        if (sl == null || missile == null || emitter == null || !AntiRadiationHelper.isArmCapable(missile)) return false;
        BreadMissileVsSafety.rememberLaunchContext(missile);
        return lockEmitter(sl, missile, emitter);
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
        if (!EmitterWatch.receiving(sl, emitter) || !bindEmitter(sl, missile, emitter, shipId)) return false;
        // Store the first observation now, including if the emitter switches off before the next tick.
        measuredAim(sl, missile, RadiatingEmitterIndex.worldPos(sl, emitter));
        return true;
    }

    /** Crew receiver handoff, including a silent source's last observation. Never resolve its hidden current position. */
    public static boolean lockMeasured(ServerLevel level, Entity missile, BlockPos emitter, long shipId, Vec3 point, int memoryTicks) {
        if (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level) || missile == null || missile.level() != level || missile.isRemoved()
                || emitter == null || !AntiRadiationHelper.isArmCapable(missile) || point == null || !Double.isFinite(point.lengthSqr())
                || memoryTicks < 0 || memoryTicks > EmitterWatch.memoryLimit(missile)) return false;
        BreadMissileVsSafety.rememberLaunchContext(missile);
        if (shipId == 0L) shipId = com.yourname.radaraddon.VirtualTargetRegistry.createVirtualTarget(level, emitter, point);
        if (!bindEmitter(level, missile, emitter, shipId)) return false;
        measuredAim(level, missile, point);
        missile.getPersistentData().putBoolean(NBT_FROZEN, memoryTicks > 0);
        missile.getPersistentData().putInt("radaraddon_arm_memory", memoryTicks);
        missile.getPersistentData().putLong(EmitterWatch.MEMORY_AT, level.getGameTime());
        return true;
    }

    private static boolean bindEmitter(ServerLevel sl, Entity missile, BlockPos emitter, long shipId) {
        if (BreadMissileVsSafety.isSameAsLaunchShip(missile, shipId)) {
            return false;
        }

        AntiRadiationHelper.tagMissile(missile, emitter);
        var nbt = missile.getPersistentData();
        nbt.putBoolean("radaraddon_arm_commit", false);
        nbt.putInt("radaraddon_arm_memory", 0);
        nbt.putLong(EmitterWatch.MEMORY_AT, sl.getGameTime());
        nbt.remove(EmitterWatch.NBT_REACQ_DUE);
        nbt.remove(EmitterWatch.NBT_REACQ_POS);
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

    /**
     * 导引头看到的辐射源位置。开机时 = 真实位置 + 垂直视线的测向误差（远处约 1.5°，150 格内收敛到约 0.6°，
     * 误差每 {@link #ERR_STEP} tick 缓慢漂移），并记为最后测得点；关机后返回冻结的最后测得点，不再跟随目标移动。
     * 每 tick 只应调用一次（MissileGuidanceSystem 制导段）。
     */
    public static Vec3 perceivedAim(ServerLevel level, Entity missile, BlockPos emitter) {
        CompoundTag nbt = missile.getPersistentData();
        if (!EmitterWatch.receiving(level, emitter)) {
            nbt.putBoolean(NBT_FROZEN, true);
            // No silent-source truth lookup even when restoring an old save without a measured fix.
            return nbt.contains(NBT_FIX_X) ? lastFix(nbt) : missile.position().add(missile.getDeltaMovement().scale(20));
        }
        Vec3 truth = RadiatingEmitterIndex.worldPos(level, emitter);
        return measuredAim(level, missile, truth);
    }

    private static Vec3 measuredAim(ServerLevel level, Entity missile, Vec3 truth) {
        CompoundTag nbt = missile.getPersistentData();
        Vec3 from = missile.position();
        Vec3 los = truth.subtract(from);
        double dist = los.length();
        Vec3 aim = truth;
        if (dist > 1.0) {
            stepError(level, missile, nbt);
            Vec3 n = los.scale(1.0 / dist);
            Vec3 u = n.cross(new Vec3(0, 1, 0));
            if (u.lengthSqr() < 1e-6) u = n.cross(new Vec3(1, 0, 0));
            u = u.normalize();
            Vec3 v = u.cross(n).normalize();
            double lateral = dist * Math.tan(Math.toRadians(errDeg(dist)));
            if (modern(missile)) lateral = modernError(dist);
            aim = truth.add(u.scale(nbt.getDouble(NBT_ERR_A) * lateral)).add(v.scale(nbt.getDouble(NBT_ERR_B) * lateral));
        }
        nbt.putDouble(NBT_FIX_X, aim.x);
        nbt.putDouble(NBT_FIX_Y, aim.y);
        nbt.putDouble(NBT_FIX_Z, aim.z);
        nbt.putBoolean(NBT_FROZEN, false);
        return aim;
    }

    /** 上一 tick {@link #perceivedAim} 判定目标已关机、瞄点已冻结（目标速度不再参与提前量）。 */
    public static boolean frozen(Entity missile) {
        return missile.getPersistentData().getBoolean(NBT_FROZEN);
    }

    /** 最后测得点；从未测得返回 null。 */
    @Nullable
    public static Vec3 lastFix(Entity missile) {
        CompoundTag nbt = missile.getPersistentData();
        return nbt.contains(NBT_FIX_X) ? lastFix(nbt) : null;
    }

    private static Vec3 lastFix(CompoundTag nbt) {
        return new Vec3(nbt.getDouble(NBT_FIX_X), nbt.getDouble(NBT_FIX_Y), nbt.getDouble(NBT_FIX_Z));
    }

    /** RMS per perpendicular axis. Two axes at the existing 2σ clamp remain inside the 6-block fuse. */
    static double modernError(double blocks) {
        return Math.min(1.8, blocks * .004);
    }

    static double errDeg(double dist) {
        double t = Math.max(0.0, Math.min(1.0, (dist - ERR_NEAR) / (ERR_FAR - ERR_NEAR)));
        return ERR_NEAR_DEG + (ERR_FAR_DEG - ERR_NEAR_DEG) * t;
    }

    private static void stepError(ServerLevel level, Entity missile, CompoundTag nbt) {
        long now = level.getGameTime();
        boolean fresh = !nbt.contains(NBT_ERR_T);
        if (!fresh && now - nbt.getLong(NBT_ERR_T) < ERR_STEP) return;
        var r = level.getRandom();
        double keep = fresh ? 0.0 : ERR_KEEP;
        double mix = Math.sqrt(1.0 - keep * keep);
        nbt.putDouble(NBT_ERR_A, clampErr(keep * nbt.getDouble(NBT_ERR_A) + mix * r.nextGaussian()));
        nbt.putDouble(NBT_ERR_B, clampErr(keep * nbt.getDouble(NBT_ERR_B) + mix * r.nextGaussian()));
        nbt.putLong(NBT_ERR_T, now);
    }

    private static double clampErr(double v) {
        return Math.max(-ERR_CLAMP, Math.min(ERR_CLAMP, v));
    }

    public static double distanceToEmitter(ServerLevel level, Entity missile) {
        BlockPos ep = AntiRadiationHelper.getEmitterBlockPos(missile);
        if (ep == null || level == null) return Double.POSITIVE_INFINITY;
        return missile.position().distanceTo(RadiatingEmitterIndex.worldPos(level, ep));
    }
}
