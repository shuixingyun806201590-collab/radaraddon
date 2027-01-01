package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.ExplosionSequence;
import com.yourname.radaraddon.munitions.BreadMunitionFx;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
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

import javax.annotation.Nonnull;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Rocket-assisted projectile — secondary burn starts 0.8s after launch.
 */
public class RAPProjectile extends FuzedBigCannonProjectile {

    /** 发射后 0.8 秒开始二次推进（16 tick） */
    private static final int BOOST_START_TICKS = 16;
    static final int ROCKET_BURN_TICKS = 45;
    static final double THRUST_PER_TICK = 0.08;
    static final double MAX_ROCKET_SPEED = 6.5;
    private static final EntityDataAccessor<Boolean> BOOSTING =
            SynchedEntityData.defineId(RAPProjectile.class, EntityDataSerializers.BOOLEAN);

    private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
    private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

    static {
        MethodHandle mh = null;
        try {
            Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                    .getDeclaredMethod("defineSynchedData");
            m.setAccessible(true);
            mh = MethodHandles.lookup().unreflectSpecial(m, RAPProjectile.class);
        } catch (Throwable ignored) {
            try {
                Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                        .getDeclaredMethod("m_8097_");
                m.setAccessible(true);
                mh = MethodHandles.lookup().unreflectSpecial(m, RAPProjectile.class);
            } catch (Throwable e) {
                System.err.println("[雷达附属] 警告：无法获取 AbstractCannonProjectile.defineSynchedData 的 MethodHandle，"
                        + "RAP 弹发射时可能因缺少 PROJECTILE_MASS 而崩溃。错误：" + e.getMessage());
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

    public RAPProjectile(EntityType<? extends RAPProjectile> type, Level level) {
        super(type, level);
    }

    public boolean isBoosting() {
        return this.entityData.get(BOOSTING);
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
        this.entityData.define(BOOSTING, false);
    }

    @Override
    public void tick() {
        Vec3 motion = getDeltaMovement();
        if (motion.lengthSqr() > MAX_ROCKET_SPEED * MAX_ROCKET_SPEED) setDeltaMovement(motion.normalize().scale(MAX_ROCKET_SPEED));
        if (!level().isClientSide()) {
            tickRap();
            if (isRemoved()) return;
        } else if (isBoosting()) {
            // Client-side cruise trail so secondary burn is unmistakable
            var level = level();
            level.addParticle(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,
                    getX(), getY(), getZ(), 0, 0, 0);
            level.addParticle(net.minecraft.core.particles.ParticleTypes.FLAME,
                    getX(), getY(), getZ(), 0, 0, 0);
            if (tickCount % 2 == 0) {
                level.addParticle(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,
                        getX(), getY(), getZ(), 0, 0.02, 0);
            }
        }
        super.tick();
    }

    private void tickRap() {
        int tick = this.getPersistentData().getInt("rap_tick");
        tick++;
        this.getPersistentData().putInt("rap_tick", tick);

        Vec3 vel = this.getDeltaMovement();
        double speed = vel.length();

        // Stuck / impact self-detonate (does not rely on CBC fuze alone)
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

        if (tick < BOOST_START_TICKS) {
            return;
        }

        boolean rocketActive = this.getPersistentData().getBoolean("rap_rocket_active");
        int rocketTick = this.getPersistentData().getInt("rap_rocket_tick");

        if (!rocketActive) {
            rocketActive = true;
            this.getPersistentData().putBoolean("rap_rocket_active", true);
            this.entityData.set(BOOSTING, true);
            if (level() instanceof ServerLevel sl) {
                // Ignition flash + bread cruise-missile launch SFX
                BreadMunitionFx.cruiseBoostTrail(sl, getX(), getY(), getZ());
                BreadMunitionFx.cruiseBoostTrail(sl, getX(), getY(), getZ());
                playBreadCruiseSound(sl, 1.4f, 0.95f);
            }
        }

        if (rocketActive) {
            rocketTick++;
            this.getPersistentData().putInt("rap_rocket_tick", rocketTick);

            if (rocketTick <= ROCKET_BURN_TICKS) {
                if (speed > 0.001) {
                    Vec3 dir = vel.normalize();
                    // Extra forward kick on first frames so burn is obvious vs ballistic drag
                    double thrust = rocketTick <= 8 ? THRUST_PER_TICK * 1.3 : THRUST_PER_TICK;
                    Vec3 newVel = vel.add(dir.scale(thrust));
                    if (newVel.length() > MAX_ROCKET_SPEED) {
                        newVel = newVel.normalize().scale(MAX_ROCKET_SPEED);
                    }
                    this.setDeltaMovement(newVel);
                }
                if (level() instanceof ServerLevel sl) {
                    BreadMunitionFx.rapTrail(sl, getX(), getY(), getZ());
                    // Same loop SFX cruise missiles use while engine (fadongji) is burning
                    if (rocketTick == 1 || rocketTick % 15 == 0) {
                        playBreadCruiseSound(sl, 1.1f, 1.0f);
                    }
                }
            } else {
                this.entityData.set(BOOSTING, false);
            }
        }
    }

    /** Soft-dep: radaraddon:missile_launcher (cruise missile engine sound). */
    private void playBreadCruiseSound(ServerLevel sl, float volume, float pitch) {
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(
                new ResourceLocation(BreadMunitionFx.BREAD_MOD, "missile_launcher"));
        if (sound == null) {
            sound = ForgeRegistries.SOUND_EVENTS.getValue(
                    new ResourceLocation(BreadMunitionFx.BREAD_MOD, "missilelaunch"));
        }
        if (sound != null) {
            sl.playSound(null, getX(), getY(), getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
        }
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
        BlockState state = RadarAddonMod.RAP_BLOCK.get().defaultBlockState();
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
