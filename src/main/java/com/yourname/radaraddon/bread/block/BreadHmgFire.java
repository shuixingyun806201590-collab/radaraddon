package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.entity.BreadHmgBulletEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ScreenShakePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** One shot. Mounted mode spends the belt; redstone mode spends the inventory, as the original procedure does. */
public final class BreadHmgFire {
	private static boolean warned;
	static final float SHAKE = 0.12F;
	static final int SHAKE_TICKS = 2;

	private BreadHmgFire() {}

	public static boolean fire(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be) {
		if (!(be instanceof BreadHmgGun gun)) return false;
		try {
			boolean mounted = gun.operator() != null;
			if (mounted) {
				if (gun.belt() <= 0) return false;
			} else if (!isAmmo(gun.ammoStack())) {
				return false;
			}
			Vec3[] pose = BreadHmgAim.pose(level, pos, state.getValue(BreadHmgBlock.FACING), gun.aimYaw(), gun.aimPitch());
			if (!mounted) {
				ItemStack stack = gun.ammoStack();
				if (stack.getItem() == MianbaosModernwarfareModItems.MACHINEGUN_NORMAL_AMMUNITION.get()) {
					stack.shrink(1);
				}
			}
			BreadHmgBulletEntity round = new BreadHmgBulletEntity(MianbaosModernwarfareModEntities.BREAD_HMG_BULLET.get(), level);
			round.setPos(pose[0].x, pose[0].y, pose[0].z);
			round.shoot(pose[1].x, pose[1].y + 0.01, pose[1].z, 8.0F, (float) Mth.nextDouble(RandomSource.create(), 0.0, 1.0));
			round.setBaseDamage(gun.damage());
			round.setKnockback(1);
			round.setPierceLevel((byte) 1);
			round.pickup = AbstractArrow.Pickup.DISALLOWED;
			Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
			// BREAD-HMG-2 card 3.1: launch frame (own hull passes; ground = ship 0), the gun (its seat's rider is not hit), the shooter
			round.launchedFrom(VsPhysics.shipId(ship), pose[0]);
			round.setGun(pos);
			ServerPlayer shooter = mounted && level.getEntity(gun.operator()) instanceof ServerPlayer sp ? sp : null;
			if (shooter != null) round.setOwner(shooter);
			if (ship != null) {
				Vec3 shipV = VsPhysics.pointVelocity(ship, pose[0]);
				if (shipV != null) round.setDeltaMovement(round.getDeltaMovement().add(shipV.scale(1.0 / 20.0)));
			}
			level.addFreshEntity(round);
			float pitch = (float) Mth.nextDouble(RandomSource.create(), 0.7, 1.0);
			level.playSound(null, pose[0].x, pose[0].y, pose[0].z, MianbaosModernwarfareModSounds.HEAVY_MACHINE_GUN_FIRE_CLOSE.get(), SoundSource.NEUTRAL, 2.0F, pitch);
			level.playSound(null, pose[0].x, pose[0].y, pose[0].z, MianbaosModernwarfareModSounds.NEW_MACHINEGUN_FIRE.get(), SoundSource.NEUTRAL, 6.0F, pitch);
			level.playSound(null, pose[0].x, pose[0].y, pose[0].z, MianbaosModernwarfareModSounds.HEAVY_MACHINE_GUN_FIRE_FAR.get(), SoundSource.NEUTRAL, 32.0F, pitch);
			var flash = Math.random() < 0.5 ? MianbaosModernwarfareModParticleTypes.HEAVYMACHINEGUNFIREPARTICLE_1.get()
					: MianbaosModernwarfareModParticleTypes.HEAVYMACHINEGUNFIREPARTICLE_2.get();
			level.sendParticles(flash, pose[0].x, pose[0].y, pose[0].z, 1, 0, 0, 0, 0);
			eject(level, pos, state.getValue(BreadHmgBlock.FACING), gun.aimYaw(), gun.aimPitch());
			// BREAD-HMG-2 Q4: a light kick for the gunner only (redstone mode has none); the existing main-channel packet
			if (shooter != null) RadarAddonNetwork.sendToClient(shooter, new ScreenShakePacket(SHAKE, SHAKE_TICKS));
			if (!mounted && gun.firingFlash() && !BreadHmgAim.carriedOrShip(level, pos) && gun.aimYaw() == 0 && gun.aimPitch() == 0
					&& level.getBlockState(BlockPos.containing(pose[0])).isAir()) {
				level.setBlock(BlockPos.containing(pose[0]), MianbaosModernwarfareModBlocks.LIGHTBLOCK.get().defaultBlockState(), 3);
			}
			gun.setLastShotTick(level.getGameTime());
			be.setChanged();
			return true;
		} catch (RuntimeException ex) {
			if (!warned) {
				warned = true;
				MianbaosModernwarfareMod.LOGGER.warn("[hmg] fire failed at {}", pos, ex);
			}
			return false;
		}
	}

	/** BREAD-HMG-2 card 3.3: one spent case out of the gun's right side, through the same built -> turret -> ship transform as the muzzle. */
	private static void eject(ServerLevel level, BlockPos pos, net.minecraft.core.Direction facing, double aimYaw, double aimPitch) {
		double[] e = BreadHmgRules.ejectBuilt(BreadHmgAim.kind(level, pos), facing.toYRot(), aimYaw, aimPitch);
		Vec3 at = BreadHmgAim.toWorld(level, pos, new Vec3(pos.getX() + 0.5 + e[0], pos.getY() + e[1], pos.getZ() + 0.5 + e[2]));
		Vec3 side = BreadHmgAim.worldDir(level, pos, new Vec3(e[3], 0.0, e[5])).scale(Math.hypot(e[3], e[5]));
		level.sendParticles(MianbaosModernwarfareModParticleTypes.CASTINGPARTICLE.get(), at.x, at.y, at.z, 0, side.x, side.y + e[4], side.z, 1.0);
	}

	public static boolean isAmmo(ItemStack stack) {
		return com.yourname.radaraddon.bread.procedures.MachinegunlogicProcedure.execute(stack, 0);
	}
}
