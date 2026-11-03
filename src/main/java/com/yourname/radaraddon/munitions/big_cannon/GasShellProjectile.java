package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.GasCloudTracker;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.server.level.ServerLevel;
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
 * 毒气弹：引信引爆后释放持续毒雾（面包 gassmoke + GAS 效果），并对 TAOV AI 船扣血。
 */
public class GasShellProjectile extends FuzedBigCannonProjectile {

	private static final int ARMING_TICKS = 20;

	private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
	private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

	static {
		MethodHandle mh = null;
		try {
			Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
					.getDeclaredMethod("defineSynchedData");
			m.setAccessible(true);
			mh = MethodHandles.lookup().unreflectSpecial(m, GasShellProjectile.class);
		} catch (Throwable ignored) {
			try {
				Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
						.getDeclaredMethod("m_8097_");
				m.setAccessible(true);
				mh = MethodHandles.lookup().unreflectSpecial(m, GasShellProjectile.class);
			} catch (Throwable e) {
				System.err.println("[雷达附属] 警告：无法获取 AbstractCannonProjectile.defineSynchedData，毒气弹可能缺 PROJECTILE_MASS。"
						+ e.getMessage());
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

	public GasShellProjectile(EntityType<? extends GasShellProjectile> type, Level level) {
		super(type, level);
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
	public void tick() {
		if (!level().isClientSide() && level() instanceof ServerLevel sl) {
			rememberLaunch(sl);
			int tick = this.getPersistentData().getInt("gas_arm");
			this.getPersistentData().putInt("gas_arm", tick + 1);
		}
		super.tick();
	}

	private void rememberLaunch(ServerLevel sl) {
		if (this.getPersistentData().contains("launch_ship")) {
			return;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, BlockPos.containing(this.position()));
		this.getPersistentData().putLong("launch_ship", ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L);
		this.getPersistentData().putDouble("spawn_x", getX());
		this.getPersistentData().putDouble("spawn_y", getY());
		this.getPersistentData().putDouble("spawn_z", getZ());
	}

	private boolean armed() {
		return this.getPersistentData().getInt("gas_arm") >= ARMING_TICKS;
	}

	@Override
	protected void detonate(Position position) {
		if (this.getPersistentData().getBoolean("gas_triggered")) {
			return;
		}
		if (level() instanceof ServerLevel sl) {
			rememberLaunch(sl);
			if (!armed()) {
				com.yourname.radaraddon.destruction.TerminalDiag.declined(this, "gas_shell_unarmed", new Vec3(position.x(), position.y(), position.z()));
				return;
			}
			this.getPersistentData().putBoolean("gas_triggered", true);
			Vec3 pos = new Vec3(position.x(), position.y(), position.z());
			sl.explode(this, pos.x, pos.y, pos.z, 1.2f, false, Level.ExplosionInteraction.NONE);
			GasCloudTracker.start(sl, pos, this);
		}
		this.discard();
	}

	@Override
	public BlockState getRenderedBlockState() {
		BlockState state = RadarAddonMod.GAS_SHELL_BLOCK.get().defaultBlockState();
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
