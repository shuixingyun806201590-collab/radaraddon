package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.procedures.SmokegrenadeexplodeProcedure;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class SmokelauncherammogoEntity extends AbstractArrow implements ItemSupplier {

	public SmokelauncherammogoEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO.get(), world);
		this.pickup = Pickup.DISALLOWED;
	}

	public SmokelauncherammogoEntity(EntityType<? extends SmokelauncherammogoEntity> type, Level world) {
		super(type, world);
		this.pickup = Pickup.DISALLOWED;
	}

	public SmokelauncherammogoEntity(EntityType<? extends SmokelauncherammogoEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
		this.pickup = Pickup.DISALLOWED;
	}

	public SmokelauncherammogoEntity(EntityType<? extends SmokelauncherammogoEntity> type, LivingEntity entity, Level world) {
		super(type, entity, world);
		this.pickup = Pickup.DISALLOWED;
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public ItemStack getItem() {
		return new ItemStack(MianbaosModernwarfareModItems.SMOKELAUNCHERAMMO.get());
	}

	@Override
	protected ItemStack getPickupItem() {
		return ItemStack.EMPTY;
	}

	@Override
	protected void doPostHurtEffects(LivingEntity entity) {
		super.doPostHurtEffects(entity);
		entity.setArrowCount(entity.getArrowCount() - 1);
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		if (BreadMissileVsSafety.isVsCollider(entity)) {
			return false;
		}
		return super.canHitEntity(entity);
	}

	@Override
	public void onHitEntity(EntityHitResult entityHitResult) {
		if (BreadMissileVsSafety.isVsCollider(entityHitResult.getEntity())) {
			return;
		}
		super.onHitEntity(entityHitResult);
		SmokegrenadeexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		BlockPos hit = blockHitResult.getBlockPos();
		var st = this.level().getBlockState(hit);
		if (st.getCollisionShape(this.level(), hit).isEmpty()) {
			nudgeAlongVelocity();
			this.inGround = false;
			return;
		}
		super.onHitBlock(blockHitResult);
		SmokegrenadeexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void tick() {
		long skip = BreadMissileVsSafety.launchShipId(this);
		boolean inShip = FireSpreadHandler.shouldPassThroughShips(
				this.level(), this.position(), this.getBoundingBox(), 0L)
				|| (skip != 0L && BreadMissileVsSafety.stillInsideLaunchShip(this));
		this.setNoPhysics(inShip);
		super.tick();
		if (inShip) {
			this.inGround = false;
		}
		this.getPersistentData().putDouble("bao", this.getPersistentData().getDouble("bao") + 1);
		int cap = 25;
		int aiLife = this.getPersistentData().getInt("ai_smoke_life");
		if (aiLife > 0) {
			// AI time fuse (AiMissileShip 40..100; GV-12 tanks: the flight time to an air burst over the aim point, about 20 ticks)
			cap = Math.max(4, Math.min(120, aiLife));
		}
		boolean sea = !inShip && (this.isInWater()
				|| this.getY() <= com.yourname.radaraddon.RadarSeaMask.seaLevel(this.level()) + 0.35);
		if (sea || this.getPersistentData().getDouble("bao") >= cap) {
			SmokegrenadeexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		}
	}

	private void nudgeAlongVelocity() {
		Vec3 v = this.getDeltaMovement();
		if (v.lengthSqr() < 1.0E-8) {
			return;
		}
		Vec3 n = v.normalize().scale(0.35);
		this.setPos(this.getX() + n.x, this.getY() + n.y, this.getZ() + n.z);
		this.inGround = false;
	}

	public static SmokelauncherammogoEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 1f, 5, 5);
	}

	public static SmokelauncherammogoEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 1f, 5, 5);
	}

	public static SmokelauncherammogoEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		SmokelauncherammogoEntity entityarrow = new SmokelauncherammogoEntity(MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		entityarrow.pickup = Pickup.DISALLOWED;
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static SmokelauncherammogoEntity shoot(LivingEntity entity, LivingEntity target) {
		SmokelauncherammogoEntity entityarrow = new SmokelauncherammogoEntity(MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO.get(), entity, entity.level());
		double dx = target.getX() - entity.getX();
		double dy = target.getY() + target.getEyeHeight() - 1.1;
		double dz = target.getZ() - entity.getZ();
		entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * 0.2F, dz, 1f * 2, 12.0F);
		entityarrow.setSilent(true);
		entityarrow.setBaseDamage(5);
		entityarrow.setKnockback(5);
		entityarrow.setCritArrow(false);
		entityarrow.pickup = Pickup.DISALLOWED;
		entity.level().addFreshEntity(entityarrow);
		return entityarrow;
	}
}
