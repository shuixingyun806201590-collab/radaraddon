package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.ExplosionSequence;
import com.yourname.radaraddon.munitions.BreadMunitionFx;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.ShellExplosion;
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
 * 炮射导弹 —— 从 CBC 大炮发射，雷达制导，有动力飞行段。
 *
 * 与制导炮弹的区别：
 *  - 制导炮弹：无动力滑翔，用控制面侧力/升力逐渐转向
 *  - 炮射导弹：有动力段（10 秒），用角速度转向法，向目标做弧线加速
 *
 * 特性：
 *  - 发射后 1 秒（20 tick）纯弹道，不制导
 *  - 1 秒后启动 10 秒（200 tick）动力段，雷达制导
 *  - 角速度转向：计算当前航向与目标航向的夹角，按角速度转向 + 加速
 *  - 近炸引信 5 格
 */
public class CannonMissileProjectile extends FuzedBigCannonProjectile {

    // === 制导参数 ===
    private static final int GUIDANCE_DELAY_TICKS = 20;      // 1 秒延迟
    private static final int POWERED_FLIGHT_TICKS = 200;   // 10 秒动力段
    private static final int MAX_LIFETIME_TICKS = 300;       // 总寿命 15 秒

    // === 角速度制导参数 ===
    private static final double MAX_TURN_RATE_PER_TICK = 3.0; // 最大角速度（度/tick）
    private static final double MAX_TURN_RATE_RAD = Math.toRadians(MAX_TURN_RATE_PER_TICK);
    private static final double THRUST_PER_TICK = 0.06;       // 沿当前方向加速
    private static final double MAX_SPEED = 6.0;             // 世界默认2.5倍后300m/s；仅限制继续加速，不抹掉炮口惯性
    private static final double MAX_DIVE_ANGLE = 60.0;        // 最大俯冲角
    // === 近炸引信 ===
    private static final double DETONATION_RANGE = 5.0;
    private static final double GUIDANCE_SPEED_MIN = 2.0;

    // 使用 MethodHandle.unreflectSpecial
    private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
    private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

