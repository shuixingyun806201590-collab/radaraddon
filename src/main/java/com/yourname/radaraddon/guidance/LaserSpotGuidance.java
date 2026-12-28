package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.fleet.FleetCruisemissileEntity;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.bread.entity.Laserpoint4Entity;
import com.yourname.radaraddon.client.AgentDebugLog;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 非光电弹（面包激光弹/炸弹/火箭）的激光线控 + 弹头手动瞄准（MITL）。
 * EO-R1：吊舱发射的弹在生成瞬间绑定"照射源 UUID + 编码 + 协同组"，飞行中只认这一个源
 * （{@link com.yourname.radaraddon.eo.OpticalLaserSources}），不再读吊舱方块、不再搜附近光斑实体。
 */
public final class LaserSpotGuidance {

    /** 照射源 UUID（吊舱/僚机站的 EO 激光源）。旧档里存的是已废弃的光斑实体 UUID，查不到即视为无照射。 */
    public static final String NBT_SPOT = "radaraddon_lgb_spot";
    public static final String NBT_LASER_CODE = "radaraddon_laser_code";
    public static final String NBT_LASER_GROUP = "radaraddon_laser_group";
    public static final String NBT_FROM_POD = "radaraddon_from_laser_pod";
    public static final String NBT_POD_POS = "radaraddon_pod_pos";
    public static final String NBT_MANUAL = "radaraddon_manual_aim";
    public static final String NBT_MANUAL_DX = "radaraddon_manual_dx";
    public static final String NBT_MANUAL_DY = "radaraddon_manual_dy";
    public static final String NBT_MANUAL_DZ = "radaraddon_manual_dz";

    /** VS 会拒过大 AABB；先例 MITL inflate 2048。 */
    private static final double SPOT_SEARCH = 384.0;

    private static boolean pendingBind;
    @Nullable
    private static UUID pendingSpot;
    private static int pendingCode, pendingGroup;
    @Nullable
    private static BlockPos pendingPod;
    @Nullable
    private static Entity lastBound;

    private LaserSpotGuidance() {}

    /**
     * 吊舱 {@code fire()} 窗口：{@code addFreshEntity} 当下打标，避免 Join 偷锁 / AABB 找不到弹。
     */
    public static void beginBind(@Nullable UUID laserSource, int code, int group, @Nullable BlockPos podPos) {
        pendingSpot = laserSource;
        pendingCode = code;
        pendingGroup = group;
        pendingPod = podPos;
        pendingBind = podPos != null && laserSource != null;
        lastBound = null;
    }

    public static void endBind() {
        pendingBind = false;
        pendingSpot = null;
        pendingPod = null;
    }

    /** 本次绑定窗口里被打标的弹（只在窗口结束前后同一 tick 有意义）。 */
    @Nullable
    public static Entity lastBound() {
        return lastBound;
    }

    public static void onSpawned(@Nullable Entity e) {
        if (!pendingBind || e == null) return;
        if (!BreadMissileVsSafety.isRadaraddonEntity(e)) return;
        if (BreadMissileVsSafety.rejectsFireControlLock(e)) return;
        if (e instanceof Laserpoint4Entity) return;
        String n = e.getClass().getSimpleName().toLowerCase();
        if (!(n.contains("tanshe") || n.contains("missile") || n.contains("bomb")
                || n.contains("jdam") || n.contains("glide") || n.contains("rocket")
                || n.contains("agm") || n.contains("cruise"))) {
            return;
        }
        tagFromPod(e, pendingSpot, pendingCode, pendingGroup, pendingPod);
        lastBound = e;
    }

