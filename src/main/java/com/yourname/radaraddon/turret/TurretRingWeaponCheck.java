package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.block.TargetPointerOps;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.FlameLauncherOps;
import com.yourname.radaraddon.bread.cannon.MountableAaLauncher;
import com.yourname.radaraddon.bread.cannon.MountedRackContraption;
import com.yourname.radaraddon.bread.cannon.OrdinanceRailAssembly;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.tank.ITankMainGun;
import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.cannons.CannonContraptionProviderBlock;

/**
 * Classifies CBC cannons and mod weapons that CBC's cannon mount can assemble into dynamic contraptions
 * (mirroring {@code MixinCannonMountRackAssembly}), so any glued turret carrying them at any offset assembles cleanly.
 */
public final class TurretRingWeaponCheck {

	private TurretRingWeaponCheck() {}

    static rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption create(BlockState state) {
        if (state.getBlock() instanceof CannonContraptionProviderBlock provider) return provider.getCannonContraption();
        var aircraft=MountedRackContraption.aircraftMount(state);
        if(aircraft!=null)return aircraft;
        if(MountedRackContraption.canAssemble(state))return new MountedRackContraption();
        if(state.getBlock() instanceof MountableAaLauncher)return new com.yourname.radaraddon.bread.cannon.MountedAntiairLauncherContraption();
        if(FlameLauncherOps.isLauncher(state.getBlock()))return new com.yourname.radaraddon.bread.cannon.MountedFlameLauncherContraption();
        if(FarRocketOps.canAssemble(state))return new com.yourname.radaraddon.bread.cannon.MountedFarRocketContraption();
        if(OrdinanceRailAssembly.canAssemble(state))return new com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption();
        if(TargetPointerOps.canAssemble(state))return new com.yourname.radaraddon.bread.cannon.MountedTargetPointerContraption();
        return null;
    }

	public static boolean isCbcCannonBlock(BlockState state) {
		return state != null && !state.isAir() && state.getBlock() instanceof CannonContraptionProviderBlock;
	}

	public static boolean isModWeaponBlock(BlockState state) {
		if (state == null || state.isAir() || state.getBlock() instanceof CannonContraptionProviderBlock) {
			return false;
		}
		if (MountedRackContraption.aircraftMount(state) != null) {
			return true;
		}
		if (MountedRackContraption.canAssemble(state)) {
			return true;
		}
		if (state.getBlock() instanceof MountableAaLauncher) {
			return true;
		}
		if (FlameLauncherOps.isLauncher(state.getBlock())) {
			return true;
		}
		if (FarRocketOps.canAssemble(state)) {
			return true;
		}
		if (OrdinanceRailAssembly.canAssemble(state)) {
			return true;
		}
		return TargetPointerOps.canAssemble(state);
	}

	/** True when {@code state} is a CBC cannon block or any mod weapon assemblable on a CBC cannon mount. */
	public static boolean isCbcOrModWeaponBlock(BlockState state) {
		return isCbcCannonBlock(state) || isModWeaponBlock(state);
	}

	/** True when the block at {@code pos} is a CBC cannon, a CBC-assemblable mod weapon, or a live tank/turret gun. */
	public static boolean isTurretWeapon(Level level, BlockPos pos) {
		if (level == null || pos == null || !level.isLoaded(pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (isCbcOrModWeaponBlock(state)) {
			return true;
		}
		BlockEntity be = level.getBlockEntity(pos);
		return be instanceof ITankMainGun || be instanceof BreadHmgGun || be instanceof RcwsStationBlockEntity;
	}

	public static boolean hasAnyWeapon(Level level, Collection<BlockPos> cells) {
		if (level == null || cells == null) {
			return false;
		}
		for (BlockPos pos : cells) {
			if (isTurretWeapon(level, pos)) {
				return true;
			}
		}
		return false;
	}
}
