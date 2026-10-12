package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonProjectilePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.InertBigCannonProjectileProperties;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.EntityDamagePropertiesComponent;

import javax.annotation.Nonnull;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * CBC 穿甲实心弹同款行为，外观用我们自己的模型。
 */
public class NavalApShotProjectile extends AbstractBigCannonProjectile {

	private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
	private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

	static {
		MethodHandle mh = null;
		try {
			Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
					.getDeclaredMethod("defineSynchedData");
			m.setAccessible(true);
			mh = MethodHandles.lookup().unreflectSpecial(m, NavalApShotProjectile.class);
		} catch (Throwable ignored) {
			try {
				Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
						.getDeclaredMethod("m_8097_");
				m.setAccessible(true);
				mh = MethodHandles.lookup().unreflectSpecial(m, NavalApShotProjectile.class);
			} catch (Throwable e) {
				System.err.println("[雷达附属] 舰炮实心弹无法挂钩 AbstractCannonProjectile.defineSynchedData: " + e.getMessage());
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
		} catch (Exception ignored) {
		}
		CBC_PROJECTILE_MASS = mass;
	}

	public NavalApShotProjectile(EntityType<? extends NavalApShotProjectile> type, Level level) {
		super(type, level);
	}

	@Override
	public void tick() {
		super.tick();
		NavalShellTrailGate.tickClient(this);
	}

	@Override
	protected void defineSynchedData() {
		if (CBC_DEFINE_SYNCHED_DATA != null) {
			try {
				CBC_DEFINE_SYNCHED_DATA.invoke(this);
			} catch (Throwable e) {
				throw new RuntimeException("Failed to call AbstractCannonProjectile.defineSynchedData", e);
			}
		} else if (CBC_PROJECTILE_MASS != null) {
			try {
				this.entityData.define(CBC_PROJECTILE_MASS, 0);
			} catch (IllegalArgumentException ignored) {
			}
		}
	}

	@Override
	public BlockState getRenderedBlockState() {
		return NavalFuzedShellProjectile.facingNorth(RadarAddonMod.NAVAL_AP_SHOT_BLOCK.get());
	}

	@Override
	protected AbstractCannonProjectile.ImpactResult calculateBlockPenetration(
			ProjectileContext projectileContext, BlockState state, BlockHitResult blockHitResult) {
		if (NavalApImpact.tryMagazine(this, state, blockHitResult)) {
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
		}
		AbstractCannonProjectile.ImpactResult raw = NavalApImpact.apply(
				this,
				this.getForces(this.position(), this.getDeltaMovement()),
				this.canHitSurface(),
				this.getBallisticProperties(),
				projectileContext,
				state,
				blockHitResult);
		boolean extra = this.onImpact(blockHitResult, raw, projectileContext);
		return new AbstractCannonProjectile.ImpactResult(raw.kinematics(), raw.shouldRemove() || extra);
	}

	@Nonnull
	@Override
	public EntityDamagePropertiesComponent getDamageProperties() {
		return this.getAllProperties().damage();
	}

	@Nonnull
	@Override
	protected BigCannonProjectilePropertiesComponent getBigCannonProjectileProperties() {
		return this.getAllProperties().bigCannonProperties();
	}

	@Nonnull
	@Override
	protected BallisticPropertiesComponent getBallisticProperties() {
		return this.getAllProperties().ballistics();
	}

	protected InertBigCannonProjectileProperties getAllProperties() {
		InertBigCannonProjectileProperties props = CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE
				.getPropertiesOf(this);
		if (props == null) {
			return new InertBigCannonProjectileProperties(
					BallisticPropertiesComponent.DEFAULT,
					EntityDamagePropertiesComponent.DEFAULT,
					BigCannonProjectilePropertiesComponent.DEFAULT);
		}
		return props;
	}
}
