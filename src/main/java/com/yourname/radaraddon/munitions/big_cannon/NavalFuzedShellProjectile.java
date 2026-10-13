package com.yourname.radaraddon.munitions.big_cannon;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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
 * 舰炮榴弹公共逻辑（CBC 同款引爆）。顶层类，禁止内部类。
 */
public abstract class NavalFuzedShellProjectile extends FuzedBigCannonProjectile {

	private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
	private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

	static {
		MethodHandle mh = null;
		try {
			Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
					.getDeclaredMethod("defineSynchedData");
			m.setAccessible(true);
			mh = MethodHandles.lookup().unreflectSpecial(m, NavalFuzedShellProjectile.class);
		} catch (Throwable ignored) {
			try {
				Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
						.getDeclaredMethod("m_8097_");
				m.setAccessible(true);
				mh = MethodHandles.lookup().unreflectSpecial(m, NavalFuzedShellProjectile.class);
			} catch (Throwable e) {
				System.err.println("[雷达附属] 舰炮榴弹无法挂钩 AbstractCannonProjectile.defineSynchedData: " + e.getMessage());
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

	protected NavalFuzedShellProjectile(EntityType<? extends FuzedBigCannonProjectile> type, Level level) {
		super(type, level);
	}

	protected abstract Block renderBlock();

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
	protected void detonate(Position position) {
        if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(this, com.yourname.radaraddon.destruction.BlastWorldPoint.fromStorage(level(), new net.minecraft.world.phys.Vec3(position.x(),position.y(),position.z())).value(), getAllProperties().explosion().explosivePower())) return;
		com.yourname.radaraddon.destruction.WeaponDestruction.atStorage(
                level(), this, position.x(), position.y(), position.z(), getAllProperties().explosion().explosivePower());
	}

	@Override
	public BlockState getRenderedBlockState() {
		return facingNorth(this.renderBlock());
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
		BigCannonCommonShellProperties props = CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
				.getPropertiesOf(this);
		if (props == null) {
			return new BigCannonCommonShellProperties(
					BallisticPropertiesComponent.DEFAULT,
					EntityDamagePropertiesComponent.DEFAULT,
					BigCannonProjectilePropertiesComponent.DEFAULT,
					BigCannonFuzePropertiesComponent.DEFAULT,
					ExplosionPropertiesComponent.DEFAULT);
		}
		return props;
	}

	static BlockState facingNorth(Block block) {
		BlockState state = block.defaultBlockState();
		if (state.hasProperty(BlockStateProperties.FACING)) {
			state = state.setValue(BlockStateProperties.FACING, Direction.NORTH);
		}
		return state;
	}
}
