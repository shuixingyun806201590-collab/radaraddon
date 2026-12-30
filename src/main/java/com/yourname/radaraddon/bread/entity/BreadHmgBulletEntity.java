package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * BREAD-HMG-2 card 3.1: the heavy machine-gun round. Its own class and registry name (no word from
 * {@link BreadHmgBulletRules#namedLikeMunition}), so the shared name-based munition checks leave it alone.
 * Soft blocks (hardness 0..2) go through {@link WeaponDestructionService#damageCell}; the launching ship's own hull is passed
 * through (no {@code super}, the round flies on); blocks at the muzzle are ignored in the first 2 ticks. Never pinned or moved.
 */
public class BreadHmgBulletEntity extends AbstractArrow {
	private static final String K_SHIP = "radaraddon_hmg_ship";
	private static final String K_X = "radaraddon_hmg_x";
	private static final String K_Y = "radaraddon_hmg_y";
	private static final String K_Z = "radaraddon_hmg_z";
	private static boolean warned;

	private long launchShip;
	private Vec3 muzzle;
	/** The gun's block (not saved): riders of that gun's seat are not hit. */
	private BlockPos gun;
	private boolean flybyDone;

	public BreadHmgBulletEntity(EntityType<? extends BreadHmgBulletEntity> type, Level level) {
		super(type, level);
		setNoGravity(true);
	}

	public static BreadHmgBulletEntity create(Level level) {
		return new BreadHmgBulletEntity(MianbaosModernwarfareModEntities.BREAD_HMG_BULLET.get(), level);
	}

	/** Launch frame: the ship the gun sits on (0 = ground) and the muzzle in world space. */
	public void launchedFrom(long shipId, Vec3 muzzle) {
		this.launchShip = shipId;
		this.muzzle = muzzle;
	}

	public void setGun(BlockPos gun) {
		this.gun = gun == null ? null : gun.immutable();
	}

	public long launchShip() {
		return launchShip;
	}

	@Override
	protected ItemStack getPickupItem() {
		return new ItemStack(Blocks.AIR);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide || isRemoved()) return;
		if (BreadHmgBulletRules.expired(tickCount) || inGround) {
			discard();
			return;
		}
		if (!flybyDone && BreadHmgBulletRules.flybyTick(tickCount) && level() instanceof ServerLevel sl) {
			Entity owner = getOwner();
			double r2 = BreadHmgBulletRules.FLYBY_RANGE * BreadHmgBulletRules.FLYBY_RANGE;
			for (ServerPlayer p : sl.players()) {
				if (p == owner || p.isSpectator() || p.distanceToSqr(this) > r2) continue;
				if (owner != null && owner.isPassengerOfSameVehicle(p)) continue;
				BreadHmgBulletFx.flyby(sl, position());
				flybyDone = true;
				break;
			}
		}
	}

	@Override
	protected boolean canHitEntity(Entity e) {
		Entity owner = getOwner();
		if (e == owner) return false;
		if (owner != null && owner.isPassengerOfSameVehicle(e)) return false;
		if (gun != null) {
			if (e instanceof BreadHmgSeatEntity seat && gun.equals(seat.gun())) return false;
			if (e.getVehicle() instanceof BreadHmgSeatEntity seat && gun.equals(seat.gun())) return false;
		}
		return super.canHitEntity(e);
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		// The client does not know the launch ship / muzzle: it never settles a block hit (no stick, no stop); the server
		// syncs position and velocity every tick and discards the round on a real hit (review 11-23).
		if (level().isClientSide) return;
		Level lv = level();
		if (!(lv instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(lv)) {
			super.onHitBlock(hit);
			return;
		}
		BlockPos pos = hit.getBlockPos();
		try {
			if (!level.isLoaded(pos)) {
				discard();
				return;
			}
			Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
			long hitShip = VsPhysics.shipId(ship);
			// Own hull: no super (that would stick the arrow), the round flies on through this tick's move.
			if (BreadHmgBulletRules.passesOwnHull(launchShip, hitShip)) return;
			if (hitShip>0 && com.yourname.radaraddon.eventplatform.EventHullGuard.blocks(level,pos,this)) {
				discard();
				return;
			}
			Vec3 world = worldPoint(ship, pos, hit.getLocation());
			if (muzzle != null && BreadHmgBulletRules.muzzleGuarded(tickCount, muzzle.distanceToSqr(world))) return;
			Vec3 yard = ship == null ? world : yardPoint(ship, world);
			BlockState state = level.getBlockState(pos);
			Vec3 v = getDeltaMovement();
			Vec3 dir = v.lengthSqr() > 1.0E-8 ? v.normalize() : null;
			BreadHmgBulletFx.hitBlock(level, pos, state, world, yard, dir, v.length() * 20.0, this);
			if (!state.isAir() && BreadHmgBulletRules.chips(state.getDestroySpeed(level, pos))) {
				WeaponDestructionService.damageCell(level, pos, 10, true);
			}
		} catch (RuntimeException ex) {
			if (!warned) {
				warned = true;
				MianbaosModernwarfareMod.LOGGER.warn("[hmg] bullet block hit failed at {}", pos, ex);
			}
		}
		discard();
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		if (level() instanceof ServerLevel level) BreadHmgBulletFx.hitEntity(level, hit.getLocation());
		discard();
	}

	/** The hit point in world space. VS may report a ship hit's location in either frame; a point next to the shipyard block is yard. */
	private static Vec3 worldPoint(Object ship, BlockPos pos, Vec3 at) {
		if (ship == null || at == null) return at;
		if (at.distanceToSqr(Vec3.atCenterOf(pos)) > 4.0) return at;
		Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, at.x, at.y, at.z);
		return w == null ? at : w;
	}

	private static Vec3 yardPoint(Object ship, Vec3 world) {
		Vec3 y = VS2ReflectionHelper.worldPosToShipyard(ship, world.x, world.y, world.z);
		return y == null ? world : y;
	}

	@Override
	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		tag.putLong(K_SHIP, launchShip);
		if (muzzle != null) {
			tag.putDouble(K_X, muzzle.x);
			tag.putDouble(K_Y, muzzle.y);
			tag.putDouble(K_Z, muzzle.z);
		}
	}

	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		launchShip = tag.getLong(K_SHIP);
		muzzle = tag.contains(K_X) ? new Vec3(tag.getDouble(K_X), tag.getDouble(K_Y), tag.getDouble(K_Z)) : null;
	}
}
