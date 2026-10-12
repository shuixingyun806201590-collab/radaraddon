package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.procedures.FarRocketLaserGuide;
import com.yourname.radaraddon.bread.procedures.FarRocketexplodeProcedure;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class FarrocketlaserguidedtansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.FARROCKETLASERGUIDED.get());

	public FarrocketlaserguidedtansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.FARROCKETLASERGUIDEDTANSHE.get(), world);
	}

	public FarrocketlaserguidedtansheEntity(EntityType<? extends FarrocketlaserguidedtansheEntity> type, Level world) {
		super(type, world);
	}

	public FarrocketlaserguidedtansheEntity(EntityType<? extends FarrocketlaserguidedtansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public FarrocketlaserguidedtansheEntity(EntityType<? extends FarrocketlaserguidedtansheEntity> type, LivingEntity entity, Level world) {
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
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, entityHitResult)) {
			return;
		}
		super.onHitEntity(entityHitResult);
		FarRocketexplodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, blockHitResult)) {
			return;
		}
		super.onHitBlock(blockHitResult);
		FarRocketexplodeProcedure.execute(this.level(), blockHitResult.getBlockPos().getX(),
				blockHitResult.getBlockPos().getY(), blockHitResult.getBlockPos().getZ(), this);
	}

	@Override
	public void tick() {
		super.tick();
		FarRocketLaserGuide.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (this.inGround) {
			if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchInGround(this)) {
				return;
			}
			this.discard();
		}
	}

	public static FarrocketlaserguidedtansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 1f, 30, 5);
	}

	public static FarrocketlaserguidedtansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 1f, 30, 5);
	}

	public static FarrocketlaserguidedtansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		FarrocketlaserguidedtansheEntity arrow = new FarrocketlaserguidedtansheEntity(
				MianbaosModernwarfareModEntities.FARROCKETLASERGUIDEDTANSHE.get(), entity, world);
		arrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		arrow.setSilent(true);
		arrow.setBaseDamage(damage);
		arrow.setKnockback(knockback);
		world.addFreshEntity(arrow);
		return arrow;
	}
}
