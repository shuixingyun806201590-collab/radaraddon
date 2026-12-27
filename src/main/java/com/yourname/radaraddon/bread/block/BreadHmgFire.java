package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ScreenShakePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** One successful shot spends one belt round in both mounted and redstone modes. */
public final class BreadHmgFire {
	private static boolean warned;
	static final float SHAKE = 0.12F;
	static final int SHAKE_TICKS = 2;
	private static final String K_BLOCKED_HINT = "radaraddon_hmg_blocked_hint";

	private BreadHmgFire() {}

	public static boolean fire(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be) {
        return fire(level,pos,state,be,null,0);
    }

    /** Automatic S50 only. The normal seat and redstone paths have no designated target. */
    public static boolean fireS50(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be,
                                  net.minecraft.world.entity.LivingEntity target) {
        return target!=null && be instanceof BreadHmgGun gun && gun.operator()==null
                && fire(level,pos,state,be,target,0);
    }

    public static boolean fireS50Hull(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be, long ship) {
        return ship>0 && be instanceof BreadHmgGun gun && gun.operator()==null
                && fire(level,pos,state,be,null,ship);
    }

    private static boolean fire(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be,
                                net.minecraft.world.entity.LivingEntity target,long targetShip) {
		if (!VsPhysics.isLiveLevel(level)) return false;
		if (!(be instanceof BreadHmgGun gun)) return false;
		boolean accepted = false;
		try {
			boolean mounted = gun.operator() != null;
			if (gun.belt() <= 0 || gun.reloadUntil() > level.getGameTime()) return false;
			long now = level.getGameTime();
			long last = gun.lastShotTick();
			if (last != Long.MIN_VALUE && (now < last || now - last < Math.max(1, gun.fireIntervalTicks()))) return false;
			Vec3[] pose = BreadHmgAim.pose(level, pos, state.getValue(BreadHmgBlock.FACING), gun.aimYaw(), gun.aimPitch());
			var mount = com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(be);
			Object ship = mount == null ? VsPhysics.shipAt(level, pos) : mount.motherShip();
			ServerPlayer shooter = mounted && level.getEntity(gun.operator()) instanceof ServerPlayer sp ? sp : null;
			// BREAD-HMG-2 (user 11-23, option B): a real CBC autocannon round; refused when the own hull is in the line
			BreadHmgCbcRound.Result shot = BreadHmgCbcRound.fire(level, pose[0], pose[1], VsPhysics.shipId(ship), shooter, target, targetShip);
			if (shot != BreadHmgCbcRound.Result.FIRED) {
				// review 11-23: a refused shot is not silent for the gunner (throttled, once a second)
				if (shot == BreadHmgCbcRound.Result.BLOCKED && shooter != null && level.getGameTime() - shooter.getPersistentData().getLong(K_BLOCKED_HINT) >= 20) {
					shooter.getPersistentData().putLong(K_BLOCKED_HINT, level.getGameTime());
					shooter.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.radaraddon.hmg_blocked_by_hull"), true);
				}
				return false;
			}
			gun.setBelt(gun.belt() - 1);
			gun.setLastShotTick(now);
			accepted = true;
			BreadHmgAccess.changed(be);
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
			return true;
		} catch (RuntimeException ex) {
			if (!warned) {
				warned = true;
				MianbaosModernwarfareMod.LOGGER.warn("[hmg] fire failed at {}", pos, ex);
			}
			// A visual/sound failure cannot undo an accepted CBC projectile or report a free retry to the AI.
			return accepted;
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
		return BreadHmgAmmo.isFullBox(stack);
	}
}