    static {
        MethodHandle mh = null;
        try {
            Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                    .getDeclaredMethod("defineSynchedData");
            m.setAccessible(true);
            mh = MethodHandles.lookup().unreflectSpecial(m, CannonMissileProjectile.class);
        } catch (Throwable ignored) {
            try {
                Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                        .getDeclaredMethod("m_8097_");
                m.setAccessible(true);
                mh = MethodHandles.lookup().unreflectSpecial(m, CannonMissileProjectile.class);
            } catch (Throwable e) {
                System.err.println("[雷达附属] 警告：无法获取 AbstractCannonProjectile.defineSynchedData 的 MethodHandle，"
                        + "导弹发射时可能因缺少 PROJECTILE_MASS 而崩溃。错误：" + e.getMessage());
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

    public CannonMissileProjectile(EntityType<? extends CannonMissileProjectile> type, Level level) {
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
            tickMissile();
            int tick = this.getPersistentData().getInt("missile_tick");
            if (tick > GUIDANCE_DELAY_TICKS && tick < GUIDANCE_DELAY_TICKS + POWERED_FLIGHT_TICKS
                    && tick % 2 == 0 && level() instanceof ServerLevel sl) {
                BreadMunitionFx.missileTrail(sl, getX(), getY(), getZ());
            }
        }
        super.tick();
    }

    private void tickMissile() {
        int tick = this.getPersistentData().getInt("missile_tick");
        tick++;
        this.getPersistentData().putInt("missile_tick", tick);

        // 速度为零保护：速度持续为零 1 秒（20 tick）后自毁
        Vec3 vel = this.getDeltaMovement();
        double speed = vel.length();
        if (speed < 0.05) {
            int stuck = this.getPersistentData().getInt("stuck_tick");
            stuck++;
            this.getPersistentData().putInt("stuck_tick", stuck);
            if (stuck >= 20) {
                detonate(this.position());
                this.discard();
                return;
            }
        } else {
            this.getPersistentData().putInt("stuck_tick", 0);
        }

        // 超时自毁
        if (tick > MAX_LIFETIME_TICKS) {
            detonate(position());
            this.discard();
            return;
        }

        // === 1. 雷达目标初始化 ===
        long shipId = this.getPersistentData().getLong("target_ship");
        if (shipId == 0) {
            shipId = findNearestRadarLock();
            if (shipId != 0) {
                this.getPersistentData().putLong("target_ship", shipId);
            } else {
                return; // 无雷达锁定，纯弹道
            }
        }

        Optional<VsShipCache.CachedShip> opt = VsShipCache.get((ServerLevel) level(), shipId);
        if (opt.isEmpty()) {
            this.getPersistentData().remove("target_ship");
            return;
        }
        VsShipCache.CachedShip target = opt.get();
        Vec3 targetPos = target.predictedPos(level().getGameTime());
        Vec3 targetVel = target.vel();
        Vec3 pos = this.position();
        vel = this.getDeltaMovement();
        speed = vel.length();

        // 近炸（相对当前点）
        double dist = pos.distanceTo(targetPos);
        if (dist < DETONATION_RANGE) {
            detonate(pos);
            this.discard();
            return;
        }
        if (dist < 15.0 && speed < 0.4) {
            detonate(pos);
            this.discard();
            return;
        }
        if (dist < 12.0 && speed > 0.01) {
            double closing = -vel.dot(targetPos.subtract(pos).normalize());
            if (closing < -0.5 && tick > 40) {
                detonate(pos);
                this.discard();
                return;
            }
        }

        // === 2. 制导延迟期：前 1 秒纯弹道，不做任何干预 ===
        if (tick <= GUIDANCE_DELAY_TICKS) {
            return;
        }

        // === 3. 动力段：10 秒有动力飞行，角速度制导 ===
        if (tick <= GUIDANCE_DELAY_TICKS + POWERED_FLIGHT_TICKS) {
            applyAngularGuidance(targetPos, targetVel, vel, speed);
        }
        // 动力段结束后：无动力滑翔，继续飞向目标（不再加速）
    }

    /**
     * 角速度制导法：有动力导弹转向。
     * 末段追当前点；中段每 tick 重算拦截点，避免卡在一次性提前坐标。
     */
    private void applyAngularGuidance(Vec3 targetPos, Vec3 targetVel, Vec3 vel, double speed) {
        Vec3 toTarget = targetPos.subtract(this.position());
        double dist = toTarget.length();
        if (dist < 0.001) return;

        Vec3 leadPos;
        if (dist < 30.0) {
            leadPos = targetPos;
        } else {
            leadPos = com.yourname.radaraddon.MissileGuidanceSystem.computeInterceptPoint(
                    this.position(), Math.max(speed, GUIDANCE_SPEED_MIN) * 20.0, targetPos, targetVel);
        }

        // 2. 期望方向
        Vec3 desiredDir = leadPos.subtract(this.position()).normalize();

        // 3. 俯冲角限制
        double minY = -Math.sin(Math.toRadians(MAX_DIVE_ANGLE));
        if (desiredDir.y < minY) {
            double horizontalLen = Math.sqrt(desiredDir.x * desiredDir.x + desiredDir.z * desiredDir.z);
            if (horizontalLen > 0.001) {
                double scale = Math.sqrt(1 - minY * minY) / horizontalLen;
                desiredDir = new Vec3(desiredDir.x * scale, minY, desiredDir.z * scale).normalize();
            }
        }

        // 4. 当前方向
        Vec3 currentDir = speed > 0.001 ? vel.normalize() : new Vec3(0, 1, 0);

        // 5. 计算角速度（夹角）
        double dot = currentDir.dot(desiredDir);
        dot = Math.max(-1.0, Math.min(1.0, dot));
        double angle = Math.acos(dot); // 0 ~ π

        // 6. 角速度限幅：每 tick 最多转 MAX_TURN_RATE_RAD
        double maxAngle = MAX_TURN_RATE_RAD;

        Vec3 newDir;
        if (angle < 0.001) {
            // 方向一致，不需要转向
            newDir = desiredDir;
        } else if (angle > Math.PI - 0.001) {
            // 几乎反向：选垂直轴旋转
            Vec3 arbitrary = Math.abs(currentDir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
            Vec3 perp = currentDir.cross(arbitrary).normalize();
            double cos = Math.cos(maxAngle);
            double sin = Math.sin(maxAngle);
            newDir = new Vec3(
                currentDir.x * cos + perp.x * sin,
                currentDir.y * cos + perp.y * sin,
                currentDir.z * cos + perp.z * sin
            ).normalize();
        } else {
            // 正常转向：按角速度限幅旋转
            double t = Math.min(1.0, maxAngle / angle);
            newDir = new Vec3(
                currentDir.x + (desiredDir.x - currentDir.x) * t,
                currentDir.y + (desiredDir.y - currentDir.y) * t,
                currentDir.z + (desiredDir.z - currentDir.z) * t
            ).normalize();
        }

        // 7. 沿新方向加速（矢量喷口转向）
        var tuning = com.yourname.radaraddon.flight.MissileTuning.get(this);
        double authoredCap = MAX_SPEED * tuning.speed();
        double motorDelta = Math.min(THRUST_PER_TICK * tuning.acceleration(), Math.max(0, authoredCap - speed));
        Vec3 newVel = newDir.scale(speed + motorDelta);

        // 8. 限制最大速度
        double maxSpeed = Math.max(speed, authoredCap);
        if (newVel.length() > maxSpeed) {
            newVel = newVel.normalize().scale(maxSpeed);
        }

        this.setDeltaMovement(newVel);
    }

    /**
     * 从 RadarRegistry 中查找最近的有效雷达锁定。
     * 与 GuidedShellProjectile 一致。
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
        if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(this, com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level(), new net.minecraft.world.phys.Vec3(position.x(),position.y(),position.z())), getAllProperties().explosion().explosivePower())) return;
        if (!level().isClientSide()) {
            WeaponSpectacle.from(level(), position.x(), position.y(), position.z(), this);
        }
        ExplosionSequence.standard(level(), new Vec3(position.x(), position.y(), position.z())).triggerAll();
        if (!level().isClientSide()) {
            level().playSound(null, position.x(), position.y(), position.z(), ModSounds.MISSILE_EXPLODE.get(), SoundSource.BLOCKS, 2.0f, 1.0f);
        }
        com.yourname.radaraddon.destruction.WeaponDestruction.atStorage(
                level(), this, position.x(), position.y(), position.z(), getAllProperties().explosion().explosivePower());
    }

    /**
     * Built-in contact fuze (see {@link CannonMissileFuze}). CBC calls this on every block and entity contact; a fuze
     * item that fires still wins. Returning true makes CBC remove the round next tick.
     */
    @Override
    protected boolean onImpact(HitResult hitResult, AbstractCannonProjectile.ImpactResult impactResult,
                               ProjectileContext projectileContext) {
        if (super.onImpact(hitResult, impactResult, projectileContext)) return true;
        if (level().isClientSide() || isRemoved() || hitResult == null) return false;
        int tick = this.getPersistentData().getInt("missile_tick");
        if (!CannonMissileFuze.contactArmed(tick)) {
            long dropped = com.yourname.radaraddon.destruction.DiagThrottle.allow("cannon_missile:contact_unarmed");
            if (dropped >= 0) RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,
                    "[CannonMissile] contact before arming tick=%d at=%.1f,%.1f,%.1f (+%d similar)",
                    tick, hitResult.getLocation().x, hitResult.getLocation().y, hitResult.getLocation().z, dropped));
            return false;
        }
        Vec3 at = hitResult.getLocation();
        detonate(at);
        return true;
    }

    @Override
    public BlockState getRenderedBlockState() {
        BlockState state = RadarAddonMod.CANNON_MISSILE_BLOCK.get().defaultBlockState();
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

