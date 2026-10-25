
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

import com.yourname.radaraddon.bread.procedures.Rocket_trailProcedure;
import com.yourname.radaraddon.bread.procedures.Rocket_explodeProcedure;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class RocketstanshewuEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.ROCKETS.get());

	public RocketstanshewuEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.ROCKETSTANSHEWU.get(), world);
		rocketInit();
	}

	public RocketstanshewuEntity(EntityType<? extends RocketstanshewuEntity> type, Level world) {
		super(type, world);
		rocketInit();
	}

	public RocketstanshewuEntity(EntityType<? extends RocketstanshewuEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
		rocketInit();
	}

	public RocketstanshewuEntity(EntityType<? extends RocketstanshewuEntity> type, LivingEntity entity, Level world) {
		super(type, entity, world);
		rocketInit();
	}

	private void rocketInit() {
		this.setNoGravity(true);
		this.pickup = Pickup.DISALLOWED;
	}

	/** A ground-attack AI rocket never hits another from the same salvo (MunitionAirburst.sameSalvo); everything else as before. */
	@Override
	protected boolean canHitEntity(net.minecraft.world.entity.Entity target) {
		if (this.getPersistentData().getBoolean(com.yourname.radaraddon.combat.MunitionAirburst.NBT_GA_ROCKET)
				&& com.yourname.radaraddon.combat.MunitionAirburst.sameSalvo(target, com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(this))) {
			return false;
		}
		return super.canHitEntity(target);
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
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, entityHitResult.getLocation())) return;
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, entityHitResult)) {
			return;
		}
		super.onHitEntity(entityHitResult);
		Rocket_explodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, blockHitResult.getLocation())) return;
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, blockHitResult)) {
			return;
		}
		super.onHitBlock(blockHitResult);
		Rocket_explodeProcedure.execute(this.level(), blockHitResult.getBlockPos().getX(), blockHitResult.getBlockPos().getY(), blockHitResult.getBlockPos().getZ(), this);
	}

	@Override
	protected float getWaterInertia() {
		return 0.97F;
	}

	@Override
	public void tick() {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.entityTick(this)) {
			return;
		}
		this.setNoGravity(true);
		super.tick();
		if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(this.level())) {
			return;
		}
		Rocket_trailProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (this.inGround)
			this.discard();
	}

	@Override
	public boolean shouldBeSaved() {
		return !com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this) && super.shouldBeSaved();
	}

	public static RocketstanshewuEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 1f, 20, 10);
	}

	public static RocketstanshewuEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 1f, 20, 10);
	}

	public static RocketstanshewuEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		RocketstanshewuEntity entityarrow = new RocketstanshewuEntity(MianbaosModernwarfareModEntities.ROCKETSTANSHEWU.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		entityarrow.setSecondsOnFire(100);
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static RocketstanshewuEntity shoot(LivingEntity entity, LivingEntity target) {
		RocketstanshewuEntity entityarrow = new RocketstanshewuEntity(MianbaosModernwarfareModEntities.ROCKETSTANSHEWU.get(), entity, entity.level());
		double dx = target.getX() - entity.getX();
		double dy = target.getY() + target.getEyeHeight() - 1.1;
		double dz = target.getZ() - entity.getZ();
		entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * 0.2F, dz, 1f * 2, 12.0F);
		entityarrow.setSilent(true);
		entityarrow.setBaseDamage(20);
		entityarrow.setKnockback(10);
		entityarrow.setCritArrow(false);
		entityarrow.setSecondsOnFire(100);
		entity.level().addFreshEntity(entityarrow);
		return entityarrow;
	}
}
