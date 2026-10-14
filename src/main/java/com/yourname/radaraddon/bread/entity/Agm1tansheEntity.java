
package com.yourname.radaraddon.bread.entity;

import net.minecraftforge.network.PlayMessages;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.api.distmarker.Dist;

import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.util.RandomSource;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.Packet;

import com.yourname.radaraddon.bread.procedures.AgmexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.Agm1trailProcedure;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class Agm1tansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.AGMMISSILE_1.get());

	public Agm1tansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.AGM_1TANSHE.get(), world);
	}

	public Agm1tansheEntity(EntityType<? extends Agm1tansheEntity> type, Level world) {
		super(type, world);
	}

	public Agm1tansheEntity(EntityType<? extends Agm1tansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public Agm1tansheEntity(EntityType<? extends Agm1tansheEntity> type, LivingEntity entity, Level world) {
		super(type, entity, world);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public ItemStack getItem() {
		return PROJECTILE_ITEM;
	}

	@Override
	protected ItemStack getPickupItem() {
		return PROJECTILE_ITEM;
	}

	@Override
	protected void doPostHurtEffects(LivingEntity entity) {
		super.doPostHurtEffects(entity);
		entity.setArrowCount(entity.getArrowCount() - 1);
	}

	@Override
	public void onHitEntity(EntityHitResult entityHitResult) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.shouldIgnoreImpact(this, entityHitResult)) {
			com.yourname.radaraddon.BreadMissileVsSafety.unstickLaunchCollision(this);
			return;
		}
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, entityHitResult.getLocation())) return;
		super.onHitEntity(entityHitResult);
		AgmexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.shouldIgnoreImpact(this, blockHitResult)) {
			com.yourname.radaraddon.BreadMissileVsSafety.unstickLaunchCollision(this);
			return;
		}
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, blockHitResult.getLocation())) return;
		if (!this.level().getFluidState(blockHitResult.getBlockPos()).isEmpty()) {
			com.yourname.radaraddon.BreadMissileVsSafety.unstickLaunchCollision(this);
			return;
		}
		super.onHitBlock(blockHitResult);
		AgmexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public boolean shouldBeSaved() {
		return !com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this) && super.shouldBeSaved();
	}

	@Override
	public void tick() {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.entityTick(this)) return;
		super.tick();
		Agm1trailProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (this.inGround) {
			if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchInGround(this)) return;
			if (com.yourname.radaraddon.BreadMissileVsSafety.isArmed(this)) {
				AgmexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
			} else {
				this.discard();
			}
		}
	}

	public static Agm1tansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 1f, 40, 5);
	}

	public static Agm1tansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 1f, 40, 5);
	}

	public static Agm1tansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		Agm1tansheEntity entityarrow = new Agm1tansheEntity(MianbaosModernwarfareModEntities.AGM_1TANSHE.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		if (!com.yourname.radaraddon.eo.OpticalWeaponService.defaultAgmBeforeSpawn(entityarrow, null)) {
			if (entity instanceof net.minecraft.server.level.ServerPlayer player) player.displayClientMessage(net.minecraft.network.chat.Component.literal("AGM 成像弹需要在挂架导引头视角完成截获后发射"), true);
			return null;
		}
		if (!world.addFreshEntity(entityarrow)) return null;
		return entityarrow;
	}

	public static Agm1tansheEntity shoot(LivingEntity entity, LivingEntity target) {
		Agm1tansheEntity entityarrow = new Agm1tansheEntity(MianbaosModernwarfareModEntities.AGM_1TANSHE.get(), entity, entity.level());
		double dx = target.getX() - entity.getX();
		double dy = target.getY() + target.getEyeHeight() - 1.1;
		double dz = target.getZ() - entity.getZ();
		entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * 0.2F, dz, 1f * 2, 12.0F);
		entityarrow.setSilent(true);
		entityarrow.setBaseDamage(40);
		entityarrow.setKnockback(5);
		entityarrow.setCritArrow(false);
		if (!com.yourname.radaraddon.eo.OpticalWeaponService.defaultAgmBeforeSpawn(entityarrow, null)) {
			if (entity instanceof net.minecraft.server.level.ServerPlayer player) player.displayClientMessage(net.minecraft.network.chat.Component.literal("AGM 成像弹需要在挂架导引头视角完成截获后发射"), true);
			return null;
		}
		if (!entity.level().addFreshEntity(entityarrow)) return null;
		return entityarrow;
	}
}