    public static void tagFromPod(Entity munition, UUID laserSource, int code, int group, BlockPos podPos) {
        if (munition == null || laserSource == null) return;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(munition)) return;
        CompoundTag tag = munition.getPersistentData();
        tag.putUUID(NBT_SPOT, laserSource);
        tag.putInt(NBT_LASER_CODE, code);
        tag.putInt(NBT_LASER_GROUP, group);
        tag.putBoolean(NBT_FROM_POD, true);
        if (podPos != null) {
            tag.putIntArray(NBT_POD_POS, new int[]{podPos.getX(), podPos.getY(), podPos.getZ()});
        }
        // 挂架 BE 常残留 GPS；激光线控期间必须清掉，否则 trail 先走坐标模式。
        clearGps(tag);
        tag.remove("target_ship");
        tag.remove("ai_target_ship");
    }

    /**
     * 面包原生激光指示器（手持道具生成的 laserpoint_4 实体）。吊舱发射的弹只认自己的照射源，绝不改追附近别的光斑。
     */
    @Nullable
    public static Entity resolvePreferredSpot(LevelAccessor world, double x, double y, double z, Entity munition) {
        if (world == null || munition == null) return null;
        if (munition.getPersistentData().getBoolean(NBT_FROM_POD)) return null;
        List<Laserpoint4Entity> list = world.getEntitiesOfClass(Laserpoint4Entity.class,
                new AABB(x, y, z, x, y, z).inflate(SPOT_SEARCH), e -> true);
        if (list.isEmpty()) return null;
        return list.stream()
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(x, y, z)))
                .findFirst()
                .orElse(null);
    }

    /** 手动瞄准优先于光斑。 */
    @Nullable
    public static Vec3 resolveSteerPoint(LevelAccessor world, Entity munition) {
        if (munition == null) return null;
        CompoundTag tag = munition.getPersistentData();
        if (tag.getBoolean(NBT_MANUAL)) {
            Vec3 dir = new Vec3(
                    tag.getDouble(NBT_MANUAL_DX),
                    tag.getDouble(NBT_MANUAL_DY),
                    tag.getDouble(NBT_MANUAL_DZ));
            if (dir.lengthSqr() > 1.0e-6) {
                Vec3 far = munition.position().add(dir.normalize().scale(120.0));
                return clipLos(world, munition, far);
            }
        }
        return resolveLaserPoint(world, munition);
    }

    /**
     * 吊舱瞄准点优先（不依赖光斑生物存活），再搜 {@code laserpoint_4}。
     * 联合照射：P1 单兵 &gt; P2 本舰吊舱 &gt; P3。
     */
    @Nullable
    public static Vec3 resolveLaserPoint(LevelAccessor world, Entity munition) {
        if (munition == null) return null;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(munition)) return null;
        boolean far = isFarLaserRocket(munition);
        if (munition.getPersistentData().getBoolean(NBT_FROM_POD)) {
            Vec3 exact = podSourcePoint(world, munition);
            return exact == null ? null : laserHit(world, munition, exact, munition.getPersistentData().getUUID(NBT_SPOT));
        }
        if (isLaserCapable(munition)) {
            LaserIlluminationSnap illum = LaserIlluminationIndex.pick(world, munition, far);
            if (illum != null && illum.aim != null) return laserHit(world, munition, illum.aim, illum.stationId);
        }
        return null;
    }

    /**
     * 吊舱发射弹的唯一照射源：绑定时的源 UUID + 编码 + 协同组，过期/换码/关照射即为无照射（不替换成别的照射器）。
     * 远程激光火箭离光斑和照射器都超过 {@link com.yourname.radaraddon.eo.OpticalTuning#FAR_LASER_RECEIVE} 收不到。
     */
    @Nullable
    public static Vec3 podSourcePoint(LevelAccessor world, Entity munition) {
        if (!(world instanceof ServerLevel sl) || munition == null) return null;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return null;
        CompoundTag tag = munition.getPersistentData();
        if (!tag.hasUUID(NBT_SPOT)) return null;
        int code = LaserIlluminationIndex.laserCode(tag), group = LaserIlluminationIndex.laserGroup(tag);
        com.yourname.radaraddon.eo.OpticalLaserSpot spot = com.yourname.radaraddon.eo.OpticalLaserSources.get(sl, tag.getUUID(NBT_SPOT), code);
        if (spot == null || !com.yourname.radaraddon.eo.OpticalLaserSources.matches(spot, code, group)) return null;
        if (isFarLaserRocket(munition)) {
            double gate = com.yourname.radaraddon.eo.OpticalTuning.FAR_LASER_RECEIVE;
            if (spot.point().distanceToSqr(munition.position()) > gate * gate && spot.origin().distanceToSqr(munition.position()) > gate * gate) return null;
        }
        return spot.point();
    }

    public static boolean isFarLaserRocket(Entity e) {
        if (e == null) return false;
        return e.getClass().getSimpleName().toLowerCase().contains("farrocketlaser");
    }

    public static boolean isLaserCapable(Entity e) {
        if (e == null) return false;
        if (e instanceof FleetCruisemissileEntity f && f.round() == FleetRound.VIKHR) return true;
        if (e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity om) {
            return com.yourname.radaraddon.ordnance.OrdinanceGuidance.guideOf(om)
                    == com.yourname.radaraddon.ordnance.OrdinanceKind.GUIDE_LASER;
        }
        if (e.getPersistentData().getBoolean(NBT_FROM_POD)) return true;
        if (e instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombEntity h) return h.kind().guided; // GBU-57 only; FABs fall free
        String n = e.getClass().getSimpleName().toLowerCase();
        if (n.contains("groundmissile") || n.contains("cruise") || n.contains("agm")) return false;
        return n.contains("farrocketlaser") || n.equals("missiletansheentity")
                || n.contains("jdam") || n.contains("earthpenetrator") || n.contains("glidebomb")
                || n.contains("mortarlaser") || n.contains("antitankmissile");
    }

    public static void applyIllum(Entity munition, Vec3 aim) {
        if (munition == null || aim == null) return;
        CompoundTag tag = munition.getPersistentData();
        tag.putBoolean(LaserPointerOps.NBT_WIRED, true);
        tag.putDouble(LaserPointerOps.NBT_AIM_X, aim.x);
        tag.putDouble(LaserPointerOps.NBT_AIM_Y, aim.y);
        tag.putDouble(LaserPointerOps.NBT_AIM_Z, aim.z);
        if (munition.level() instanceof ServerLevel sl) {
            LaserIlluminationIndex.markWired(sl, munition.getUUID(), true);
        }
    }

    public static void clearIllum(Entity munition) {
        if (munition == null) return;
        munition.getPersistentData().remove(LaserPointerOps.NBT_WIRED);
        if (munition.level() instanceof ServerLevel sl) {
            LaserIlluminationIndex.markWired(sl, munition.getUUID(), false);
        }
    }

    /**
     * @return true 若本 tick 已由 MITL（手动或吊舱线控光斑）改舵，调用方应跳过其它寻的。
     */
    public static boolean tryMitlGuide(LevelAccessor world, Entity munition, double speedScale, double turnCap) {
        if (munition == null) return false;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.guide(munition)) return true;
        return tryMitlAfterOptical(world, munition, speedScale, turnCap);
    }

    /** Caller already checked optical ownership for this entity in this tick. */
    public static boolean tryMitlAfterOptical(LevelAccessor world, Entity munition, double speedScale, double turnCap) {
        CompoundTag tag = munition.getPersistentData();
        boolean fromPod = tag.getBoolean(NBT_FROM_POD);

        if (tag.getBoolean(NBT_MANUAL)) {
            Vec3 dir = new Vec3(
                    tag.getDouble(NBT_MANUAL_DX),
                    tag.getDouble(NBT_MANUAL_DY),
                    tag.getDouble(NBT_MANUAL_DZ));
            if (dir.lengthSqr() <= 1.0e-6) return true;
            double cap = mitlTurnCap(munition, turnCap);
            steerTowardDirection(munition, dir, speedScale, cap);
            return true;
        }

        if (fromPod || isLaserCapable(munition)) {
            boolean far = isFarLaserRocket(munition);
            // Pod-fired rounds: exact bound source only. Others: joint illumination pick (code + group for EO pods).
            LaserIlluminationSnap illum = fromPod ? null : LaserIlluminationIndex.pick(world, munition, far);
            Vec3 laser = fromPod ? resolveLaserPoint(world, munition)
                    : illum != null && illum.aim != null ? laserHit(world, munition, illum.aim, illum.stationId) : null;
            if (laser != null) {
                if (illum != null) applyIllum(munition, laser);
                // Only the legacy bomb blend consumes this divisor. Missiles use their flight profiles.
                double wireCap = isCruiseMunition(munition) ? mitlTurnCap(munition, turnCap) : 4.0;
                if (isBomb(munition)) steerTowardDirection(munition, laser.subtract(munition.position()), speedScale, wireCap);
                else BreadPnSteer.toward(munition, laser, false, speedScale, false, 0.0, true);
                return true;
            }
            if (!fromPod) clearIllum(munition);
        }

        return false;
    }

    public static void clearGps(CompoundTag tag) {
        tag.remove("坐标模式");
        tag.remove("radaraddon_gps_only");
    }

    private static Vec3 laserHit(LevelAccessor world, Entity munition, Vec3 point, UUID source) {
        Vec3 hit = clipLos(world, munition, point);
        if (hit == null || !Double.isFinite(hit.lengthSqr())) return null;
        if (source != null && world instanceof ServerLevel sl) {
            int code = LaserIlluminationIndex.laserCode(munition.getPersistentData());
            var spot = com.yourname.radaraddon.eo.OpticalLaserSources.get(sl, source, code);
            // Legacy steering clips to the first obstruction. A clipped waypoint is not a laser lock.
            if (spot != null && spot.station()) {
                boolean clear = hit.distanceToSqr(spot.point()) <= com.yourname.radaraddon.eo.OpticalTuning.SURFACE_HIT_TOLERANCE_SQ;
                com.yourname.radaraddon.eo.LaserLockLedger.sample(sl, spot.operator(), source, munition.getUUID(),
                        clear ? "" : "BLOCKED");
            }
        }
        clearGps(munition.getPersistentData());
        return hit;
    }

    /** 激光/手动瞄准必须打到第一面实心（世界方块或船坞体素），不能停在 VS 船 AABB 空面上。GPS JDAM 不走这里。 */
    private static Vec3 clipLos(LevelAccessor world, Entity munition, Vec3 to) {
        if (to == null) return null;
        if (!(world instanceof Level level) || munition == null) return to;
        CompoundTag tag = munition.getPersistentData();
        if ((munition.tickCount & 1) != 0 && tag.contains("radaraddon_losx")) {
            return new Vec3(
                    tag.getDouble("radaraddon_losx"),
                    tag.getDouble("radaraddon_losy"),
                    tag.getDouble("radaraddon_losz"));
        }
        long skip = munition.getPersistentData().getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP);
        Vec3 hit = WorldShipRayClip.hitOrEnd(level, munition.position(), to, skip);
        if (hit != null) {
            tag.putDouble("radaraddon_losx", hit.x);
            tag.putDouble("radaraddon_losy", hit.y);
            tag.putDouble("radaraddon_losz", hit.z);
        }
        return hit;
    }

    /** Blend the launch sight into the existing command, never write motion outside the flight kernel. */
    public static Vec3 laserCommand(Entity e, Vec3 target, Vec3 desired) {
        if (FleetRound.of(e) != FleetRound.VIKHR) {
            switch (e.getClass().getSimpleName()) {
                case "Antitankmissile5tansheEntity", "Antitankmissile6tansheEntity",
                        "MissiletansheEntity", "FarrocketlaserguidedtansheEntity" -> { }
                default -> { return desired; }
            }
        }
        Vec3 delta = target.subtract(e.position());
        double distance = delta.length();
        if (distance < 1.0e-5 || delta.dot(e.getDeltaMovement()) <= 0) return desired;
        double release = Math.min(1, Math.max(0, (30 - e.tickCount) / 20.0));
        double follow = 0.25 + 0.40 * release;
        // Smoothly remove pitch assist on approach. A below-horizon spot remains a valid command.
        double lift = (0.020 + 0.005 * release) * Math.min(1, distance / 24);
        return desired.normalize().scale(1 - follow).add(delta.scale(follow / distance)).add(0, lift, 0).normalize();
    }

    static boolean isCruiseMunition(Entity e) {
        if (e == null || FleetRound.of(e) == FleetRound.VIKHR) return false;
        String n = (e.getType().toShortString() + " " + e.getClass().getSimpleName()).toLowerCase();
        return n.contains("cruise");
    }

    /** 巡航 MITL 保持钝转向；其它弹种仍夹到 3.2。 */
    static double mitlTurnCap(Entity munition, double turnCap) {
        if (isCruiseMunition(munition)) {
            return Math.max(CombatRangeConfig.CRUISE_MITL_TURN, Math.max(turnCap, 1.0));
        }
        return Math.min(Math.max(turnCap, 1.0), 3.2);
    }

    public static void steerTowardPoint(Entity munition, Vec3 target, double speedScale, double turnCap) {
        if (munition == null || target == null) return;
        if (!isBomb(munition)) {
            BreadPnSteer.toward(munition, target, false, speedScale, false);
            return;
        }
        steerTowardDirection(munition, target.subtract(munition.position()), speedScale, turnCap);
    }

    public static void steerTowardDirection(Entity munition, Vec3 desiredDir, double speedScale, double turnCap) {
        if (munition == null || desiredDir == null) return;
        double len2 = desiredDir.lengthSqr();
        if (len2 <= 1.0e-6) return;
        Vec3 dir = desiredDir.scale(1.0 / Math.sqrt(len2));
        if (!isBomb(munition)) {
            Vec3 vel = munition.getDeltaMovement();
            double velocity = vel == null ? 0.0 : vel.length();
            if (velocity <= 1.0e-3) return;
            double cos = (dir.x * vel.x + dir.y * vel.y + dir.z * vel.z) / velocity;
            cos = Mth.clamp(cos, -1.0, 1.0);
            double angle = Math.toDegrees(Math.acos(cos));
            if (angle > 90.0 && !munition.getPersistentData().getBoolean(NBT_MANUAL)) return;
            com.yourname.radaraddon.flight.FlightPublisher.steer(munition, dir,
                    com.yourname.radaraddon.MissileFlightProfiles.forEntity(munition), false, 1.0e9, speedScale);
            return;
        }
        Vec3 vel = munition.getDeltaMovement();
        double velocity = vel.length();
        if (velocity <= 1.0e-3) return;

        double cos = (dir.x * vel.x + dir.y * vel.y + dir.z * vel.z) / velocity;
        cos = Mth.clamp(cos, -1.0, 1.0);
        double angle = Math.toDegrees(Math.acos(cos));
        if (angle <= 1.0e-3) return;
        if (angle > 120.0) {
            // 手动大机动仍允许，但更钝
            turnCap = Math.max(turnCap, 12.0);
        } else if (angle > 90.0 && !munition.getPersistentData().getBoolean(NBT_MANUAL)) {
            return;
        }

        double turn = Math.min(900.0 / Math.max(angle, 1.0), Math.max(turnCap, 1.0));
        munition.setDeltaMovement(new Vec3(
                vel.x + (speedScale * dir.x - vel.x) / turn,
                vel.y + (speedScale * dir.y - vel.y) / turn,
                vel.z + (speedScale * dir.z - vel.z) / turn));
    }

    public static void setManualAim(Entity munition, double dx, double dy, double dz) {
        if (munition == null) return;
        CompoundTag tag = munition.getPersistentData();
        Vec3 dir = new Vec3(dx, dy, dz);
        if (dir.lengthSqr() <= 1.0e-8) {
            clearManualAim(munition);
            return;
        }
        dir = dir.normalize();
        tag.putBoolean(NBT_MANUAL, true);
        tag.putDouble(NBT_MANUAL_DX, dir.x);
        tag.putDouble(NBT_MANUAL_DY, dir.y);
        tag.putDouble(NBT_MANUAL_DZ, dir.z);
    }

    public static void clearManualAim(Entity munition) {
        if (munition == null) return;
        CompoundTag tag = munition.getPersistentData();
        tag.remove(NBT_MANUAL);
        tag.remove(NBT_MANUAL_DX);
        tag.remove(NBT_MANUAL_DY);
        tag.remove(NBT_MANUAL_DZ);
    }

    /** VS 舰锁：手动瞄准或吊舱仍在 L 线控时让路。 */
    public static boolean shouldSkipVsGuidance(Entity missile, ServerLevel level) {
        if (missile == null || level == null) return false;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(missile)) return true;
        CompoundTag tag = missile.getPersistentData();
        if (tag.getBoolean(NBT_MANUAL)) return true;
        if (tag.getBoolean(LaserPointerOps.NBT_WIRED)) return true;
        String simple = missile.getClass().getSimpleName().toLowerCase();
        if (simple.contains("antitankmissile")) {
            return true;
        }
        if (!tag.getBoolean(NBT_FROM_POD)) return false;
        // 绑定的照射源仍在照射就让路，避免与 VS 舰锁抢舵
        return podSourcePoint(level, missile) != null;
    }

    public static boolean isBomb(Entity munition) {
        if (munition == null) return true;
        String cn = munition.getClass().getName().toLowerCase();
        return cn.contains("bomb") || cn.contains("jdam") || cn.contains("dynamite")
                || cn.contains("mortar") || cn.contains("earthpenetrator");
    }
}
