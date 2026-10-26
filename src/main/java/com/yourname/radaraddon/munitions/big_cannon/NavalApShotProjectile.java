package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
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

/**
 * CBC 穿甲实心弹同款行为，外观用我们自己的模型。
 */
public class NavalApShotProjectile extends AbstractBigCannonProjectile {

	private static final MethodHandle CBC_DEFINE_SYNCHED_DATA =
			CbcSynchedData.hook(MethodHandles.lookup(), NavalApShotProjectile.class, "舰炮实心弹");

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
		CbcSynchedData.define(CBC_DEFINE_SYNCHED_DATA, this, this.entityData);
	}

	/** 入水：水柱表现（NG-D2），其余照 CBC。 */
	@Override
	protected boolean onImpactFluid(ProjectileContext projectileContext, BlockState blockState,
			net.minecraft.world.level.material.FluidState fluidState, net.minecraft.world.phys.Vec3 impactPos,
			BlockHitResult fluidHitResult) {
		if (!this.level().isClientSide()) {
			com.yourname.radaraddon.cannon.naval.NavalGunFx.splash(this.level(), this, impactPos, fluidState, true);
		}
		return super.onImpactFluid(projectileContext, blockState, fluidState, impactPos, fluidHitResult);
	}

	@Override
	public BlockState getRenderedBlockState() {
		return NavalFuzedShellProjectile.facingNorth(RadarAddonMod.NAVAL_AP_SHOT_BLOCK.get());
	}

	@Override
	protected AbstractCannonProjectile.ImpactResult calculateBlockPenetration(
			ProjectileContext projectileContext, BlockState state, BlockHitResult blockHitResult) {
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
