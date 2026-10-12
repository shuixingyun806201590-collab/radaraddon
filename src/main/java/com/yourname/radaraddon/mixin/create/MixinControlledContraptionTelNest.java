package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.IControlContraption;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 骑在一级转台上的二级轴承不要去世界格找已经被吃掉的 BE。
 */
@Mixin(value = ControlledContraptionEntity.class, remap = false)
public abstract class MixinControlledContraptionTelNest {

	@Inject(method = "getController", at = @At("HEAD"), cancellable = true, require = 0)
	private void radaraddon$telNestController(CallbackInfoReturnable<IControlContraption> cir) {
		IControlContraption ctrl = OrdinanceTelNestOps.telController(this);
		if (ctrl != null) {
			cir.setReturnValue(ctrl);
		}
	}

	@Inject(method = "applyRotation", at = @At("HEAD"), cancellable = true, require = 0)
	private void radaraddon$telNestSpin(Vec3 localPos, float partialTicks, CallbackInfoReturnable<Vec3> cir) {
		Vec3 spun = OrdinanceTelNestOps.nestApplyRotation((ControlledContraptionEntity) (Object) this, localPos,
				partialTicks);
		if (spun != null) {
			cir.setReturnValue(spun);
		}
	}

	@Inject(method = "reverseRotation", at = @At("HEAD"), cancellable = true, require = 0)
	private void radaraddon$telNestUnspin(Vec3 localPos, float partialTicks, CallbackInfoReturnable<Vec3> cir) {
		Vec3 unspun = OrdinanceTelNestOps.nestReverseRotation((ControlledContraptionEntity) (Object) this, localPos,
				partialTicks);
		if (unspun != null) {
			cir.setReturnValue(unspun);
		}
	}

	@Inject(method = "getRotationState", at = @At("HEAD"), cancellable = true, require = 0)
	private void radaraddon$telNestRot(
			CallbackInfoReturnable<AbstractContraptionEntity.ContraptionRotationState> cir) {
		AbstractContraptionEntity.ContraptionRotationState crs = OrdinanceTelNestOps
				.nestRotationState((ControlledContraptionEntity) (Object) this);
		if (crs != null) {
			cir.setReturnValue(crs);
		}
	}

	@Inject(method = "writeAdditional", at = @At("TAIL"), require = 0)
	private void radaraddon$telNestWrite(CompoundTag compound, boolean spawnPacket, CallbackInfo ci) {
		OrdinanceTelNestOps.writeSeatNbt((Entity) (Object) this, compound);
	}

	@Inject(method = "readAdditional", at = @At("TAIL"), require = 0)
	private void radaraddon$telNestRead(CompoundTag compound, boolean spawnPacket, CallbackInfo ci) {
		OrdinanceTelNestOps.readSeatNbt((Entity) (Object) this, compound);
	}
}
