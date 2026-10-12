package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ContraptionType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.CBCCannonContraptionTypes;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.ICannonContraptionType;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.forge.mixin_interface.GetItemStorage;

import javax.annotation.Nonnull;

/**
 * CBC {@code cannon_mount}：远程火箭炮头 + 后方连续尾管，跟底座俯仰偏航开火。
 */
public class MountedFarRocketContraption extends AbstractMountedCannonContraption implements GetItemStorage {

	@Override
	public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
		BlockPos headPos = FarRocketOps.findHead(level, pos);
		if (headPos == null) {
			return false;
		}
		this.initialOrientation = FarRocketOps.facing(level.getBlockState(headPos));
		this.anchor = pos;
		this.startPos = BlockPos.ZERO;
		this.frontExtensionLength = 0;
		this.backExtensionLength = 0;
		if (!FarRocketOps.fillMounted(this, level, pos, this::getBlockEntityNBT)) {
			return false;
		}
		this.bounds = FarRocketOps.boundsOf(this);
		return true;
	}

	@Override
	public void tick(Level level, PitchOrientedContraptionEntity entity) {
		this.bounds = FarRocketOps.boundsOf(this);
		if (level != null && !level.isClientSide) {
			FarRocketOps.tickMounted(this);
		}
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
		FarRocketOps.fireMounted(level, entity, this);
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
		return RadarAddonContraptionTypes.MOUNTED_FAR_ROCKET_LAUNCHER;
	}
}
