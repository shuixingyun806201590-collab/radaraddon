package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.procedures.Fireball_tanshe_explode2Procedure;
import com.yourname.radaraddon.bread.procedures.Fireball_tanshe_explodeProcedure;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class FireballtansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(Blocks.AIR);

	public FireballtansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.FIREBALLTANSHE.get(), world);
		this.pickup = Pickup.DISALLOWED;
	}

	public FireballtansheEntity(EntityType<? extends FireballtansheEntity> type, Level world) {
		super(type, world);
		this.pickup = Pickup.DISALLOWED;
	}

	public FireballtansheEntity(EntityType<? extends FireballtansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
		this.pickup = Pickup.DISALLOWED;
	}

	public FireballtansheEntity(EntityType<? extends FireballtansheEntity> type, LivingEntity entity, Level world) {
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
		super.onHitEntity(entityHitResult);
		try {
			Fireball_tanshe_explode2Procedure.execute(entityHitResult.getEntity(), this);
		} catch (Throwable t) {
			if (!this.level().isClientSide()) {
				this.discard();
			}
			entityHitResult.getEntity().setSecondsOnFire(8);
		}
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		BlockPos hit = blockHitResult.getBlockPos();
		if (ownLaunchShip(hit) || !FireSpreadHandler.isIgnitableHit(this.level(), hit)) {
			nudgeAlongVelocity();
			this.inGround = false;
			return;
		}
		super.onHitBlock(blockHitResult);
		try {
			Fireball_tanshe_explodeProcedure.execute(this.level(), hit.getX(), hit.getY(), hit.getZ(), this,
					blockHitResult.getDirection());
		} catch (Throwable ignored) {
			if (!this.level().isClientSide()) {
				this.discard();
			}
		}
	}

	@Override
	public void tick() {
		long skip = BreadMissileVsSafety.launchShipId(this);
		this.setNoPhysics(FireSpreadHandler.shouldPassThroughShips(
				this.level(), this.position(), this.getBoundingBox(), skip));
		super.tick();
		try {
			puffTrail();
		} catch (Throwable ignored) {
		}
		if (!this.level().isClientSide() && this.isAlive() && !this.inGround) {
			Vec3 from = new Vec3(this.xo, this.yo, this.zo);
			Vec3 to = this.position();
			if (from.distanceToSqr(to) < 1.0E-8) {
				to = to.add(this.getDeltaMovement());
			}
			if (FireSpreadHandler.tryIgniteShipsAlong(this.level(), from, to, skip, this.getDeltaMovement())) {
				this.discard();
				return;
			}
		}
		if (this.tickCount > 40 || this.inGround) {
			this.discard();
		}
	}

	/**
	 * 尾烟必须写在实体里。MCreator 的 {@code Fireball_tanshe_trailProcedure} 会被
	 * RuntimeDistCleaner 从服务端类路径剥掉，tick 一调就 {@code NoClassDefFoundError} 崩服。
	 */
	private void puffTrail() {
		this.setNoGravity(true);
		this.push(0, -0.01, 0);
		if (!(this.level() instanceof ServerLevel sl)) {
			return;
		}
		double x = this.getX();
		double y = this.getY();
		double z = this.getZ();
		sl.sendParticles(ParticleTypes.FLAME, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
		sl.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, 1, 0.08, 0.08, 0.08, 0.02);
		try {
			SimpleParticleType smoke = MianbaosModernwarfareModParticleTypes.FIREBALLTANSHETRAILSMOKE.get();
			if (smoke != null) {
				Vec3 v = this.getDeltaMovement();
				sl.sendParticles(smoke, x, y, z, 2, 0.0, 0.0, 0.0, 0.0);
				if (v.lengthSqr() > 1.0E-6) {
					sl.sendParticles(smoke, x - v.x * 0.3, y - v.y * 0.3, z - v.z * 0.3, 1, 0.0, 0.0, 0.0, 0.0);
				}
			}
		} catch (Throwable ignored) {
		}
		if (this.tickCount % 5 == 0) {
			sl.playSound(null, BlockPos.containing(x, y, z), SoundEvents.FIRE_EXTINGUISH,
					SoundSource.NEUTRAL, 0.2F, 0.85F + sl.random.nextFloat() * 0.2F);
		}
	}

	private boolean ownLaunchShip(BlockPos pos) {
		long launch = BreadMissileVsSafety.launchShipId(this);
		if (launch == 0L || pos == null) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(this.level(), pos);
		return ship != null && VS2ReflectionHelper.getShipId(ship) == launch;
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
}
