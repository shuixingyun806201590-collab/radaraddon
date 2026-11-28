package com.yourname.radaraddon;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.network.BombHangDirPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 挂架投弹：初速一次、挂架姿起步、慢低头。
 * <p>高速舰：须在 addFreshEntity 之前写好舰速，否则客户端先收到 0 速再跳到高速 → 回溯抽动。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BombDropSafe {

    public static final String NBT_DROP = "radaraddon_bomb_drop";
    public static final String NBT_HX = "radaraddon_bomb_hx";
    public static final String NBT_HY = "radaraddon_bomb_hy";
    public static final String NBT_HZ = "radaraddon_bomb_hz";
    public static final String NBT_PENDING_HANG = "radaraddon_bomb_pending_hang";
    public static final String NBT_FUSE_MAX = "radaraddon_bomb_fuse";

    public static final int RELEASE_TICKS = 12;
    public static final int CRUISE_MOTOR_TICKS = 40;
    /**
     * 已锁定目标（雷达舰船锁 / 坐标）的挂架巡航弹：离架锁姿后很快点火转向（用户 10-20）。
     * 实测近距、高空投放时 40 tick 无导引自由落体，转向开始时已掉到目标前方入水或冲过头，导引过载远没用满。
     */
    public static final int CRUISE_MOTOR_TICKS_LOCKED = RELEASE_TICKS + 4;
    /** 慢低头约 2.2s（含离架锁姿段） */
    public static final int TIP_TICKS = 44;
    /** 默认引信安全 2.0s；0～5s */
    public static final int FUSE_DEFAULT = 40;
    public static final int FUSE_MAX = 100;
    /** Largest aircraft velocity a dropped bomb inherits, blocks/tick, shared with the HUD release preview. */
    public static final double RELEASE_SPEED_CAP = com.yourname.radaraddon.munition.BombReleaseKinematics.SPEED_CAP;

    private static final double EJECT_DOWN = com.yourname.radaraddon.munition.BombReleaseKinematics.EJECT_DOWN;
    private static final double VEL_EMA = 0.18;
    private static final float MAX_TURN_DEG = 5.0f;
    /** 高速：|v| 大时进一步限转角 */
    private static final float MAX_TURN_FAST_DEG = 3.0f;
    private static final double FAST_SPEED = 0.55;

    private static final Map<Integer, ResourceKey<Level>> ACTIVE = new ConcurrentHashMap<>();
    private static final Map<Integer, Vec3> VEL_SMOOTH = new ConcurrentHashMap<>();

    private BombDropSafe() {}

    public static boolean isDropTagged(Entity e) {
        return e != null && e.getPersistentData().getBoolean(NBT_DROP);
    }

    public static boolean inRelease(Entity e) {
        return isDropTagged(e) && e.tickCount <= RELEASE_TICKS;
    }

    public static boolean beforeCruiseMotor(Entity e) {
        if (e == null) return false;
        // Fleet rack/tube rounds have their own launch schedule; they are not dropped cruise bombs.
        if (com.yourname.radaraddon.fleet.FleetRound.of(e) != null) return false;
        String n = e.getClass().getName().toLowerCase();
        if (!n.contains("cruise")) return false;
        return e.tickCount < (hasAim(e) ? CRUISE_MOTOR_TICKS_LOCKED : CRUISE_MOTOR_TICKS);
    }

    /** 弹上已有目标：舰船锁或坐标。 */
    static boolean hasAim(Entity e) {
        CompoundTag n = e.getPersistentData();
        return n.getLong("target_ship") != 0L || n.getLong("ai_target_ship") != 0L
                || n.getBoolean("\u5750\u6807\u6A21\u5F0F") || n.getBoolean("radaraddon_gps_only");
    }

    public static boolean suppressGuidance(Entity e) {
        return inRelease(e) || beforeCruiseMotor(e);
    }

    public static boolean inTip(Entity e) {
        return isDropTagged(e) && e.tickCount <= TIP_TICKS;
    }

    public static int fuseTicks(Entity e) {
        if (e == null) return FUSE_DEFAULT;
        CompoundTag nbt = e.getPersistentData();
        if (!nbt.contains(NBT_FUSE_MAX)) return FUSE_DEFAULT;
        return Mth.clamp(nbt.getInt(NBT_FUSE_MAX), 0, FUSE_MAX);
    }

    public static boolean inFuse(Entity e) {
        return isDropTagged(e) && e.tickCount < fuseTicks(e);
    }

    /** 引信未到：碰地 / 碰 VS 块都不起爆。 */
    public static boolean blockDetonation(Entity e) {
        return inFuse(e);
    }

    /** A released JDAM can lodge in real ground before the release timer is up. Keep the
     * embedded arrow until the server can run its normal impact once. Clients await removal. */
    public static void landedJdam(AbstractArrow arrow) {
        landedAfterRelease(arrow);
    }

    public static void landedAfterRelease(AbstractArrow arrow) {
        if (arrow.level().isClientSide() || arrow.isRemoved()) return;
        if (BreadMissileVsSafety.skipLaunchInGround(arrow) || inFuse(arrow)) return;
        tryDetonateAfterFuse(arrow);
    }

    /**
     * 挂架炸弹：引信内不嵌进本机；引信后若仍贴在发射船上可被机动甩下；
     * 落地且已过引信则补引爆（避免箭矢 {@code inGround} 直接 discard）。
     */
    public static void tickArrow(AbstractArrow arrow) {
        if (arrow == null || arrow.level().isClientSide() || !isDropTagged(arrow)) return;
        boolean own = BreadMissileVsSafety.occupyingLaunchShip(arrow)
                || BreadMissileVsSafety.wantsLaunchNoclip(arrow);
        if (inFuse(arrow)) {
            if (own) {
                unstick(arrow, true);
            }
            return;
        }
        if (own) {
            unstick(arrow, true);
            return;
        }
        if (BreadMissileVsSafety.isInGround(arrow) && needsForcedDetonate(arrow)) {
            tryDetonateAfterFuse(arrow);
        }
    }

    /** 引信内、或仍卡在发射船上时，拦住箭矢 {@code discard}，避免未爆消失。 */
    public static boolean shouldBlockDiscard(Entity e) {
        if (e == null || !isDropTagged(e)) return false;
        if (inFuse(e)) return true;
        if (!BreadMissileVsSafety.occupyingLaunchShip(e)) return false;
        return e.tickCount < fuseTicks(e) + 80;
    }

    private static void unstick(AbstractArrow arrow, boolean ownShip) {
        BreadMissileVsSafety.clearInGround(arrow);
        arrow.setNoPhysics(ownShip && BreadMissileVsSafety.wantsLaunchNoclip(arrow));
        arrow.hasImpulse = true;
    }

    private static boolean needsForcedDetonate(AbstractArrow arrow) {
        String n = arrow.getClass().getSimpleName().toLowerCase();
        return n.contains("bomb") || n.contains("jdam") || n.contains("cruise") || n.contains("minedispenser");
    }

    private static void tryDetonateAfterFuse(AbstractArrow arrow) {
        if (arrow == null || !arrow.isAlive() || arrow.level().isClientSide()) return;
        if (BreadMissileVsSafety.isOwnShipBlast(arrow, arrow.position())) {
            unstick(arrow, true);
            return;
        }
        if (arrow.getPersistentData().getBoolean("radaraddon_fuse_boom")) return;
        arrow.getPersistentData().putBoolean("radaraddon_fuse_boom", true);
        double x = arrow.getX();
        double y = arrow.getY();
        double z = arrow.getZ();
        if (arrow instanceof com.yourname.radaraddon.bread.entity.NuclearbombtansheEntity
                || arrow instanceof com.yourname.radaraddon.bread.entity.NuclearcruisemissiletansheEntity
                || arrow instanceof com.yourname.radaraddon.bread.entity.GroundnuclearcruisemissiletansheEntity) {
            if (arrow instanceof com.yourname.radaraddon.bread.entity.NuclearbombtansheEntity) {
                com.yourname.radaraddon.bread.procedures.Nuke_dynamite_explodeProcedure.executeAirbomb(
                        arrow.level(), x, y, z, arrow);
            } else {
                com.yourname.radaraddon.bread.procedures.Nuke_dynamite_explodeProcedure.execute(
                        arrow.level(), x, y, z, arrow);
            }
            com.yourname.radaraddon.munitions.TaovNukeStrike.onNuclearBomb(arrow.level(), x, y, z, arrow);
        } else if (arrow instanceof com.yourname.radaraddon.bread.entity.FireBombtansheEntity) {
            com.yourname.radaraddon.bread.procedures.FireBombexplodeProcedure.execute(arrow.level(), x, y, z, arrow);
        } else if (arrow instanceof com.yourname.radaraddon.minefield.MineDispenserTansheEntity mine) {
            mine.forceScatter();
        } else if (arrow instanceof com.yourname.radaraddon.bread.entity.EarthpenetratorbombtansheEntity) {
            try {
                com.yourname.radaraddon.munitions.EarthPenetratorOps.detonate(arrow, arrow.position());
            } catch (Throwable t) {
                com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] EP detonate", t);
            }
        } else if (arrow instanceof com.yourname.radaraddon.bread.entity.BombtansheEntity
                || arrow instanceof com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity) {
            com.yourname.radaraddon.bread.procedures.BombexplodeProcedure.execute(arrow.level(), x, y, z, arrow);
        } else {
            com.yourname.radaraddon.bread.procedures.MediumBombexplodeProcedure.execute(arrow.level(), x, y, z, arrow);
        }
    }

    @Nullable
    public static Vec3 hangDir(Entity e) {
        if (e == null) return null;
        CompoundTag nbt = e.getPersistentData();
        if (!nbt.contains(NBT_HX)) return null;
        Vec3 d = new Vec3(nbt.getDouble(NBT_HX), nbt.getDouble(NBT_HY), nbt.getDouble(NBT_HZ));
        return d.lengthSqr() > 1e-10 ? d.normalize() : null;
    }

    public static void setHangDir(Entity e, Vec3 dir) {
        if (e == null || dir == null || dir.lengthSqr() < 1e-10) return;
        Vec3 n = dir.normalize();
        CompoundTag nbt = e.getPersistentData();
        nbt.putBoolean(NBT_DROP, true);
        nbt.putDouble(NBT_HX, n.x);
        nbt.putDouble(NBT_HY, n.y);
        nbt.putDouble(NBT_HZ, n.z);
        applyLook(e, n, true);
        VEL_SMOOTH.remove(e.getId());
        if (e.level() != null) {
            ACTIVE.put(e.getId(), e.level().dimension());
        }
    }

    /**
     * 投弹物理：应在 {@code addFreshEntity} 之前调用，避免生成包带着 0 速。
     * 挂架朝向包在进世界后由 {@link #flushHangSync} 发送。
     */
    public static void finishDrop(Entity entity, Level level, BlockPos rackPos,
                                  @Nullable RackLaunchSpawn launch) {
        if (entity == null || level == null) return;
        CompoundTag nbt = entity.getPersistentData();
        nbt.putBoolean(NBT_DROP, true);
        AamRackSettings.Data cfg = com.yourname.radaraddon.aam.RackTune.read(level, rackPos);
        nbt.putInt(NBT_FUSE_MAX, cfg.fuseTicks());

        Vec3 hang = launch != null && launch.dir().lengthSqr() > 1e-10
                ? launch.dir().normalize()
                : new Vec3(0, 0, 1);
        nbt.putDouble(NBT_HX, hang.x);
        nbt.putDouble(NBT_HY, hang.y);
        nbt.putDouble(NBT_HZ, hang.z);
        entity.getPersistentData().putDouble(BreadMissileVsSafety.NBT_MUZZLE_DX, hang.x);
        entity.getPersistentData().putDouble(BreadMissileVsSafety.NBT_MUZZLE_DY, hang.y);
        entity.getPersistentData().putDouble(BreadMissileVsSafety.NBT_MUZZLE_DZ, hang.z);

        BreadMissileVsSafety.rememberLaunchContextAt(entity, rackPos);
        BreadMissileVsSafety.markLaunchNoclip(entity);

        Vec3 shipBt = shipPointVelocityBlocksPerTick(level, rackPos, entity.position());
        Vec3 down = shipDown(level, rackPos);
        Vec3 relative = down.scale(EJECT_DOWN).add(hang.scale(com.yourname.radaraddon.munition.BombReleaseKinematics.HANG_PUSH));
        entity.setDeltaMovement(shipBt.add(relative));
        entity.hasImpulse = true;
        entity.setNoGravity(false);
        nbt.putBoolean(BreadMissileVsSafety.NBT_INERTIA, true);
        BreadMissileVsSafety.pinSpawnToWorld(entity);

        VEL_SMOOTH.remove(entity.getId());
        applyLook(entity, hang, true);
        snapOldTransform(entity);

        if (!level.isClientSide()) {
            if (level instanceof ServerLevel server && shipBt.lengthSqr() >= 1) {
                com.yourname.radaraddon.network.RackDropVisualPacket.send(server, entity, launch, relative);
            }
            nbt.putBoolean(NBT_PENDING_HANG, true);
            if (entity.isAddedToWorld()) {
                flushHangSync(entity);
            }
            ACTIVE.put(entity.getId(), level.dimension());
            RackVsLaunch.logEntityOrient("bombDrop", entity, rackPos, hang);
        }
    }

    /** 实体已进世界后发送挂架朝向（PersistentData 不同步） */
    public static void flushHangSync(Entity entity) {
        if (entity == null || entity.level() == null || entity.level().isClientSide()) return;
        CompoundTag nbt = entity.getPersistentData();
        if (!nbt.getBoolean(NBT_PENDING_HANG)) return;
        Vec3 hang = hangDir(entity);
        if (hang == null) {
            nbt.remove(NBT_PENDING_HANG);
            return;
        }
        nbt.remove(NBT_PENDING_HANG);
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity),
                new BombHangDirPacket(entity.getId(), hang.x, hang.y, hang.z));
        ACTIVE.put(entity.getId(), entity.level().dimension());
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity e = event.getEntity();
        if (!isDropTagged(e)) return;
        snapOldTransform(e);
        flushHangSync(e);
    }

    public static void trackClient(Entity entity) {
        if (entity == null || entity.level() == null) return;
        snapOldTransform(entity);
        ACTIVE.put(entity.getId(), entity.level().dimension());
    }

    /** 避免客户端用 (0,0,0)→现位 插值造成回溯感 */
    private static void snapOldTransform(Entity entity) {
        if (entity == null) return;
        entity.xo = entity.getX();
        entity.yo = entity.getY();
        entity.zo = entity.getZ();
        entity.xOld = entity.getX();
        entity.yOld = entity.getY();
        entity.zOld = entity.getZ();
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.level.isClientSide()) return;
        tickSoftTip(event.level);
    }

    public static void tickSoftTip(Level level) {
        if (ACTIVE.isEmpty()) return;
        Iterator<Map.Entry<Integer, ResourceKey<Level>>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, ResourceKey<Level>> e = it.next();
            if (!e.getValue().equals(level.dimension())) continue;
            Entity ent = level.getEntity(e.getKey());
            if (ent == null || !ent.isAlive() || !isDropTagged(ent)
                    || com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(ent)) {
                VEL_SMOOTH.remove(e.getKey());
                it.remove();
                continue;
            }
            if (ent instanceof AbstractArrow arrow) {
                tickArrow(arrow);
            }
            boolean keepFuse = inFuse(ent)
                    || BreadMissileVsSafety.occupyingLaunchShip(ent);
            if (!inTip(ent)) {
                VEL_SMOOTH.remove(e.getKey());
                if (!keepFuse) {
                    it.remove();
                }
                continue;
            }
            ent.setNoGravity(false);
            Vec3 hang = hangDir(ent);
            if (hang != null && BreadMissileVsSafety.occupyingLaunchShip(ent) && ent.tickCount <= 2) {
                applyLook(ent, hang, true);
            } else {
                BreadMissileVsSafety.alignLookToFlight(ent, ent.tickCount <= 2);
            }
        }
    }

    public static void tickActive(ServerLevel level) {
        tickSoftTip(level);
    }

    private static Vec3 emaVel(int id, Vec3 raw, Vec3 hang) {
        Vec3 prev = VEL_SMOOTH.get(id);
        if (prev == null) prev = hang;
        Vec3 next = prev.scale(1.0 - VEL_EMA).add(raw.scale(VEL_EMA));
        if (next.lengthSqr() < 1e-10) next = hang;
        else next = next.normalize();
        VEL_SMOOTH.put(id, next);
        return next;
    }

    private static Vec3 lookFromEntity(Entity ent, Vec3 fallback) {
        double y = Math.toRadians(ent.getYRot());
        double x = Math.toRadians(ent.getXRot());
        double cosX = Math.cos(x);
        Vec3 d = new Vec3(Math.sin(y) * cosX, Math.sin(x), Math.cos(y) * cosX);
        return d.lengthSqr() > 1e-10 ? d.normalize() : fallback;
    }

    private static Vec3 approachDir(Vec3 from, Vec3 to, float maxDeg) {
        from = from.normalize();
        to = to.normalize();
        double dot = Mth.clamp(from.dot(to), -1.0, 1.0);
        double ang = Math.acos(dot);
        double max = Math.toRadians(maxDeg);
        if (ang <= max || ang < 1e-5) return to;
        return slerpDir(from, to, (float) (max / ang));
    }

    private static Vec3 slerpDir(Vec3 a, Vec3 b, float t) {
        a = a.normalize();
        b = b.normalize();
        double dot = Mth.clamp(a.dot(b), -1.0, 1.0);
        if (dot > 0.9995) {
            return a.scale(1.0 - t).add(b.scale(t)).normalize();
        }
        if (dot < -0.9995) {
            Vec3 axis = Math.abs(a.y) < 0.9 ? new Vec3(0, 1, 0).cross(a).normalize()
                    : new Vec3(1, 0, 0).cross(a).normalize();
            double theta = Math.PI * t;
            return a.scale(Math.cos(theta)).add(axis.scale(Math.sin(theta))).normalize();
        }
        double theta = Math.acos(dot) * t;
        Vec3 relative = b.subtract(a.scale(dot)).normalize();
        return a.scale(Math.cos(theta)).add(relative.scale(Math.sin(theta))).normalize();
    }

    /** The aircraft velocity finishDrop gives a bomb spawned at worldPoint from rackPos (blocks/tick, capped). NB-1 bombsight reads this. */
    public static Vec3 releasePlatformVelocity(Level level, BlockPos rackPos, Vec3 worldPoint) {
        return shipPointVelocityBlocksPerTick(level, rackPos, worldPoint);
    }

    private static Vec3 shipPointVelocityBlocksPerTick(Level level, BlockPos rackPos, Vec3 worldPoint) {
        if (!(level instanceof ServerLevel sl)) return Vec3.ZERO;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, rackPos);
        if (ship == null) {
            ship = VS2ReflectionHelper.getShipManagingPos(sl, BlockPos.containing(worldPoint));
        }
        if (ship == null) return Vec3.ZERO;
        Vec3 com = VS2ReflectionHelper.getShipPos(ship);
        Vec3 sample = worldPoint;
        if (com != null && sample.distanceToSqr(com) > 400.0 * 400.0) {
            sample = com;
        }
        Vec3 perTick = VS2ReflectionHelper.getPointWorldVelocity(ship, sample).scale(1.0 / 20.0);
        // The bomb leaves with the aircraft's velocity, climb included, so a toss release flies on (user 10-23). The cap
        // only guards against a bad VS reading; 8 blocks/tick (160 m/s) used to clip every fast jet's release.
        double cap = RELEASE_SPEED_CAP;
        if (perTick.lengthSqr() > cap * cap) {
            perTick = perTick.normalize().scale(cap);
        }
        return perTick;
    }

    public static Vec3 shipDown(Level level, BlockPos rackPos) {
        if (level instanceof ServerLevel sl) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, rackPos);
            if (ship != null) {
                Vec3 d = VS2ReflectionHelper.transformDirectionToWorld(ship, 0, -1, 0);
                if (d != null && d.lengthSqr() > 1e-10) return d.normalize();
            }
        }
        return new Vec3(0, -1, 0);
    }

    public static void applyLook(Entity entity, Vec3 dir, boolean snapOld) {
        if (entity == null || dir == null || dir.lengthSqr() < 1e-10) return;
        Vec3 n = dir.normalize();
        double horiz = Math.sqrt(n.x * n.x + n.z * n.z);
        float yRot = (float) (Math.toDegrees(Math.atan2(n.x, n.z)));
        float xRot = (float) (Math.toDegrees(Math.atan2(n.y, horiz)));
        entity.setYRot(yRot);
        entity.setXRot(xRot);
        if (snapOld) {
            entity.yRotO = yRot;
            entity.xRotO = xRot;
        }
    }

    public static void applyLook(Entity entity, Vec3 dir) {
        applyLook(entity, dir, true);
    }
}
