
package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class CountermeasureEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(Blocks.AIR);

	public CountermeasureEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.COUNTERMEASURE.get(), world);
		this.pickup = Pickup.DISALLOWED;
	}

	public CountermeasureEntity(EntityType<? extends CountermeasureEntity> type, Level world) {
		super(type, world);
		this.pickup = Pickup.DISALLOWED;
	}

	public CountermeasureEntity(EntityType<? extends CountermeasureEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
		this.pickup = Pickup.DISALLOWED;
	}

	public CountermeasureEntity(EntityType<? extends CountermeasureEntity> type, LivingEntity entity, Level world) {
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
		this.inGround = false;
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		BlockPos hit = blockHitResult.getBlockPos();
		var st = this.level().getBlockState(hit);
		if (!st.getCollisionShape(this.level(), hit).isEmpty()) {
			this.setDeltaMovement(this.getDeltaMovement().scale(0.15));
		} else {
			nudgeAlongVelocity();
		}
		this.inGround = false;
	}

	@Override
	public void tick() {
		if (!this.level().isClientSide() && this.level() instanceof net.minecraft.server.level.ServerLevel sl) {
			String type = com.yourname.radaraddon.guidance.aam.CountermeasureCloud.typeOf(this);
			com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.spawn(
					sl, this.position(), this.getDeltaMovement(), type,
					BreadMissileVsSafety.launchShipId(this));
			this.discard();
			return;
		}
		super.tick();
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

	public static CountermeasureEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 0f, 0, 0);
	}

	public static CountermeasureEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 0f, 0, 0);
	}

	public static CountermeasureEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		if (world instanceof net.minecraft.server.level.ServerLevel sl && entity != null) {
			Vec3 dir = entity.getViewVector(1);
			Vec3 vel = com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.shootVel(sl, dir, power * 2, 0);
			com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.spawn(sl, entity.getEyePosition(), vel,
					com.yourname.radaraddon.guidance.aam.CountermeasureCloud.TYPE_BOTH, 0L);
			return null;
		}
		return null;
	}

	public static CountermeasureEntity shoot(LivingEntity entity, LivingEntity target) {
		if (entity != null && entity.level() instanceof net.minecraft.server.level.ServerLevel sl && target != null) {
			double dx = target.getX() - entity.getX();
			double dy = target.getY() + target.getEyeHeight() - 1.1 - entity.getY();
			double dz = target.getZ() - entity.getZ();
			Vec3 dir = new Vec3(dx, dy + Math.hypot(dx, dz) * 0.2F, dz);
			Vec3 vel = com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.shootVel(sl, dir, 0f, 12.0F);
			com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.spawn(sl, entity.getEyePosition(), vel,
					com.yourname.radaraddon.guidance.aam.CountermeasureCloud.TYPE_BOTH, 0L);
		}
		return null;
	}
}
