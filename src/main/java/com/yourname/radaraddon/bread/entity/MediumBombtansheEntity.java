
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

import com.yourname.radaraddon.bread.procedures.MediumBombexplodeProcedure;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class MediumBombtansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.MEDIUM_BOMBITEM.get());

	public MediumBombtansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.MEDIUM_BOMBTANSHE.get(), world);
	}

	public MediumBombtansheEntity(EntityType<? extends MediumBombtansheEntity> type, Level world) {
		super(type, world);
	}

	public MediumBombtansheEntity(EntityType<? extends MediumBombtansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public MediumBombtansheEntity(EntityType<? extends MediumBombtansheEntity> type, LivingEntity entity, Level world) {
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
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, entityHitResult.getLocation())) return;
		super.onHitEntity(entityHitResult);
		MediumBombexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, blockHitResult.getLocation())) return;
		super.onHitBlock(blockHitResult);
		MediumBombexplodeProcedure.execute(this.level(), blockHitResult.getBlockPos().getX(), blockHitResult.getBlockPos().getY(), blockHitResult.getBlockPos().getZ(), this);
	}

	@Override
	public void tick() {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.entityTick(this)) return;
		com.yourname.radaraddon.munition.BombAero.before(this);
		super.tick();
		com.yourname.radaraddon.munition.BombAero.after(this, this.inGround);
		com.yourname.radaraddon.bread.BombFallAudio.tick(this);
		if (this.inGround) {
			if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchInGround(this)) return;
			this.discard();
		}
	}

	@Override
	public boolean shouldBeSaved() {
		return !com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this) && super.shouldBeSaved();
	}

	public static MediumBombtansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 0f, 40, 5);
	}

	public static MediumBombtansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 0f, 40, 5);
	}

	public static MediumBombtansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		MediumBombtansheEntity entityarrow = new MediumBombtansheEntity(MianbaosModernwarfareModEntities.MEDIUM_BOMBTANSHE.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static MediumBombtansheEntity shoot(LivingEntity entity, LivingEntity target) {
		MediumBombtansheEntity entityarrow = new MediumBombtansheEntity(MianbaosModernwarfareModEntities.MEDIUM_BOMBTANSHE.get(), entity, entity.level());
		double dx = target.getX() - entity.getX();
		double dy = target.getY() + target.getEyeHeight() - 1.1;
		double dz = target.getZ() - entity.getZ();
		entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * 0.2F, dz, 0f * 2, 12.0F);
		entityarrow.setSilent(true);
		entityarrow.setBaseDamage(40);
		entityarrow.setKnockback(5);
		entityarrow.setCritArrow(false);
		entity.level().addFreshEntity(entityarrow);
		return entityarrow;
	}
}
