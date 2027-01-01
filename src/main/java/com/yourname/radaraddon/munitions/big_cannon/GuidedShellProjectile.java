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
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;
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
 * 制导滑翔炮弹 —— 雷达锁定后无动力滑翔飞向目标。
 * 发射后前 1 秒（20 ticks）为纯弹道飞行，不制导。
 * 1 秒后启动推力制导：通过控制面产生垂直于速度方向的升力与侧力，
 * 炮弹因受力逐渐改变航向，而非直接瞬转速度方向。
 * 近炸引信 5 格触发。
 */
public class GuidedShellProjectile extends FuzedBigCannonProjectile {

    // === 制导延迟 ===
    private static final int GUIDANCE_DELAY_TICKS = 20;     // 发射后 1 秒才启动制导

    // === 推力制导参数（垂直于速度方向的控制面气动力） ===
    /** 侧向力系数：与速度 × 角速度成正比，控制转向灵敏度 */
    static final double LATERAL_THRUST_COEFF = 0.045;
    /** 每 tick 最大侧向力（限制转弯能力） */
    static final double MAX_LATERAL_THRUST = 0.08;
    /** 近炸距离 */
    private static final double DETONATION_RANGE = 5.0;
    /** 最低制导速度 */
    private static final double GUIDANCE_SPEED_MIN = 2.0;

    // 使用 MethodHandle.unreflectSpecial 获取 AbstractCannonProjectile 的 defineSynchedData/m_8097_ 的 invokespecial 调用。
    // 这样可以绕过编译器对 super.defineSynchedData() 的限制，同时避免 invokevirtual 导致的递归。
    private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
    // 反射获取 PROJECTILE_MASS，用于 defineSynchedData 完全失败时的 fallback 手动注册。
    private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

