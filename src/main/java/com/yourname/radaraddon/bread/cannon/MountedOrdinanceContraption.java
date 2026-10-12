package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.yourname.radaraddon.ordnance.OrdinanceLaunch;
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
import javax.annotation.Nullable;

/**
 * CBC 装载器：导轨或侧装挂架 + 这一根弹（1×4×2～1×7×2 随扫描变），不靠强力胶。
 */
public class MountedOrdinanceContraption extends AbstractMountedCannonContraption implements GetItemStorage {

	@Override
	public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
		if (!OrdinanceRailAssembly.canAssemble(level.getBlockState(pos))) {
			return false;
		}
		this.initialOrientation = OrdinanceRailAssembly.facing(level, pos);
		this.anchor = pos;
		this.startPos = BlockPos.ZERO;
		this.frontExtensionLength = 0;
		this.backExtensionLength = 0;
		if (!OrdinanceRailAssembly.fillBlocks(this, level, pos, this::getBlockEntityNBT)) {
			return false;
		}
		this.bounds = OrdinanceRailAssembly.boundsOf(this);
		return true;
	}

	@Override
	public void tick(Level level, PitchOrientedContraptionEntity entity) {
		this.bounds = OrdinanceRailAssembly.boundsOf(this);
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
		tryFireShot(level, entity, null);
	}

	public boolean tryFireShot(ServerLevel level, PitchOrientedContraptionEntity entity,
			@Nullable BlockPos bindHint) {
		return OrdinanceLaunch.tryFireMounted(level, entity, this, null, bindHint);
	}

	@Override
	public float getWeightForStress() {
		return Math.max(1.0F, this.blocks.size() * 2.5F);
	}

	@Override
	public Vec3 getInteractionVec(PitchOrientedContraptionEntity poce) {
		return poce.toGlobalVector(Vec3.atCenterOf(this.startPos), 1.0F);
	}

	@Override
	public LazyOptional<IItemHandler> getItemStorage() {
		return LazyOptional.empty();
	}

	@Override
	public ICannonContraptionType getCannonType() {
		return CBCCannonContraptionTypes.BIG_CANNON;
	}

	@Override
	public ContraptionType getType() {
		return RadarAddonContraptionTypes.MOUNTED_ORDINANCE;
	}
}
