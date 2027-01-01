package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.munitions.ExplosionSequence;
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
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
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

/** 有锁时在目标上方分裂。无锁或受干扰后只保留定时与触地分裂。 */
public class ClusterMunitionProjectile extends FuzedBigCannonProjectile {

    // === 分裂参数 ===
    private static final int GUIDANCE_DELAY_TICKS = 20;
    private static final int ARMING_TICKS = 30;
    /** 接近空爆点（目标上方）时分裂 */
    private static final double SPLIT_DISTANCE = 14.0;
    /** 智能空爆：目标中心上方高度 */
    private static final double AIRBURST_HEIGHT = 10.0;
    static final int SUB_COUNT = 8;
    static final double SPREAD_DEG = 24.0;
    private static final int MAX_LIFETIME_TICKS = 250;
    /** 无雷达锁定也定时空炸（须已过保险） */
    private static final int AIRBURST_TICKS = 90;
    private static final double MIN_ARM_DISTANCE = 24.0;
    static final double LATERAL_THRUST_COEFF = 0.045;
    static final double MAX_LATERAL_THRUST = 0.08;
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
            if (isRemoved()) return;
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

        if (tick > MAX_LIFETIME_TICKS) {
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
            split(position());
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

        if (CannonGuidanceJam.lost(this)) return;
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
        if (CannonGuidanceJam.breaksLock(sl, this, target)) return;
        Vec3 shipPos = target.predictedPos(level().getGameTime());
        Vec3 burstPos = airburstPoint(shipPos);
        Vec3 targetVel = target.vel();
        Vec3 vel = this.getDeltaMovement();
        double speed = vel.length();

        // 雷达锁定：制导到目标上方约 10 格的空爆点
        if (armed && pos.distanceTo(burstPos) < SPLIT_DISTANCE) {
            split(position());
            this.discard();
            return;
        }

        applyGuidanceThrust(burstPos, targetVel, vel, speed);
    }

    private static Vec3 airburstPoint(Vec3 shipCenter) {
        return shipCenter.add(0, AIRBURST_HEIGHT, 0);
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

    private void split(Vec3 pos) {
        if (level().isClientSide() || this.getPersistentData().getBoolean("did_split")) return;
        this.getPersistentData().putBoolean("did_split", true);

        // Convert before applying child offsets. A stale shipyard coordinate must not become
        // an independent flight ticket or a blast in the storage dimension.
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

        Vec3 aimDir = centerDir;
        long aimId = this.getPersistentData().getLong("target_ship");
        if (level() instanceof ServerLevel sl && !CannonGuidanceJam.lost(this)
                && aimId != 0 && aimId != this.getPersistentData().getLong("launch_ship")) {
            VsShipCache.CachedShip aim = VsShipCache.get(sl, aimId).orElse(null);
            if (aim != null && !CannonGuidanceJam.breaksLock(sl, this, aim)) {
                Vec3 toShip = aim.predictedPos(sl.getGameTime()).subtract(pos);
                if (toShip.lengthSqr() > 0.01) {
                    aimDir = toShip.normalize().scale(0.7).add(centerDir.scale(0.3)).normalize();
                }
            }
        }

        double spreadRad = Math.toRadians(SPREAD_DEG);
        int spawned = 0;
        for (int i = 0; i < SUB_COUNT; i++) {
            double theta = 2 * Math.PI * i / SUB_COUNT + (Math.random() - 0.5) * 0.2;
            double phi = spreadRad * Math.sqrt(Math.random());
            double sinPhi = Math.sin(phi);
            double cosPhi = Math.cos(phi);
            Vec3 local = new Vec3(sinPhi * Math.cos(theta), sinPhi * Math.sin(theta), cosPhi).normalize();
            Vec3 dir = rotateToAxis(local, aimDir);
            double subSpeed = speed * (0.9 + 0.25 * Math.random());
            Vec3 subVel = dir.scale(subSpeed);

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

            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, bpos);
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
    protected boolean onImpact(HitResult hit, AbstractCannonProjectile.ImpactResult result, ProjectileContext context) {
        if (super.onImpact(hit, result, context)) return true;
        if (level().isClientSide() || isRemoved() || hit == null) return false;
        split(hit.getLocation());
        return true;
    }

    @Override
    protected void detonate(Position position) {
        split(new Vec3(position.x(), position.y(), position.z()));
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
