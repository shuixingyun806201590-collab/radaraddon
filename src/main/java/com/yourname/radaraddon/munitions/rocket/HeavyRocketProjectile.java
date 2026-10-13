package com.yourname.radaraddon.munitions.rocket;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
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

import javax.annotation.Nonnull;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * 重型火箭弹实体 — 3段组装，推力飞行，高爆弹头。
 * 继承 FuzedBigCannonProjectile 以复用 CBC 的碰撞/爆炸/物理框架。
 */
public class HeavyRocketProjectile extends FuzedBigCannonProjectile {

    private static final int GUIDANCE_DELAY_TICKS = 20;
    private static final int MAX_LIFETIME_TICKS = 600;

    private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
    private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

    static {
        MethodHandle mh = null;
        try {
            Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                    .getDeclaredMethod("defineSynchedData");
            m.setAccessible(true);
            mh = MethodHandles.lookup().unreflectSpecial(m, HeavyRocketProjectile.class);
        } catch (Throwable ignored) {
            try {
                Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                        .getDeclaredMethod("m_8097_");
                m.setAccessible(true);
                mh = MethodHandles.lookup().unreflectSpecial(m, HeavyRocketProjectile.class);
            } catch (Throwable e) {
                System.err.println("[RadarAddon] HeavyRocket defineSynchedData MethodHandle failed: " + e.getMessage());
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
                        @SuppressWarnings("unchecked")
                        EntityDataAccessor<Integer> cast = (EntityDataAccessor<Integer>) accessor;
                        mass = cast;
                        break;
                    }
                }
            }
        } catch (Exception ignored) {}
        CBC_PROJECTILE_MASS = mass;
    }

    public HeavyRocketProjectile(EntityType<? extends HeavyRocketProjectile> type, Level level) {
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
        } else if (CBC_PROJECTILE_MASS != null) {
            try {
                this.entityData.define(CBC_PROJECTILE_MASS, 0);
            } catch (IllegalArgumentException ignored) {}
        }
    }

    @Override
    public BlockState getRenderedBlockState() {
        BlockState state = com.yourname.radaraddon.RadarAddonMod.ROCKET_WARHEAD_BLOCK.get().defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            state = state.setValue(BlockStateProperties.FACING, Direction.NORTH);
        }
        return state;
    }

    @Override
    protected void detonate(Position position) {
        if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(this, com.yourname.radaraddon.destruction.BlastWorldPoint.fromStorage(level(), new net.minecraft.world.phys.Vec3(position.x(),position.y(),position.z())).value(), getAllProperties().explosion().explosivePower())) return;
        if (!level().isClientSide()) {
            com.yourname.radaraddon.munitions.WeaponSpectacle.from(
                    level(), position.x(), position.y(), position.z(), this);
            float power = getAllProperties().explosion().explosivePower();
            com.yourname.radaraddon.destruction.WeaponDestruction.atStorage(level(), this, position.x(), position.y(), position.z(), power);
        }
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

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            tickRocket();
        }
        super.tick();
    }

    private void tickRocket() {
        int tick = getPersistentData().getInt("rocket_tick");
        tick++;
        getPersistentData().putInt("rocket_tick", tick);

        if (tick > MAX_LIFETIME_TICKS) {
            detonate(position());
            discard();
            return;
        }

        Vec3 vel = getDeltaMovement();
        if (vel.length() < 0.05) {
            int stuck = getPersistentData().getInt("stuck_tick");
            stuck++;
            getPersistentData().putInt("stuck_tick", stuck);
            if (stuck >= 20) {
                detonate(position());
                discard();
                return;
            }
        } else {
            getPersistentData().putInt("stuck_tick", 0);
        }

        if (tick <= GUIDANCE_DELAY_TICKS) return;

        int fuel = getPersistentData().getInt("fuel");
        if (fuel > 0) {
            float burnRate = getPersistentData().getFloat("burn_rate");
            fuel -= (int) burnRate;
            if (fuel < 0) fuel = 0;
            getPersistentData().putInt("fuel", fuel);

            float thrust = getPersistentData().getFloat("thrust");
            float addedGravity = getPersistentData().getFloat("added_gravity");

            double speed = vel.length();
            if (speed > 0.001) {
                Vec3 dir = vel.normalize();
                Vec3 thrustVec = dir.scale(thrust * 0.05);
                setDeltaMovement(vel.add(thrustVec).add(0, addedGravity, 0));
            }
        }
    }
}
