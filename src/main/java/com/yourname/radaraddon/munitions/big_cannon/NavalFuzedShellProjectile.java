package com.yourname.radaraddon.munitions.big_cannon;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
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

/**
 * 舰炮榴弹公共逻辑（CBC 同款引爆）。顶层类，禁止内部类。
 */
public abstract class NavalFuzedShellProjectile extends FuzedBigCannonProjectile {

	private static final MethodHandle CBC_DEFINE_SYNCHED_DATA =
			CbcSynchedData.hook(MethodHandles.lookup(), NavalFuzedShellProjectile.class, "舰炮榴弹");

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
		CbcSynchedData.define(CBC_DEFINE_SYNCHED_DATA, this, this.entityData);
	}

	/** 终端效果档。HE 默认；AP 弹改舱内爆。核弹自己 override detonate，不走这里。 */
	protected NavalWarheadKind warheadKind() {
		return NavalWarheadKind.HE;
	}

	/** 唯一终端入口：{@link NavalWarhead}（方块破坏、实体伤害、AI 扣血、冲量各一次）。 */
	@Override
	protected void detonate(Position position) {
		if (this.level() instanceof ServerLevel sl) {
			NavalWarhead.detonate(sl, this, position, this.warheadKind());
		}
	}

	/** 入水：水柱表现（NG-D2），其余照 CBC。 */
	@Override
	protected boolean onImpactFluid(ProjectileContext projectileContext, BlockState blockState,
			net.minecraft.world.level.material.FluidState fluidState, net.minecraft.world.phys.Vec3 impactPos,
			BlockHitResult fluidHitResult) {
		if (!this.level().isClientSide()) {
			com.yourname.radaraddon.cannon.naval.NavalGunFx.splash(this.level(), this, impactPos, fluidState, this instanceof NavalApShellProjectile);
		}
		return super.onImpactFluid(projectileContext, blockState, fluidState, impactPos, fluidHitResult);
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
