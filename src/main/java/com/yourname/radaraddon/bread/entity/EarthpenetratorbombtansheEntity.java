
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

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class EarthpenetratorbombtansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.EARTHPENETRATORBOMBITEM.get());

	public EarthpenetratorbombtansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.EARTHPENETRATORBOMBTANSHE.get(), world);
	}

	public EarthpenetratorbombtansheEntity(EntityType<? extends EarthpenetratorbombtansheEntity> type, Level world) {
		super(type, world);
	}

	public EarthpenetratorbombtansheEntity(EntityType<? extends EarthpenetratorbombtansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public EarthpenetratorbombtansheEntity(EntityType<? extends EarthpenetratorbombtansheEntity> type, LivingEntity entity, Level world) {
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
	protected boolean canHitEntity(net.minecraft.world.entity.Entity entity) {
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
		if (!com.yourname.radaraddon.BombDropSafe.blockDetonation(this)) {
			ep("detonate");
		}
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		try {
			com.yourname.radaraddon.munitions.EarthPenetratorOps.onBlockHit(this, blockHitResult);
		} catch (Throwable t) {
			com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] EP onBlockHit", t);
		}
	}

	@Override
	public void tick() {
		com.yourname.radaraddon.munition.BombAero.before(this);
		super.tick();
		com.yourname.radaraddon.munition.BombAero.after(this, this.inGround);
		com.yourname.radaraddon.bread.BombFallAudio.tick(this);
		com.yourname.radaraddon.bread.procedures.EarthpenetratorbombtrailProcedure.execute(
				this.level(), this.getX(), this.getY(), this.getZ(), this);
		try {
			com.yourname.radaraddon.munitions.EarthPenetratorOps.tick(this);
			if (this.inGround) {
				com.yourname.radaraddon.munitions.EarthPenetratorOps.onStuck(this);
			}
		} catch (Throwable t) {
			com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] EP tick", t);
		}
	}

	private void ep(String which) {
		try {
			if ("detonate".equals(which)) {
				com.yourname.radaraddon.munitions.EarthPenetratorOps.detonate(this, this.position());
			}
		} catch (Throwable t) {
			com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] EP {}", which, t);
		}
	}

	public static EarthpenetratorbombtansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
		return shoot(world, entity, source, 0f, 40, 5);
	}

	public static EarthpenetratorbombtansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
		return shoot(world, entity, source, pullingPower * 0f, 40, 5);
	}

	public static EarthpenetratorbombtansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
		EarthpenetratorbombtansheEntity entityarrow = new EarthpenetratorbombtansheEntity(MianbaosModernwarfareModEntities.EARTHPENETRATORBOMBTANSHE.get(), entity, world);
		entityarrow.shoot(entity.getViewVector(1).x, entity.getViewVector(1).y, entity.getViewVector(1).z, power * 2, 0);
		entityarrow.setSilent(true);
		entityarrow.setCritArrow(false);
		entityarrow.setBaseDamage(damage);
		entityarrow.setKnockback(knockback);
		world.addFreshEntity(entityarrow);
		return entityarrow;
	}

	public static EarthpenetratorbombtansheEntity shoot(LivingEntity entity, LivingEntity target) {
		EarthpenetratorbombtansheEntity entityarrow = new EarthpenetratorbombtansheEntity(MianbaosModernwarfareModEntities.EARTHPENETRATORBOMBTANSHE.get(), entity, entity.level());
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
