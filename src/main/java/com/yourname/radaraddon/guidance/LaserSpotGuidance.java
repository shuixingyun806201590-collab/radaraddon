package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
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
 * 吊舱 MITL：激光光斑线控 + 弹头手动瞄准。
 */
public final class LaserSpotGuidance {

    public static final String NBT_SPOT = "radaraddon_lgb_spot";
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
    @Nullable
    private static BlockPos pendingPod;

    private LaserSpotGuidance() {}

    /**
     * 吊舱 {@code fire()} 窗口：{@code addFreshEntity} 当下打标，避免 Join 偷锁 / AABB 找不到弹。
     */
    public static void beginBind(@Nullable UUID spotId, @Nullable BlockPos podPos) {
        pendingSpot = spotId;
        pendingPod = podPos;
        pendingBind = podPos != null;
    }

    public static void endBind() {
        pendingBind = false;
        pendingSpot = null;
        pendingPod = null;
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
        tagFromPod(e, pendingSpot, pendingPod);
    }

    public static void tagFromPod(Entity munition, UUID spotId, BlockPos podPos) {
        if (munition == null) return;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(munition)) return;
        CompoundTag tag = munition.getPersistentData();
        if (spotId != null) tag.putUUID(NBT_SPOT, spotId);
        tag.putBoolean(NBT_FROM_POD, true);
        if (podPos != null) {
            tag.putIntArray(NBT_POD_POS, new int[]{podPos.getX(), podPos.getY(), podPos.getZ()});
        }
        // 挂架 BE 常残留 GPS；激光线控期间必须清掉，否则 trail 先走坐标模式。
        tag.putBoolean("\u5750\u6807\u6A21\u5F0F", false);
        tag.remove("radaraddon_gps_only");
        tag.remove("target_ship");
        tag.remove("ai_target_ship");
    }

    @Nullable
    public static Entity resolvePreferredSpot(LevelAccessor world, double x, double y, double z, Entity munition) {
        if (world == null || munition == null) return null;
        CompoundTag tag = munition.getPersistentData();
        if (tag.hasUUID(NBT_SPOT) && world instanceof Level level) {
            Entity bound = level instanceof ServerLevel sl
                    ? sl.getEntity(tag.getUUID(NBT_SPOT))
                    : null;
            if (bound instanceof Laserpoint4Entity lp && lp.isAlive()) {
                return lp;
            }
        }
        List<Laserpoint4Entity> list = world.getEntitiesOfClass(Laserpoint4Entity.class,
                new AABB(x, y, z, x, y, z).inflate(SPOT_SEARCH), e -> true);
        if (list.isEmpty()) return null;

        if (tag.hasUUID(NBT_SPOT)) {
            UUID prefer = tag.getUUID(NBT_SPOT);
            for (Laserpoint4Entity e : list) {
                if (e.getUUID().equals(prefer) && e.isAlive()) return e;
            }
        }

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
        if (isLaserCapable(munition)) {
            LaserIlluminationSnap illum = LaserIlluminationIndex.pick(world, munition, far);
            if (illum != null && illum.aim != null) return clipLos(world, munition, illum.aim);
        }
        if (far) return null;
        Vec3 podAim = resolvePodAim(world, munition);
        if (podAim != null) return clipLos(world, munition, podAim);
        if (!munition.getPersistentData().getBoolean(NBT_FROM_POD)) return null;
        Entity spot = resolvePreferredSpot(world, munition.getX(), munition.getY(), munition.getZ(), munition);
        return spot != null && spot.isAlive() ? clipLos(world, munition, spot.position()) : null;
    }

    public static boolean isFarLaserRocket(Entity e) {
        if (e == null) return false;
        return e.getClass().getSimpleName().toLowerCase().contains("farrocketlaser");
    }

    public static boolean isLaserCapable(Entity e) {
        if (e == null) return false;
        if (e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity om) {
            return com.yourname.radaraddon.ordnance.OrdinanceGuidance.guideOf(om)
                    == com.yourname.radaraddon.ordnance.OrdinanceKind.GUIDE_LASER;
        }
        if (e.getPersistentData().getBoolean(NBT_FROM_POD)) return true;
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

    @Nullable
    private static Vec3 resolvePodAim(LevelAccessor world, Entity munition) {
        if (!(world instanceof Level level) || munition == null) return null;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        CompoundTag tag = munition.getPersistentData();
        if (!tag.getBoolean(NBT_FROM_POD)) return null;
        int[] pos = tag.getIntArray(NBT_POD_POS);
        if (pos.length < 3) return null;
        BlockPos podPos = new BlockPos(pos[0], pos[1], pos[2]);
        LaserTargetingPodBlockEntity pod = null;
        if (level.isLoaded(podPos)) {
            BlockEntity be = level.getExistingBlockEntity(podPos);
            if (be instanceof LaserTargetingPodBlockEntity worldPod) pod = worldPod;
        }
        if (pod == null && level instanceof ServerLevel sl
                && com.yourname.radaraddon.wingman.WingmanOps.isStationBlock(sl, podPos)) {
            com.yourname.radaraddon.wingman.LoyalWingmanEntity wm =
                    com.yourname.radaraddon.wingman.DroneStationIndex.findWingman(sl, podPos);
            if (wm != null) {
                BlockPos local = wm.firstLocalPod();
                if (local != null) {
                    pod = com.yourname.radaraddon.wingman.WingmanLaserBridge.podOn(wm, local);
                }
            }
        }
        if (pod == null) return null;
        if (!pod.isLasing()) return null;
        Vec3 aim = pod.getAimPoint();
        if (aim == null || pod.getAimRange() <= 0.5) return null;
        return aim;
    }

    /**
     * @return true 若本 tick 已由 MITL（手动或吊舱线控光斑）改舵，调用方应跳过其它寻的。
     */
    public static boolean tryMitlGuide(LevelAccessor world, Entity munition, double speedScale, double turnCap) {
        if (munition == null) return false;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.guide(munition)) return true;
        CompoundTag tag = munition.getPersistentData();
        boolean coord = tag.getBoolean("radaraddon_gps_only") || JdamGpsSteer.coordMode(munition);
        boolean fromPod = tag.getBoolean(NBT_FROM_POD);

        if (tag.getBoolean(NBT_MANUAL)) {
            Vec3 dir = new Vec3(
                    tag.getDouble(NBT_MANUAL_DX),
                    tag.getDouble(NBT_MANUAL_DY),
                    tag.getDouble(NBT_MANUAL_DZ));
            // #region agent log
            AgentDebugLog.emit("G1", "LaserSpotGuidance.tryMitlGuide", "manual",
                    "{\"coord\":" + coord + ",\"fromPod\":" + fromPod
                            + ",\"dir2\":" + String.format(java.util.Locale.ROOT, "%.4f", dir.lengthSqr()) + "}", true);
            // #endregion
            if (dir.lengthSqr() <= 1.0e-6) return true;
            double cap = mitlTurnCap(munition, turnCap);
            // #region agent log
            AgentDebugLog.emit("A", "LaserSpotGuidance.tryMitlGuide", "steerCruise",
                    "{\"mode\":\"manual\",\"cruise\":" + isCruiseMunition(munition)
                            + ",\"inCap\":" + String.format(java.util.Locale.ROOT, "%.2f", turnCap)
                            + ",\"outCap\":" + String.format(java.util.Locale.ROOT, "%.2f", cap) + "}", true);
            // #endregion
            steerTowardDirection(munition, dir, speedScale, cap);
            return true;
        }

        if (isLaserCapable(munition)) {
            boolean far = isFarLaserRocket(munition);
            LaserIlluminationSnap illum = LaserIlluminationIndex.pick(world, munition, far);
            Vec3 laser = illum != null && illum.aim != null ? clipLos(world, munition, illum.aim) : null;
            if (laser == null && fromPod && !far) {
                laser = resolveLaserPoint(world, munition);
            }
            if (laser != null) {
                if (illum != null && illum.source == LaserIlluminationSnap.HANDHELD) {
                    tag.putBoolean("\u5750\u6807\u6A21\u5F0F", false);
                    tag.remove("radaraddon_gps_only");
                }
                if (illum != null) applyIllum(munition, laser);
                double wireCap = isCruiseMunition(munition)
                        ? mitlTurnCap(munition, turnCap)
                        : Math.max(3.0, turnCap * 0.5);
                // #region agent log
                AgentDebugLog.emit("A", "LaserSpotGuidance.tryMitlGuide", "steerCruise",
                        "{\"mode\":\"coop\",\"cruise\":" + isCruiseMunition(munition)
                                + ",\"wireCap\":" + String.format(java.util.Locale.ROOT, "%.2f", wireCap) + "}", true);
                // #endregion
                steerTowardPoint(munition, laser, speedScale, wireCap);
                return true;
            }
            if (!fromPod) clearIllum(munition);
        }

        // #region agent log
        if (coord) {
            AgentDebugLog.emit("G1", "LaserSpotGuidance.tryMitlGuide", "coord_skip",
                    "{\"fromPod\":" + fromPod + "}", false);
        }
        // #endregion
        return false;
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

    static boolean isCruiseMunition(Entity e) {
        if (e == null) return false;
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

        int[] pos = tag.getIntArray(NBT_POD_POS);
        if (pos.length >= 3) {
            BlockPos podPos = new BlockPos(pos[0], pos[1], pos[2]);
            if (level.isLoaded(podPos)) {
                BlockEntity be = level.getExistingBlockEntity(podPos);
                if (be instanceof LaserTargetingPodBlockEntity pod) {
                    return pod.isLasing();
                }
            }
        }
        // 无舱坐标时：仍有有效光斑则让路，避免与 VS 抢舵
        return tag.hasUUID(NBT_SPOT) && resolvePreferredSpot(level, missile.getX(), missile.getY(), missile.getZ(), missile) != null;
    }

    private static boolean isBomb(Entity munition) {
        if (munition == null) return true;
        String cn = munition.getClass().getName().toLowerCase();
        return cn.contains("bomb") || cn.contains("jdam") || cn.contains("dynamite")
                || cn.contains("mortar") || cn.contains("earthpenetrator");
    }
}
