package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.entity.GunTurrettansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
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
			GunTurrettansheEntity round = new GunTurrettansheEntity(MianbaosModernwarfareModEntities.GUN_TURRETTANSHE.get(), level);
			round.setPos(pose[0].x, pose[0].y, pose[0].z);
			round.shoot(pose[1].x, pose[1].y + 0.01, pose[1].z, 8.0F, (float) Mth.nextDouble(RandomSource.create(), 0.0, 1.0));
			round.setBaseDamage(gun.damage());
			round.setKnockback(1);
			round.setPierceLevel((byte) 1);
			round.pickup = AbstractArrow.Pickup.DISALLOWED;
			Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
			if (ship != null) {
				Vec3 shipV = VsPhysics.pointVelocity(ship, pose[0]);
				if (shipV != null) round.setDeltaMovement(round.getDeltaMovement().add(shipV.scale(1.0 / 20.0)));
			}
			level.addFreshEntity(round);
			float pitch = (float) Mth.nextDouble(RandomSource.create(), 0.7, 1.0);
			level.playSound(null, pose[0].x, pose[0].y, pose[0].z, MianbaosModernwarfareModSounds.HEAVY_MACHINE_GUN_FIRE_CLOSE.get(), SoundSource.NEUTRAL, 2.0F, pitch);
			level.playSound(null, pose[0].x, pose[0].y, pose[0].z, MianbaosModernwarfareModSounds.NEW_MACHINEGUN_FIRE.get(), SoundSource.NEUTRAL, 6.0F, pitch);
			level.playSound(null, pose[0].x, pose[0].y, pose[0].z, MianbaosModernwarfareModSounds.HEAVY_MACHINE_GUN_FIRE_FAR.get(), SoundSource.NEUTRAL, 32.0F, pitch);
			level.sendParticles(ParticleTypes.POOF, pose[0].x, pose[0].y + 0.1, pose[0].z, 1, 0.1, 0.1, 0.1, 0.01);
			level.sendParticles(ParticleTypes.FLAME, pose[0].x, pose[0].y + 0.1, pose[0].z, 1, 0.1, 0.1, 0.1, 0.01);
			var flash = Math.random() < 0.5 ? MianbaosModernwarfareModParticleTypes.HEAVYMACHINEGUNFIREPARTICLE_1.get()
					: MianbaosModernwarfareModParticleTypes.HEAVYMACHINEGUNFIREPARTICLE_2.get();
			level.sendParticles(flash, pose[0].x, pose[0].y + 0.1, pose[0].z, 1, 0, 0, 0, 0);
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

	public static boolean isAmmo(ItemStack stack) {
		return com.yourname.radaraddon.bread.procedures.MachinegunlogicProcedure.execute(stack, 0);
	}
}
