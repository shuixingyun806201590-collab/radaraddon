package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.munitions.ExplosionSequence;
import com.yourname.radaraddon.compat.cbcms.CbcMsApSpawn;
import com.yourname.radaraddon.munitions.BreadMunitionFx;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonCommonShellProperties;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonFuzePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonProjectilePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.EntityDamagePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.ExplosionPropertiesComponent;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;

import javax.annotation.Nonnull;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Optional;

/**
 * 区域子母弹 —— 从 CBC 大炮发射，雷达制导，接近目标 75m 时自动分裂，
 * 释放 8 颗小炸弹呈锥形散布覆盖一片区域。
 *
 * 特性：
 *  - 发射后 1 秒（20 tick）内不制导，纯弹道飞行
 *  - 1 秒后寻找最近雷达锁定目标，开始追踪
 *  - 与目标距离 < 75m 时分裂，释放 8 颗子炸弹
 *  - 若未命中目标且落地/撞击，触发母弹爆炸（子炸弹散落）
 *  - 每颗子炸弹受重力下落，3 秒引信，小范围爆炸
 */
public class ClusterMunitionProjectile extends FuzedBigCannonProjectile {

    // === 分裂参数 ===
    private static final int GUIDANCE_DELAY_TICKS = 20;
    private static final int ARMING_TICKS = 30;
    /** 接近空爆点（目标上方）时分裂 */
    private static final double SPLIT_DISTANCE = 14.0;
    /** 智能空爆：目标中心上方高度 */
    private static final double AIRBURST_HEIGHT = 10.0;
    private static final int SUB_COUNT = 12;
    /** 更紧的锥形散布 */
    private static final double SPREAD_DEG = 14.0;
    private static final int MAX_LIFETIME_TICKS = 250;
    /** 无雷达锁定也定时空炸（须已过保险） */
    private static final int AIRBURST_TICKS = 90;
    private static final double MIN_ARM_DISTANCE = 24.0;
    private static final double LATERAL_THRUST_COEFF = 0.40;
    private static final double MAX_LATERAL_THRUST = 0.50;
    private static final double GUIDANCE_SPEED_MIN = 4.0;

    // 使用 MethodHandle.unreflectSpecial
    private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
    private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

