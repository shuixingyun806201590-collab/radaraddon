
package com.yourname.radaraddon.bread.entity;

import net.minecraftforge.network.PlayMessages;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.api.distmarker.Dist;

import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.util.RandomSource;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.Packet;

import com.yourname.radaraddon.bread.procedures.Firebombfire_tanshe_workProcedure;
import com.yourname.radaraddon.bread.procedures.Firebombfire_tanshe_trailProcedure;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class FirebombfiretansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(Blocks.AIR);

	public FirebombfiretansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.FIREBOMBFIRETANSHE.get(), world);
	}

	public FirebombfiretansheEntity(EntityType<? extends FirebombfiretansheEntity> type, Level world) {
		super(type, world);
	}

	public FirebombfiretansheEntity(EntityType<? extends FirebombfiretansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public FirebombfiretansheEntity(EntityType<? extends FirebombfiretansheEntity> type, LivingEntity entity, Level world) {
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
	protected boolean canHitEntity(Entity entity) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.isVsCollider(entity)) {
			return false;
		}
		return super.canHitEntity(entity);
	}

	@Override
	public void onHitEntity(EntityHitResult entityHitResult) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.isVsCollider(entityHitResult.getEntity())) {
			return;
		}
		super.onHitEntity(entityHitResult);
		Firebombfire_tanshe_workProcedure.execute(entityHitResult.getEntity());
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		net.minecraft.core.BlockPos hit = blockHitResult.getBlockPos();
		com.yourname.radaraddon.fire.FireSpreadHandler.igniteOrFeed(this.level(), hit, blockHitResult.getDirection());
		com.yourname.radaraddon.fire.FireSpreadHandler.igniteAtWorld(this.level(), blockHitResult.getLocation(),
				this.getDeltaMovement(), com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(this));
		if (!this.level().isClientSide()) {
			this.discard();
		}
	}

	@Override
	public void tick() {
		super.tick();
		Firebombfire_tanshe_trailProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (this.inGround) {
			if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchInGround(this)) {
				return;
			}
			this.discard();
		}
	}

	public static FirebombfiretansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 0f, 0, 0);
	}

	public static FirebombfiretansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 0f, 0, 0);
	}

	public static FirebombfiretansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		FirebombfiretansheEntity entityarrow = new FirebombfiretansheEntity(MianbaosModernwarfareModEntities.FIREBOMBFIRETANSHE.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		entityarrow.setSecondsOnFire(100);
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static FirebombfiretansheEntity shoot(LivingEntity entity, LivingEntity target) {
		FirebombfiretansheEntity entityarrow = new FirebombfiretansheEntity(MianbaosModernwarfareModEntities.FIREBOMBFIRETANSHE.get(), entity, entity.level());
		double dx = target.getX() - entity.getX();
		double dy = target.getY() + target.getEyeHeight() - 1.1;
		double dz = target.getZ() - entity.getZ();
		entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * 0.2F, dz, 0f * 2, 12.0F);
		entityarrow.setSilent(true);
		entityarrow.setBaseDamage(0);
		entityarrow.setKnockback(0);
		entityarrow.setCritArrow(false);
		entityarrow.setSecondsOnFire(100);
		entity.level().addFreshEntity(entityarrow);
		return entityarrow;
	}
}
