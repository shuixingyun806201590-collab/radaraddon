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

/** 发射后滑行 20 tick，随后最多制导推进 100 tick，总寿命 200 tick。 */
public class CannonMissileProjectile extends FuzedBigCannonProjectile {

    // === 制导参数 ===
    private static final int GUIDANCE_DELAY_TICKS = 20;      // 1 秒延迟
    static final int POWERED_FLIGHT_TICKS = 100;
    static final int MAX_LIFETIME_TICKS = 200;

    // === 角速度制导参数 ===
    static final double MAX_TURN_RATE_PER_TICK = 1.5; // 最大角速度（度/tick）
    private static final double MAX_TURN_RATE_RAD = Math.toRadians(MAX_TURN_RATE_PER_TICK);
    static final double THRUST_PER_TICK = 0.045;       // 沿当前方向加速
    static final double MAX_SPEED = 3.6;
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
        Vec3 motion = getDeltaMovement();
        if (motion.lengthSqr() > MAX_SPEED * MAX_SPEED) setDeltaMovement(motion.normalize().scale(MAX_SPEED));
        if (!level().isClientSide()) {
            tickMissile();
            if (isRemoved()) return;
            int tick = this.getPersistentData().getInt("missile_tick");
            if (tick > GUIDANCE_DELAY_TICKS && tick <= GUIDANCE_DELAY_TICKS + POWERED_FLIGHT_TICKS
                    && tick % 2 == 0 && !CannonGuidanceJam.lost(this) && level() instanceof ServerLevel sl) {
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
        if (CannonGuidanceJam.lost(this)) return;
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
        if (CannonGuidanceJam.breaksLock((ServerLevel) level(), this, target)) return;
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

        // 动力段内才允许转向与加速。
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
        if (desiredDir.lengthSqr() < 1e-12) return;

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

        double dot = Math.max(-1.0, Math.min(1.0, currentDir.dot(desiredDir)));
        double angle = Math.acos(dot);
        double turn = Math.min(angle, MAX_TURN_RATE_RAD);
        Vec3 newDir = desiredDir;
        if (angle > turn) {
            Vec3 tangent = desiredDir.subtract(currentDir.scale(dot));
            if (tangent.lengthSqr() < 1e-12) {
                tangent = currentDir.cross(Math.abs(currentDir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
            }
            newDir = currentDir.scale(Math.cos(turn)).add(tangent.normalize().scale(Math.sin(turn)));
        }

        var tuning = com.yourname.radaraddon.flight.MissileTuning.get(this);
        double cap = MAX_SPEED * Math.min(1.0, tuning.speed());
        double powered = Math.min(cap, speed + THRUST_PER_TICK * Math.min(1.0, tuning.acceleration()));
        // 沿用 MissileFlightProfiles 的 3.6 档诱导阻力，以本拍实际转角占比计损。
        double load = turn / MAX_TURN_RATE_RAD;
        double drag = 0.0055 * powered * powered * load * load;
        Vec3 newVel = newDir.scale(powered - drag);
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

