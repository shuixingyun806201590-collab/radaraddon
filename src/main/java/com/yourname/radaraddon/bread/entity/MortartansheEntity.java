
package com.yourname.radaraddon.bread.entity;

import net.minecraftforge.network.PlayMessages;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.api.distmarker.Dist;

import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.util.RandomSource;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.Packet;

import com.yourname.radaraddon.bread.procedures.MortarammoexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.Mortar_tanshe_trailProcedure;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class MortartansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.MORTARAMMO.get());

	public MortartansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.MORTARTANSHE.get(), world);
	}

	public MortartansheEntity(EntityType<? extends MortartansheEntity> type, Level world) {
		super(type, world);
	}

	public MortartansheEntity(EntityType<? extends MortartansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public MortartansheEntity(EntityType<? extends MortartansheEntity> type, LivingEntity entity, Level world) {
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

	private static final String SIEGE_POWER = "radaraddon_siege_power";

	public boolean isSiegeRound() {
		return getPersistentData().contains(SIEGE_POWER);
	}

	public void setSiegePower(double power) {
		getPersistentData().putDouble(SIEGE_POWER, power);
	}

	// Handle tagged support rounds before arrow damage, fragmentation or terrain destruction.
	private boolean siegeImpact(Vec3 at) {
		if (!isSiegeRound()) return false;
		if (!isRemoved() && level() instanceof net.minecraft.server.level.ServerLevel sl) {
			float power = (float) getPersistentData().getDouble(SIEGE_POWER);
			sl.playSound(null,at.x,at.y,at.z,ModSounds.FRONT_IMPACT.get(),SoundSource.HOSTILE,.65f,1f);
			sl.playSound(null,at.x,at.y,at.z,ModSounds.FRONT_DEBRIS.get(),SoundSource.HOSTILE,.6f,1f);
			com.yourname.radaraddon.munitions.WeaponSpectacle.from(sl, at.x, at.y, at.z, this);
			if (power > 0 && power <= 1)
				sl.explode(this, at.x, at.y, at.z, power, Level.ExplosionInteraction.NONE);
			discard();
		}
		return true;
	}

	@Override
	public void onHitEntity(EntityHitResult entityHitResult) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, entityHitResult)) {
			return;
		}
		if (siegeImpact(entityHitResult.getLocation())) return;
		super.onHitEntity(entityHitResult);
		MortarammoexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, blockHitResult)) {
			return;
		}
		if (siegeImpact(blockHitResult.getLocation())) return;
		super.onHitBlock(blockHitResult);
		MortarammoexplodeProcedure.execute(this.level(), blockHitResult.getBlockPos().getX(), blockHitResult.getBlockPos().getY(), blockHitResult.getBlockPos().getZ(), this);
	}

	@Override
	public void tick() {
		if (tickCount >= 180 && isSiegeRound()) {
			discard();
			return;
		}
		if (isSiegeRound() && !level().isClientSide && getDeltaMovement().y < 0
				&& !getPersistentData().getBoolean("front_warned")) {
			getPersistentData().putBoolean("front_warned",true);
			level().playSound(null,getX(),getY(),getZ(),ModSounds.FRONT_INCOMING.get(),SoundSource.HOSTILE,.55f,1f);
		}
		super.tick();
		Mortar_tanshe_trailProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (this.inGround) {
			if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchInGround(this)) {
				return;
			}
			this.discard();
		}
	}

	public static MortartansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 1f, 20, 5);
	}

	public static MortartansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 1f, 20, 5);
	}

	public static MortartansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		MortartansheEntity entityarrow = new MortartansheEntity(MianbaosModernwarfareModEntities.MORTARTANSHE.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static MortartansheEntity shoot(LivingEntity entity, LivingEntity target) {
		MortartansheEntity entityarrow = new MortartansheEntity(MianbaosModernwarfareModEntities.MORTARTANSHE.get(), entity, entity.level());
		double dx = target.getX() - entity.getX();
		double dy = target.getY() + target.getEyeHeight() - 1.1;
		double dz = target.getZ() - entity.getZ();
		entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * 0.2F, dz, 1f * 2, 12.0F);
		entityarrow.setSilent(true);
		entityarrow.setBaseDamage(20);
		entityarrow.setKnockback(5);
		entityarrow.setCritArrow(false);
		entity.level().addFreshEntity(entityarrow);
		return entityarrow;
	}
}
