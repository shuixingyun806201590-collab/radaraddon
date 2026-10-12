package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ContraptionType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.forge.mixin_interface.GetItemStorage;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.CBCCannonContraptionTypes;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.ICannonContraptionType;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import javax.annotation.Nonnull;

/**
 * CBC {@code cannon_mount} assembly for the AA launcher triad (center + optional left/right).
 * Pitch/yaw come from the mount.
 */
public class MountedAntiairLauncherContraption extends AbstractMountedCannonContraption implements GetItemStorage {

	@Override
	public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
		BlockState startState = level.getBlockState(pos);
		if (!(startState.getBlock() instanceof MountableAaLauncher launcher)) {
			return false;
		}
		Direction facing = launcher.getFacing(startState);
		this.initialOrientation = facing;
		this.anchor = pos;
		this.startPos = BlockPos.ZERO;
		this.frontExtensionLength = 0;
		this.backExtensionLength = 0;
		if (!AntiairLauncherTriad.fillBlocks(this, level, pos, this::getBlockEntityNBT)) {
			return false;
		}
		this.bounds = AntiairLauncherTriad.boundsOf(this);
		return true;
	}

	@Override
	public void tick(Level level, PitchOrientedContraptionEntity entity) {
		this.bounds = AntiairLauncherTriad.boundsOf(this);
	}

	@Override
	public float maximumDepression(@Nonnull ControlPitchContraption controller) {
		return 90.0F;
	}

	@Override
	public float maximumElevation(@Nonnull ControlPitchContraption controller) {
		return 90.0F;
	}

	@Override
	public void onRedstoneUpdate(ServerLevel level, PitchOrientedContraptionEntity entity, boolean togglePower,
			int firePower, ControlPitchContraption controller) {
		if (togglePower && firePower > 0) {
			fireShot(level, entity);
		}
	}

	@Override
	public void fireShot(ServerLevel level, PitchOrientedContraptionEntity entity) {
		AntiairLauncherTriad.fireAllMounted(level, entity, this.presentBlockEntities, this.initialOrientation);
	}

	@Override
	public float getWeightForStress() {
		return Math.max(1.0F, this.blocks.size() * 2.0F);
	}

	@Override
	public Vec3 getInteractionVec(PitchOrientedContraptionEntity poce) {
		return poce.toGlobalVector(Vec3.atCenterOf(this.startPos), 1.0F);
	}

	@Override
	public LazyOptional<IItemHandler> getItemStorage() {
		return LazyOptional.of(() -> new ContraptionRackItemHandler(this));
	}

	@Override
	public ICannonContraptionType getCannonType() {
		return CBCCannonContraptionTypes.BIG_CANNON;
	}

	@Override
	public ContraptionType getType() {
		return RadarAddonContraptionTypes.MOUNTED_ANTIAIR_LAUNCHER;
	}
}
