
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

import com.yourname.radaraddon.bread.procedures.CloseMissileexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.CloseMissile1trailProcedure;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class Closemissile1tansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.CLOSEMISSILE_1.get());

	public Closemissile1tansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.CLOSEMISSILE_1TANSHE.get(), world);
	}

	public Closemissile1tansheEntity(EntityType<? extends Closemissile1tansheEntity> type, Level world) {
		super(type, world);
	}

	public Closemissile1tansheEntity(EntityType<? extends Closemissile1tansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public Closemissile1tansheEntity(EntityType<? extends Closemissile1tansheEntity> type, LivingEntity entity, Level world) {
		super(type, entity, world);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public ItemStack getItem() {
		return getPickupItem();
	}

	@Override
	protected ItemStack getPickupItem() {
		if (getType() == MianbaosModernwarfareModEntities.LIGHT_IR_A.get())
			return new ItemStack(MianbaosModernwarfareModItems.LIGHT_IR_A.get());
		return PROJECTILE_ITEM;
	}

	@Override
	protected void doPostHurtEffects(LivingEntity entity) {
		super.doPostHurtEffects(entity);
		entity.setArrowCount(entity.getArrowCount() - 1);
	}

	@Override
	public void onHitEntity(EntityHitResult entityHitResult) {
		if (com.yourname.radaraddon.AamDropSafe.isDud(this)
				|| com.yourname.radaraddon.AamDropSafe.inFreefall(this)) {
			super.onHitEntity(entityHitResult);
			return;
		}
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, entityHitResult.getLocation())) return;
		super.onHitEntity(entityHitResult);
		CloseMissileexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		if (com.yourname.radaraddon.AamDropSafe.isDud(this)) {
			super.onHitBlock(blockHitResult);
			return;
		}
		if (com.yourname.radaraddon.AamDropSafe.inFreefall(this)
				&& !com.yourname.radaraddon.BreadMissileVsSafety.stillInsideLaunchShip(this)) {
			com.yourname.radaraddon.AamDropSafe.tryBecomeDudBeforeEngine(this);
			super.onHitBlock(blockHitResult);
			return;
		}
		if (com.yourname.radaraddon.AamDropSafe.inFreefall(this)) {
			super.onHitBlock(blockHitResult);
			return;
		}
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, blockHitResult.getLocation())) return;
		super.onHitBlock(blockHitResult);
		CloseMissileexplodeProcedure.execute(this.level(), blockHitResult.getBlockPos().getX(), blockHitResult.getBlockPos().getY(), blockHitResult.getBlockPos().getZ(), this);
	}

	@Override
	public boolean shouldBeSaved() {
		return !com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this) && super.shouldBeSaved();
	}

	@Override
	public void tick() {
		com.yourname.radaraddon.AamDropSafe.ensureLaunchAttitudeBeforePhysics(this);
		// Only pre-existing logical rounds use the old pose writer. New launches follow the IR rail path.
		if (this.level().isClientSide()
				? com.yourname.radaraddon.munition.runtime.net.MunitionClientBridge.apply(this)
				: com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this)) return;
		super.tick();
		CloseMissile1trailProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (this.inGround) {
			if (com.yourname.radaraddon.AamDropSafe.handleInGroundTick(this))
				return;
			this.discard();
		}
	}

	public static Closemissile1tansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 1f, 30, 5);
	}

	public static Closemissile1tansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 1f, 30, 5);
	}

	public static Closemissile1tansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		Closemissile1tansheEntity entityarrow = new Closemissile1tansheEntity(MianbaosModernwarfareModEntities.CLOSEMISSILE_1TANSHE.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static Closemissile1tansheEntity shoot(LivingEntity entity, LivingEntity target) {
		Closemissile1tansheEntity entityarrow = new Closemissile1tansheEntity(MianbaosModernwarfareModEntities.CLOSEMISSILE_1TANSHE.get(), entity, entity.level());
		double dx = target.getX() - entity.getX();
		double dy = target.getY() + target.getEyeHeight() - 1.1;
		double dz = target.getZ() - entity.getZ();
		entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * 0.2F, dz, 1f * 2, 12.0F);
		entityarrow.setSilent(true);
		entityarrow.setBaseDamage(30);
		entityarrow.setKnockback(5);
		entityarrow.setCritArrow(false);
		entity.level().addFreshEntity(entityarrow);
		return entityarrow;
	}
}