    static {
        MethodHandle mh = null;
        // 尝试获取 deobfuscated 的 defineSynchedData（RuntimeDeobf 已映射）
        try {
            Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                    .getDeclaredMethod("defineSynchedData");
            m.setAccessible(true);
            mh = MethodHandles.lookup().unreflectSpecial(m, GuidedShellProjectile.class);
        } catch (Throwable ignored) {
            // 尝试获取 obfuscated 的 m_8097_
            try {
                Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                        .getDeclaredMethod("m_8097_");
                m.setAccessible(true);
                mh = MethodHandles.lookup().unreflectSpecial(m, GuidedShellProjectile.class);
            } catch (Throwable e) {
                System.err.println("[雷达附属] 警告：无法获取 AbstractCannonProjectile.defineSynchedData 的 MethodHandle，" +
                        "炮弹发射时可能因缺少 PROJECTILE_MASS 而崩溃。错误：" + e.getMessage());
            }
        }
        CBC_DEFINE_SYNCHED_DATA = mh;

        // 获取 PROJECTILE_MASS EntityDataAccessor（用于 fallback）
        EntityDataAccessor<Integer> mass = null;
        try {
            for (Field f : rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && f.getType() == EntityDataAccessor.class) {
                    f.setAccessible(true);
                    EntityDataAccessor<?> accessor = (EntityDataAccessor<?>) f.get(null);
                    if (accessor != null && accessor.getSerializer() == EntityDataSerializers.INT) {
                        mass = (EntityDataAccessor<Integer>) accessor;
                        break; // AbstractCannonProjectile 中只有一个 INT 类型的 accessor
                    }
                }
            }
        } catch (Exception ignored) {
        }
        CBC_PROJECTILE_MASS = mass;
    }

    public GuidedShellProjectile(EntityType<? extends GuidedShellProjectile> type, Level level) {
        super(type, level);
    }

    /**
     * 覆盖 defineSynchedData，确保 PROJECTILE_MASS 被正确注册。
     * 由于编译器看不到 AbstractCannonProjectile 的 defineSynchedData 实现（obfuscated jar），
     * 这里使用 MethodHandle.unreflectSpecial 来模拟 super.defineSynchedData() 的 invokespecial 调用，
     * 直接调用 AbstractCannonProjectile 的 m_8097_/defineSynchedData，避免递归。
     */
    @Override
    protected void defineSynchedData() {
        if (CBC_DEFINE_SYNCHED_DATA != null) {
            try {
                CBC_DEFINE_SYNCHED_DATA.invoke(this);
            } catch (Throwable e) {
                throw new RuntimeException("Failed to call AbstractCannonProjectile.defineSynchedData via MethodHandle", e);
            }
        } else {
            // Fallback: 如果 MethodHandle 获取失败，尝试手动注册 PROJECTILE_MASS
            if (CBC_PROJECTILE_MASS != null) {
                try {
                    this.entityData.define(CBC_PROJECTILE_MASS, 0);
                } catch (IllegalArgumentException e) {
                    // 已经被注册过了，忽略
                }
            }
        }
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            tickGuidance();
            if (isRemoved()) return;
        }
        super.tick();
        if (!level().isClientSide() && level() instanceof ServerLevel sl) {
            int tick = this.getPersistentData().getInt("guidance_tick");
            if (tick > GUIDANCE_DELAY_TICKS && tick % 2 == 0) {
                BreadMunitionFx.shellTrail(sl, getX(), getY(), getZ());
            }
        }
    }

    private void tickGuidance() {
        int tick = this.getPersistentData().getInt("guidance_tick");
        tick++;
        this.getPersistentData().putInt("guidance_tick", tick);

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

        // 1. 初始化目标（从最近雷达锁定获取）
        if (CannonGuidanceJam.lost(this)) return;
        long shipId = this.getPersistentData().getLong("target_ship");
        if (shipId == 0) {
            shipId = findNearestRadarLock();
            if (shipId != 0) {
                this.getPersistentData().putLong("target_ship", shipId);
            } else {
                return;
            }
        }

        // 2. 获取目标位置和速度
        Optional<VsShipCache.CachedShip> opt = VsShipCache.get((ServerLevel) level(), shipId);
        if (opt.isEmpty()) {
            this.getPersistentData().remove("target_ship");
            return;
        }
        VsShipCache.CachedShip target = opt.get();
        if (CannonGuidanceJam.breaksLock((ServerLevel) level(), this, target)) return;
        // 当前船位（缓存时延补偿），拦截提前只在 applyGuidanceThrust 里算一次
        Vec3 targetPos = target.predictedPos(level().getGameTime());
        Vec3 targetVel = target.vel();
        Vec3 pos = this.position();
        vel = this.getDeltaMovement();
        speed = vel.length();

        // 3. 近炸引信（相对当前点）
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

        // 4. 延迟制导：前 1 秒纯弹道飞行，不施加任何制导力
        if (tick > GUIDANCE_DELAY_TICKS) {
            applyGuidanceThrust(targetPos, targetVel, vel, speed);
        }
    }

    /**
     * 推力制导：无动力滑翔弹的纯转向制导。
     *
     * 核心策略：
     *  1. 全程无动力 —— 只施加垂直于速度方向的侧向力，不加速
     *  2. 近距离直接追踪，远距离前置追踪（每 tick 重算）—— 避免过冲/卡提前点
     *  3. 侧向力 = speed × angularVelocity × coeff
     *  4. 保持速度大小不变
     */
    private void applyGuidanceThrust(Vec3 targetPos, Vec3 targetVel, Vec3 vel, double speed) {
        Vec3 pos = this.position();
        Vec3 toTarget = targetPos.subtract(pos);
        double dist = toTarget.length();
        if (dist < 0.001) return;

        Vec3 aimPos;
        if (dist < 30.0) {
            aimPos = targetPos;
        } else {
            aimPos = com.yourname.radaraddon.MissileGuidanceSystem.computeInterceptPoint(pos, Math.max(speed, GUIDANCE_SPEED_MIN) * 20.0, targetPos, targetVel);
        }

        // 2. 期望方向
        Vec3 toAim = aimPos.subtract(pos);
        Vec3 desiredDir = toAim.normalize();

        // 3. 当前方向
        Vec3 currentDir = speed > 0.001 ? vel.normalize() : new Vec3(0, 1, 0);

        // 4. 方向偏差（角速度）
        double dot = currentDir.dot(desiredDir);
        if (dot > 0.999) return; // 几乎完全对齐，无需修正

        double deviationAngle = Math.acos(Math.max(-1, Math.min(1, dot)));

        // 5. 计算侧向力方向（垂直于 currentDir，指向 desiredDir）
        Vec3 cross = currentDir.cross(desiredDir);
        if (cross.lengthSqr() < 0.0001) return;
        Vec3 turnAxis = cross.normalize();
        Vec3 lateralDir = turnAxis.cross(currentDir).normalize();

        // 6. 侧向力 = speed × angularVelocity × coeff
        // angularVelocity 用 deviationAngle 估算（每 tick 需要修正的角度）
        double lateralForce = speed * deviationAngle * LATERAL_THRUST_COEFF;
        lateralForce = Math.min(lateralForce, MAX_LATERAL_THRUST);

        // 7. 应用侧向力
        Vec3 newVel = vel.add(lateralDir.scale(lateralForce));

        // 8. 保持速度大小不变（全程无动力，只转向）
        double newSpeed = newVel.length();
        if (newSpeed > 0.001 && Math.abs(newSpeed - speed) > 0.001) {
            newVel = newVel.scale(speed / newSpeed);
        }

        this.setDeltaMovement(newVel);
    }

    /**
     * 从 RadarRegistry 中查找最近的有效雷达锁定。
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
        com.yourname.radaraddon.destruction.WeaponDestruction.atStorage(
                level(), this, position.x(), position.y(), position.z(), getAllProperties().explosion().explosivePower());
    }

    @Override
    public BlockState getRenderedBlockState() {
        BlockState state = RadarAddonMod.GUIDED_SHELL_BLOCK.get().defaultBlockState();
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
