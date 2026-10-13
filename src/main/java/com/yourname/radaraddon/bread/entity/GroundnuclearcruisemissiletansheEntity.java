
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

import com.yourname.radaraddon.bread.procedures.Nuke_dynamite_explodeProcedure;
import com.yourname.radaraddon.bread.procedures.Ground_nuclear_cruise_missile_tanshe_trailProcedure;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class GroundnuclearcruisemissiletansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.GROUNDNUCLEARCRUISEMISSILEITEM.get());

	public GroundnuclearcruisemissiletansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.GROUNDNUCLEARCRUISEMISSILETANSHE.get(), world);
	}

	public GroundnuclearcruisemissiletansheEntity(EntityType<? extends GroundnuclearcruisemissiletansheEntity> type, Level world) {
		super(type, world);
	}

	public GroundnuclearcruisemissiletansheEntity(EntityType<? extends GroundnuclearcruisemissiletansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public GroundnuclearcruisemissiletansheEntity(EntityType<? extends GroundnuclearcruisemissiletansheEntity> type, LivingEntity entity, Level world) {
		super(type, entity, world);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double dist) {
		return com.yourname.radaraddon.munition.VlsFlight.shouldRenderFar(dist);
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
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, entityHitResult)) return;
		super.onHitEntity(entityHitResult);
		Nuke_dynamite_explodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		com.yourname.radaraddon.munitions.TaovNukeStrike.onNuclearBomb(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (!this.level().isClientSide()) this.discard();
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, blockHitResult)) return;
		super.onHitBlock(blockHitResult);
		net.minecraft.world.phys.Vec3 blast = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level(), net.minecraft.world.phys.Vec3.atCenterOf(blockHitResult.getBlockPos()));
		if (blast == null) {
			if (!this.level().isClientSide()) this.discard();
			return;
		}
        Nuke_dynamite_explodeProcedure.execute(level(), blast.x, blast.y, blast.z, this);
		com.yourname.radaraddon.munitions.TaovNukeStrike.onNuclearBomb(
				this.level(),
				blast.x,
                blast.y,
                blast.z,
				this);
		if (!this.level().isClientSide()) this.discard();
	}

	@Override
	public void tick() {
		this.noCulling = true;
		super.tick();
		com.yourname.radaraddon.bread.BombFallAudio.tick(this);
		Ground_nuclear_cruise_missile_tanshe_trailProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (this.inGround) {
			if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchInGround(this)) return;
			this.discard();
		}
	}

	public static GroundnuclearcruisemissiletansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 1f, 40, 5);
	}

	public static GroundnuclearcruisemissiletansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 1f, 40, 5);
	}

	public static GroundnuclearcruisemissiletansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		GroundnuclearcruisemissiletansheEntity entityarrow = new GroundnuclearcruisemissiletansheEntity(MianbaosModernwarfareModEntities.GROUNDNUCLEARCRUISEMISSILETANSHE.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static GroundnuclearcruisemissiletansheEntity shoot(LivingEntity entity, LivingEntity target) {
		GroundnuclearcruisemissiletansheEntity entityarrow = new GroundnuclearcruisemissiletansheEntity(MianbaosModernwarfareModEntities.GROUNDNUCLEARCRUISEMISSILETANSHE.get(), entity, entity.level());
		double dx = target.getX() - entity.getX();
		double dy = target.getY() + target.getEyeHeight() - 1.1;
		double dz = target.getZ() - entity.getZ();
		entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * 0.2F, dz, 1f * 2, 12.0F);
		entityarrow.setSilent(true);
		entityarrow.setBaseDamage(40);
		entityarrow.setKnockback(5);
		entityarrow.setCritArrow(false);
		entity.level().addFreshEntity(entityarrow);
		return entityarrow;
	}
}
