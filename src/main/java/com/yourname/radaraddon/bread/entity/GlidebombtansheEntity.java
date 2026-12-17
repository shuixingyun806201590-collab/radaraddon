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

import com.yourname.radaraddon.bread.procedures.GlideBombexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.Glide_bomb_trailProcedure;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class GlidebombtansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.GLIDEBOMBITEM.get());

	public GlidebombtansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.GLIDEBOMBTANSHE.get(), world);
	}

	public GlidebombtansheEntity(EntityType<? extends GlidebombtansheEntity> type, Level world) {
		super(type, world);
	}

	public GlidebombtansheEntity(EntityType<? extends GlidebombtansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public GlidebombtansheEntity(EntityType<? extends GlidebombtansheEntity> type, LivingEntity entity, Level world) {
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
		GlideBombexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(this, blockHitResult.getLocation())) return;
		super.onHitBlock(blockHitResult);
		GlideBombexplodeProcedure.execute(this.level(), blockHitResult.getBlockPos().getX(), blockHitResult.getBlockPos().getY(), blockHitResult.getBlockPos().getZ(), this);
	}

	@Override
	public void tick() {
		if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.entityTick(this)) return;
		boolean measure = !level().isClientSide;
		long start = measure ? System.nanoTime() : 0;
		super.tick();
		com.yourname.radaraddon.bread.BombFallAudio.tick(this);
		long trail = measure ? System.nanoTime() : 0;
		Glide_bomb_trailProcedure.execute(this);
		if (measure) com.yourname.radaraddon.munition.BombTickCost.GLIDE.entity(level(), start, trail);
		if (this.inGround) {
			if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchInGround(this)) return;
			this.discard();
		}
	}

	@Override
	public boolean shouldBeSaved() {
		return !com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this) && super.shouldBeSaved();
	}

	public static GlidebombtansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 1f, 5, 5);
	}

	public static GlidebombtansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 1f, 5, 5);
	}

	public static GlidebombtansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		GlidebombtansheEntity entityarrow = new GlidebombtansheEntity(MianbaosModernwarfareModEntities.GLIDEBOMBTANSHE.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static GlidebombtansheEntity shoot(LivingEntity entity, LivingEntity target) {
		GlidebombtansheEntity entityarrow = new GlidebombtansheEntity(MianbaosModernwarfareModEntities.GLIDEBOMBTANSHE.get(), entity, entity.level());
		double dx = target.getX() - entity.getX();
		double dy = target.getY() + target.getEyeHeight() - 1.1;
		double dz = target.getZ() - entity.getZ();
		entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * 0.2F, dz, 1f * 2, 12.0F);
		entityarrow.setSilent(true);
		entityarrow.setBaseDamage(5);
		entityarrow.setKnockback(5);
		entityarrow.setCritArrow(false);
		entity.level().addFreshEntity(entityarrow);
		return entityarrow;
	}
}
