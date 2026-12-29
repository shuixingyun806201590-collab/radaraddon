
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

import com.yourname.radaraddon.bread.procedures.Missile2trailProcedure;
import com.yourname.radaraddon.bread.procedures.Missile2explodeProcedure;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.MediumAamSource;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class Missile2tansheEntity extends AbstractArrow implements ItemSupplier, MediumAamSource {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.MEDIUM_MISSILE.get());
	private ItemStack renderItem;

	public Missile2tansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.MISSILE_2TANSHE.get(), world);
	}

	public Missile2tansheEntity(EntityType<? extends Missile2tansheEntity> type, Level world) {
		super(type, world);
	}

	public Missile2tansheEntity(EntityType<? extends Missile2tansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public Missile2tansheEntity(EntityType<? extends Missile2tansheEntity> type, LivingEntity entity, Level world) {
		super(type, entity, world);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public ItemStack getItem() {
		if (renderItem == null) renderItem = getPickupItem();
		return renderItem;
	}

	@Override
	public AamKind mediumKind() {
		if (getType() == MianbaosModernwarfareModEntities.MEDIUM_RADAR_A.get()) return AamKind.ARH_FOX3_MED;
		if (getType() == MianbaosModernwarfareModEntities.MEDIUM_RADAR_D.get()) return AamKind.ARH_FOX3_MED_2;
		return AamKind.SARH_FOX1;
	}

	@Override
	public ItemStack getPickupItem() {
		AamKind kind = mediumKind();
		if (kind == AamKind.ARH_FOX3_MED) return new ItemStack(MianbaosModernwarfareModItems.MEDIUM_RADAR_A.get());
		if (kind == AamKind.ARH_FOX3_MED_2) return new ItemStack(MianbaosModernwarfareModItems.MEDIUM_RADAR_D.get());
		return PROJECTILE_ITEM.copy();
	}

	@Override
	protected void doPostHurtEffects(LivingEntity entity) {
		super.doPostHurtEffects(entity);
		entity.setArrowCount(entity.getArrowCount() - 1);
	}

	@Override
	public void onHitEntity(EntityHitResult entityHitResult) {
		super.onHitEntity(entityHitResult);
		Missile2explodeProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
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
		super.onHitBlock(blockHitResult);
		Missile2explodeProcedure.execute(this.level(), blockHitResult.getBlockPos().getX(), blockHitResult.getBlockPos().getY(), blockHitResult.getBlockPos().getZ(), this);
	}

	@Override
	public void tick() {
		com.yourname.radaraddon.AamDropSafe.ensureLaunchAttitudeBeforePhysics(this);
		super.tick();
		Missile2trailProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (this.inGround) {
			if (com.yourname.radaraddon.AamDropSafe.handleInGroundTick(this))
				return;
			this.discard();
		}
	}

	public static Missile2tansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 1f, 30, 5);
	}

	public static Missile2tansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 1f, 30, 5);
	}

	public static Missile2tansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		Missile2tansheEntity entityarrow = new Missile2tansheEntity(MianbaosModernwarfareModEntities.MISSILE_2TANSHE.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static Missile2tansheEntity shoot(LivingEntity entity, LivingEntity target) {
		Missile2tansheEntity entityarrow = new Missile2tansheEntity(MianbaosModernwarfareModEntities.MISSILE_2TANSHE.get(), entity, entity.level());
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
