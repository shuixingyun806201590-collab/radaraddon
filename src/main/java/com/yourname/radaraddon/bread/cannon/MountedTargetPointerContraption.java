package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.yourname.radaraddon.block.TargetPointerOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.CBCCannonContraptionTypes;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.ICannonContraptionType;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import javax.annotation.Nonnull;

/**
 * CBC 火炮底座上的目标指示方块：跟俯仰偏航，从炮口方向打激光。
 */
public class MountedTargetPointerContraption extends AbstractMountedCannonContraption {

	private int powered;

	@Override
	public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
		BlockState start = level.getBlockState(pos);
		if (!TargetPointerOps.canAssemble(start)) {
			return false;
		}
		this.initialOrientation = TargetPointerOps.facing(start);
		this.anchor = pos;
		this.startPos = BlockPos.ZERO;
		this.frontExtensionLength = 0;
		this.backExtensionLength = 0;
		if (!TargetPointerOps.fillMounted(this, level, pos, this::getBlockEntityNBT)) {
			return false;
		}
		this.bounds = TargetPointerOps.boundsOf(this);
		return true;
	}

	@Override
	public void tick(Level level, PitchOrientedContraptionEntity entity) {
		this.bounds = TargetPointerOps.boundsOf(this);
		if (level == null || entity == null || level.isClientSide) {
			return;
		}
		if (!(level instanceof ServerLevel sl)) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		TargetPointerOps.laseMounted(sl, entity, this, this.powered > 0);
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
		this.powered = firePower;
	}

	@Override
	public void fireShot(ServerLevel level, PitchOrientedContraptionEntity entity) {
	}

	@Override
	public float getWeightForStress() {
		return 2.0F;
	}

	@Override
	public Vec3 getInteractionVec(PitchOrientedContraptionEntity poce) {
		return poce.toGlobalVector(Vec3.atCenterOf(this.startPos), 1.0F);
	}

	@Override
	public ICannonContraptionType getCannonType() {
		return CBCCannonContraptionTypes.BIG_CANNON;
	}

	@Override
	public ContraptionType getType() {
		return RadarAddonContraptionTypes.MOUNTED_TARGET_POINTER;
	}
}
