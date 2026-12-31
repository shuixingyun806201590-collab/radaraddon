package com.yourname.radaraddon.mixin.cbc;

import com.yourname.radaraddon.bread.cannon.MountedRackContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;

/**
 * Let loaded / empty {@code radaraddon} pylons assemble on CBC {@code cannon_mount}
 * without implementing {@code CannonContraptionProviderBlock} on every MCreator block.
 */
@Mixin(value = CannonMountBlockEntity.class, remap = false)
public class MixinCannonMountRackAssembly {

	@Inject(
			method = "getContraption(Lnet/minecraft/core/BlockPos;)Lrbasamoyai/createbigcannons/cannon_control/contraption/AbstractMountedCannonContraption;",
			at = @At("RETURN"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$mountedRack(BlockPos pos, CallbackInfoReturnable<AbstractMountedCannonContraption> cir) {
		if (cir.getReturnValue() != null || pos == null) {
			return;
		}
		CannonMountBlockEntity self = (CannonMountBlockEntity) (Object) this;
		if (self.getLevel() == null) {
			return;
		}
		BlockState state = self.getLevel().getBlockState(pos);
		var aircraft = MountedRackContraption.aircraftMount(state);
		if (aircraft != null) {
			cir.setReturnValue(aircraft);
			return;
		}
		if (MountedRackContraption.canAssemble(state)) {
			cir.setReturnValue(new MountedRackContraption());
			return;
		}
		if (state.getBlock() instanceof com.yourname.radaraddon.bread.cannon.MountableAaLauncher) {
			cir.setReturnValue(new com.yourname.radaraddon.bread.cannon.MountedAntiairLauncherContraption());
			return;
		}
		if (com.yourname.radaraddon.bread.cannon.FlameLauncherOps.isLauncher(state.getBlock())) {
			cir.setReturnValue(new com.yourname.radaraddon.bread.cannon.MountedFlameLauncherContraption());
			return;
		}
		if (com.yourname.radaraddon.bread.cannon.FarRocketOps.canAssemble(state)) {
			cir.setReturnValue(new com.yourname.radaraddon.bread.cannon.MountedFarRocketContraption());
			return;
		}
		if (com.yourname.radaraddon.bread.cannon.OrdinanceRailAssembly.canAssemble(state)) {
			cir.setReturnValue(new com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption());
			return;
		}
		if (com.yourname.radaraddon.block.TargetPointerOps.canAssemble(state)) {
			cir.setReturnValue(new com.yourname.radaraddon.bread.cannon.MountedTargetPointerContraption());
		}
	}
}
