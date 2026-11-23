package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The bread heavy machine gun's round (the original's GunTurrettansheEntity; registry id {@code bread_hmg_bullet}, the
 * old {@code gun_turrettanshe} is mapped onto it). An arrow without gravity, as the original: what it does to a living
 * thing is the arrow's own damage (base damage x speed, set by the gun). Names and rules: {@link BreadHmgBulletRules}.
 * <ul>
 *   <li>a block of the ship its gun stands on: passed through, no harm (a turret's own blocks ride in a part entity and
 *       are not hit by arrows at all);</li>
 *   <li>any other block, in the world or on a VS ship: the original's hit sound and puff, a soft block (no harder than
 *       planks) is chipped through the destruction service as the weapon-station machine gun does it, the round is gone;</li>
 *   <li>a living thing: the arrow's damage, the same sound and puff, the round is gone.</li>
 * </ul>
 * Not ported from the original's trail procedure: forcing chunks around the round.
 */
public class BreadHmgBulletEntity extends AbstractArrow {
	/** Persistent data: the id of the VS ship the gun stood on (0: none), and where the round left the muzzle. */
	public static final String NBT_SHIP = "radaraddon_hmg_ship", NBT_FROM_X = "radaraddon_hmg_x", NBT_FROM_Y = "radaraddon_hmg_y", NBT_FROM_Z = "radaraddon_hmg_z";

	public BreadHmgBulletEntity(EntityType<? extends BreadHmgBulletEntity> type, Level level) {
		super(type, level);
		setNoGravity(true);
	}

	public static BreadHmgBulletEntity create(Level level) {
		return new BreadHmgBulletEntity(MianbaosModernwarfareModEntities.BREAD_HMG_BULLET.get(), level);
	}

	/** Told by the gun when it fires: the ship it stands on and the muzzle. */
	public void launchedFrom(long shipId, Vec3 muzzle) {
		getPersistentData().putLong(NBT_SHIP, shipId);
		getPersistentData().putDouble(NBT_FROM_X, muzzle.x);
		getPersistentData().putDouble(NBT_FROM_Y, muzzle.y);
		getPersistentData().putDouble(NBT_FROM_Z, muzzle.z);
	}

	@Override
	protected ItemStack getPickupItem() {
		return ItemStack.EMPTY;
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide() && (BreadHmgBulletRules.expired(tickCount) || inGround)) {
			discard();
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		BlockPos pos = hit.getBlockPos();
		long hitShip = VsPhysics.shipId(VsPhysics.shipAt(level, pos));
		if (BreadHmgBulletRules.passesOwnHull(getPersistentData().getLong(NBT_SHIP), hitShip)) {
			return;   // not stuck, not stopped: it flies on
		}
		Vec3 at = hit.getLocation();
		puff(level, at);
		BlockState state = level.isLoaded(pos) ? level.getBlockState(pos) : null;
		if (state != null && !state.isAir() && BreadHmgBulletRules.chips(state.getDestroySpeed(level, pos))) {
			// the mod's small-calibre path (the weapon-station machine gun, RcwsGuns.chipSoft): the destruction service, VS ships included
			com.yourname.radaraddon.destruction.WeaponDestructionService.damageCell(level, pos, 10, true);
		}
		discard();
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		if (level() instanceof ServerLevel level) {
			puff(level, hit.getLocation());
			discard();
		}
	}

	/** The original's hit: its own sound, and the small vanilla explosion puff its procedures spawn. */
	private void puff(ServerLevel level, Vec3 at) {
		level.playSound(null, at.x, at.y, at.z, MianbaosModernwarfareModSounds.MACHINE_GUN_EXPLODE.get(), SoundSource.NEUTRAL, 1.0F, 0.8F + level.random.nextFloat() * 0.2F);
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
	}
}