    static {
        MethodHandle mh = null;
        try {
            Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                    .getDeclaredMethod("defineSynchedData");
            m.setAccessible(true);
            mh = MethodHandles.lookup().unreflectSpecial(m, ClusterMunitionProjectile.class);
        } catch (Throwable ignored) {
            try {
                Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                        .getDeclaredMethod("m_8097_");
                m.setAccessible(true);
                mh = MethodHandles.lookup().unreflectSpecial(m, ClusterMunitionProjectile.class);
            } catch (Throwable e) {
                System.err.println("[雷达附属] 警告：无法获取 AbstractCannonProjectile.defineSynchedData 的 MethodHandle，"
                        + "子母弹发射时可能因缺少 PROJECTILE_MASS 而崩溃。错误：" + e.getMessage());
            }
        }
        CBC_DEFINE_SYNCHED_DATA = mh;

        EntityDataAccessor<Integer> mass = null;
        try {
            for (Field f : rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && f.getType() == EntityDataAccessor.class) {
                    f.setAccessible(true);
                    EntityDataAccessor<?> accessor = (EntityDataAccessor<?>) f.get(null);
                    if (accessor != null && accessor.getSerializer() == EntityDataSerializers.INT) {
                        mass = (EntityDataAccessor<Integer>) accessor;
                        break;
                    }
                }
            }
        } catch (Exception ignored) {}
        CBC_PROJECTILE_MASS = mass;
    }

    public ClusterMunitionProjectile(EntityType<? extends ClusterMunitionProjectile> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        if (CBC_DEFINE_SYNCHED_DATA != null) {
            try {
                CBC_DEFINE_SYNCHED_DATA.invoke(this);
            } catch (Throwable e) {
                throw new RuntimeException("Failed to call AbstractCannonProjectile.defineSynchedData via MethodHandle", e);
            }
        } else {
            if (CBC_PROJECTILE_MASS != null) {
                try {
                    this.entityData.define(CBC_PROJECTILE_MASS, 0);
                } catch (IllegalArgumentException e) {
                    // already defined
                }
            }
        }
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            tickCluster();
        }
        super.tick();
    }

    private void tickCluster() {
        if (!(level() instanceof ServerLevel sl)) return;

        if (!this.getPersistentData().contains("launch_ship")) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, BlockPos.containing(this.position()));
            this.getPersistentData().putLong("launch_ship", ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L);
            this.getPersistentData().putDouble("spawn_x", getX());
            this.getPersistentData().putDouble("spawn_y", getY());
            this.getPersistentData().putDouble("spawn_z", getZ());
        }

        int tick = this.getPersistentData().getInt("cluster_tick");
        tick++;
        this.getPersistentData().putInt("cluster_tick", tick);

        Vec3 vel = this.getDeltaMovement();
        double speed = vel.length();
        if (speed < 0.05) {
            int stuck = this.getPersistentData().getInt("stuck_tick");
            stuck++;
            this.getPersistentData().putInt("stuck_tick", stuck);
            if (tick >= ARMING_TICKS && stuck >= 12) {
                detonate(this.position());
                this.discard();
                return;
            }
        } else {
            this.getPersistentData().putInt("stuck_tick", 0);
        }

        if (tick > MAX_LIFETIME_TICKS) {
            detonate(position());
            this.discard();
            return;
        }

        boolean armed = tick >= ARMING_TICKS;
        Vec3 spawn = new Vec3(
                this.getPersistentData().getDouble("spawn_x"),
                this.getPersistentData().getDouble("spawn_y"),
                this.getPersistentData().getDouble("spawn_z"));
        if (armed && position().distanceTo(spawn) < MIN_ARM_DISTANCE) {
            armed = false;
        }

        // 定时空炸（已保险）
        if (armed && tick >= AIRBURST_TICKS) {
            split();
            this.discard();
            return;
        }

        if (tick <= GUIDANCE_DELAY_TICKS) {
            return;
        }

        if (tick % 2 == 0) {
            BreadMunitionFx.shellTrail(sl, getX(), getY(), getZ());
        }

        long launchShip = this.getPersistentData().getLong("launch_ship");
        Vec3 pos = this.position();

        // 前方敌舰：飞向其上方空爆点，接近后分裂（忽略本舰）
        if (armed) {
            VsShipCache.CachedShip nearest = findNearestEnemyShip(sl, pos, vel, launchShip, 80.0);
            if (nearest != null) {
                Vec3 burst = airburstPoint(nearest.predictedPos(sl.getGameTime()));
                if (pos.distanceTo(burst) < SPLIT_DISTANCE) {
                    this.getPersistentData().putLong("split_aim_ship", nearest.id());
                    split();
                    this.discard();
                    return;
                }
            }
        }

        long shipId = this.getPersistentData().getLong("target_ship");
        if (shipId == 0) {
            shipId = findNearestRadarLock();
            if (shipId != 0 && shipId != launchShip) {
                this.getPersistentData().putLong("target_ship", shipId);
            } else {
                return;
            }
        }
        if (shipId == launchShip) {
            this.getPersistentData().remove("target_ship");
            return;
        }

        Optional<VsShipCache.CachedShip> opt = VsShipCache.get(sl, shipId);
        if (opt.isEmpty()) {
            this.getPersistentData().remove("target_ship");
            return;
        }
        VsShipCache.CachedShip target = opt.get();
        Vec3 shipPos = target.predictedPos(level().getGameTime());
        Vec3 burstPos = airburstPoint(shipPos);
        Vec3 targetVel = target.vel();
        vel = this.getDeltaMovement();
        speed = vel.length();

        // 雷达锁定：制导到目标上方约 10 格的空爆点
        if (armed && pos.distanceTo(burstPos) < SPLIT_DISTANCE) {
            this.getPersistentData().putLong("split_aim_ship", shipId);
            split();
            this.discard();
            return;
        }

        applyGuidanceThrust(burstPos, targetVel, vel, speed);
    }

    private static Vec3 airburstPoint(Vec3 shipCenter) {
        return shipCenter.add(0, AIRBURST_HEIGHT, 0);
    }

    /** Prefer ships ahead of velocity cone; fallback nearest. */
    private VsShipCache.CachedShip findNearestEnemyShip(ServerLevel sl, Vec3 pos, Vec3 vel,
                                                         long launchShip, double radius) {
        Vec3 dir = vel.lengthSqr() > 0.01 ? vel.normalize() : null;
        VsShipCache.CachedShip best = null;
        double bestScore = Double.MAX_VALUE;
        for (VsShipCache.CachedShip ship : VsShipCache.query(sl, BlockPos.containing(pos), radius, Double.NEGATIVE_INFINITY)) {
            if (launchShip != 0 && ship.id() == launchShip) continue;
            Vec3 sp = ship.predictedPos(sl.getGameTime());
            double dist = pos.distanceTo(sp);
            double score = dist;
            if (dir != null) {
                Vec3 to = sp.subtract(pos);
                if (to.lengthSqr() < 1e-4) continue;
                double ahead = dir.dot(to.normalize());
                if (ahead < 0.15) score += 80.0; // behind / side penalty
                else score -= ahead * 15.0;
            }
            if (score < bestScore) {
                bestScore = score;
                best = ship;
            }
        }
        return best;
    }

    private void applyGuidanceThrust(Vec3 targetPos, Vec3 targetVel, Vec3 vel, double speed) {
        Vec3 pos = this.position();
        Vec3 toTarget = targetPos.subtract(pos);
        double dist = toTarget.length();
        if (dist < 0.001) return;

        Vec3 aimPos = dist < 25.0
                ? targetPos
                : com.yourname.radaraddon.MissileGuidanceSystem.computeInterceptPoint(
                        pos, Math.max(speed, GUIDANCE_SPEED_MIN) * 20.0, targetPos, targetVel);

        Vec3 desiredDir = aimPos.subtract(pos).normalize();
        Vec3 currentDir = speed > 0.001 ? vel.normalize() : new Vec3(0, 1, 0);
        double dot = currentDir.dot(desiredDir);
        if (dot > 0.999) return;

        double deviationAngle = Math.acos(Math.max(-1, Math.min(1, dot)));
        Vec3 cross = currentDir.cross(desiredDir);
        if (cross.lengthSqr() < 0.0001) return;
        Vec3 lateralDir = cross.normalize().cross(currentDir).normalize();
        double lateralForce = Math.min(speed * deviationAngle * LATERAL_THRUST_COEFF, MAX_LATERAL_THRUST);
        Vec3 newVel = vel.add(lateralDir.scale(lateralForce));
        double newSpeed = newVel.length();
        if (newSpeed > 0.001 && Math.abs(newSpeed - speed) > 0.001) {
            newVel = newVel.scale(speed / newSpeed);
        }
        this.setDeltaMovement(newVel);
    }

    private void split() {
        if (level().isClientSide() || this.getPersistentData().getBoolean("did_split")) return;
        this.getPersistentData().putBoolean("did_split", true);

        // Convert before applying child offsets. A stale shipyard coordinate must not become
        // an independent flight ticket or a blast in the storage dimension.
        Vec3 pos = this.position();
        Vec3 centerVel = this.getDeltaMovement();
        if (com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(pos)) {
            Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(level(), BlockPos.containing(pos));
            if (ship == null) return;
            pos = VS2ReflectionHelper.worldPosForFlightTicket(level(), pos.x, pos.y, pos.z);
            centerVel = com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship, centerVel, false);
            if (pos == null || centerVel == null || !Double.isFinite(pos.lengthSqr()+centerVel.lengthSqr())) return;
        }
        // ExplosionSequence already emits the opening effect. Level.explode(NONE) would
        // also deal entity damage and post a second combat event before the children.
        WeaponSpectacle.broadcast(level(), pos.x, pos.y, pos.z, WeaponSpectacle.LARGE);
        java.util.UUID shooter = com.yourname.radaraddon.campaign.CampaignCombat.owner(this);
        double speed = Math.max(centerVel.length(), 10.0);
        Vec3 centerDir = centerVel.lengthSqr() > 0.001 ? centerVel.normalize() : new Vec3(0, -1, 0);

        // 锥轴：从空爆点朝下打向舰体（智能榴弹雨）
        Vec3 aimDir = new Vec3(0, -1, 0);
        if (level() instanceof ServerLevel sl) {
            long aimId = this.getPersistentData().getLong("split_aim_ship");
            if (aimId == 0) aimId = this.getPersistentData().getLong("target_ship");
            long launchShip = this.getPersistentData().getLong("launch_ship");
            VsShipCache.CachedShip aim = null;
            if (aimId != 0 && aimId != launchShip) {
                aim = VsShipCache.get(sl, aimId).orElse(null);
            }
            if (aim == null) {
                aim = findNearestEnemyShip(sl, pos, centerVel, launchShip, 120.0);
            }
            if (aim != null) {
                Vec3 toShip = aim.predictedPos(sl.getGameTime()).subtract(pos);
                if (toShip.lengthSqr() > 0.01) {
                    // 偏向下砸：70% 朝舰 + 30% 当前飞行方向
                    aimDir = toShip.normalize().scale(0.7).add(centerDir.scale(0.3)).normalize();
                }
            } else if (centerVel.lengthSqr() > 0.01) {
                aimDir = centerDir;
            }
        }

        double spreadRad = Math.toRadians(SPREAD_DEG);
        int spawned = 0;
        for (int i = 0; i < SUB_COUNT; i++) {
            double theta = 2 * Math.PI * i / SUB_COUNT + (Math.random() - 0.5) * 0.2;
            // 更集中：内圈偏多
            double phi = spreadRad * Math.sqrt(Math.random());
            double sinPhi = Math.sin(phi);
            double cosPhi = Math.cos(phi);
            Vec3 local = new Vec3(sinPhi * Math.cos(theta), sinPhi * Math.sin(theta), cosPhi).normalize();
            Vec3 dir = rotateToAxis(local, aimDir);
            double subSpeed = speed * (0.9 + 0.25 * Math.random());
            Vec3 subVel = dir.scale(subSpeed);

            if (level() instanceof ServerLevel sl
                    && CbcMsApSpawn.spawnApShot(sl, pos.x, pos.y, pos.z, subVel.x, subVel.y, subVel.z, this)) {
                spawned++;
                continue;
            }
            ClusterSubProjectile sub = new ClusterSubProjectile(RadarAddonMod.CLUSTER_SUB_ENTITY.get(), level());
            sub.setPos(pos.x + dir.x * 2.0, pos.y + dir.y * 2.0, pos.z + dir.z * 2.0);
            sub.setDeltaMovement(subVel);
            if (shooter != null) sub.getPersistentData().putUUID(com.yourname.radaraddon.campaign.CampaignCbcHits.SHOOTER, shooter);
            sub.getPersistentData().putLong("launch_ship", this.getPersistentData().getLong("launch_ship"));
            if (level().addFreshEntity(sub)) spawned++;
        }
        if (spawned == 0) {
            System.err.println("[雷达附属] 子母弹分裂失败：未生成任何子弹");
        }
        ExplosionSequence.cluster(level(), pos).triggerAll();
    }

    /**
     * 将局部向量（+Z 为前）旋转到以 targetAxis 为前。
     */
    private Vec3 rotateToAxis(Vec3 dir, Vec3 targetAxis) {
        Vec3 to = targetAxis.lengthSqr() > 1e-8 ? targetAxis.normalize() : new Vec3(0, 0, 1);
        Vec3 from = new Vec3(0, 0, 1);
        double dot = from.dot(to);
        if (dot > 0.9999) return dir;
        if (dot < -0.9999) {
            // 180°：绕 Y 翻转
            return new Vec3(-dir.x, dir.y, -dir.z);
        }
        Vec3 axis = from.cross(to);
        if (axis.lengthSqr() < 1e-8) return dir;
        axis = axis.normalize();
        double angle = Math.acos(Math.max(-1, Math.min(1, dot)));
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        Vec3 cross = axis.cross(dir);
        double kdot = axis.dot(dir);
        return new Vec3(
                dir.x * cos + cross.x * sin + axis.x * kdot * (1 - cos),
                dir.y * cos + cross.y * sin + axis.y * kdot * (1 - cos),
                dir.z * cos + cross.z * sin + axis.z * kdot * (1 - cos)
        );
    }

    /**
     * 从 RadarRegistry 中查找最近的有效雷达锁定。
     * 与 CannonMissileProjectile / GuidedShellProjectile 一致。
     */
    private long findNearestRadarLock() {
        if (!(level() instanceof ServerLevel sl)) return 0;
        Vec3 pos = this.position();
        double nearestDist = 300.0 * 300.0;
        long bestShipId = 0;

        for (var entry : RadarRegistry.getTrackingRadars(sl).entrySet()) {
            BlockPos bpos = entry.getKey();
            long shipId = entry.getValue();
            if (shipId == 0) continue;

            BlockEntity be = sl.getBlockEntity(bpos);
            boolean valid = false;
            if (TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity radar) {
                if (radar.isPowered() && radar.isLocked() && radar.getLockedShipId() == shipId) {
                    valid = true;
                }
            } else if (be instanceof AirborneRadarBlockEntity ar) {
                if (ar.isPowered() && ar.getLockedShipIds().contains(shipId)) {
                    valid = true;
                }
            } else if (be instanceof com.yourname.radaraddon.block.entity.SonarBlockEntity sonar) {
                if (sonar.isPowered() && sonar.isLocked() && sonar.getLockedShipId() == shipId) {
                    valid = true;
                }
            } else if (be instanceof com.yourname.radaraddon.block.entity.AIMissileBlockEntity launcher) {
                if (launcher.locksShip(shipId)) {
                    valid = true;
                }
            }
            if (valid) {
                Vec3 radarPos = VsShipCache.getRadarWorldPos(sl, bpos);
                double dist = pos.distanceToSqr(radarPos);
                if (dist < nearestDist) {
                    nearestDist = dist;
                    bestShipId = shipId;
                }
            }
        }
        return bestShipId;
    }

    @Override
    protected void detonate(Position position) {
        // 母弹未分裂就撞击时，直接分裂释放子炸弹
        split();
    }

    @Override
    public BlockState getRenderedBlockState() {
        BlockState state = RadarAddonMod.CLUSTER_MUNITION_BLOCK.get().defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            state = state.setValue(BlockStateProperties.FACING, Direction.NORTH);
        }
        return state;
    }

    @Nonnull
    @Override
    protected BigCannonFuzePropertiesComponent getFuzeProperties() {
        return this.getAllProperties().fuze();
    }

    @Nonnull
    @Override
    protected BigCannonProjectilePropertiesComponent getBigCannonProjectileProperties() {
        return this.getAllProperties().bigCannonProperties();
    }

    @Nonnull
    @Override
    public EntityDamagePropertiesComponent getDamageProperties() {
        return this.getAllProperties().damage();
    }

    @Nonnull
    @Override
    protected BallisticPropertiesComponent getBallisticProperties() {
        return this.getAllProperties().ballistics();
    }

    protected BigCannonCommonShellProperties getAllProperties() {
        BigCannonCommonShellProperties props = CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE.getPropertiesOf(this);
        if (props == null) {
            return new BigCannonCommonShellProperties(
                BallisticPropertiesComponent.DEFAULT,
                EntityDamagePropertiesComponent.DEFAULT,
                BigCannonProjectilePropertiesComponent.DEFAULT,
                BigCannonFuzePropertiesComponent.DEFAULT,
                ExplosionPropertiesComponent.DEFAULT
            );
        }
        return props;
    }
}
