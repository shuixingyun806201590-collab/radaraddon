package com.yourname.radaraddon.mixin.create;

import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 二级轴承网格要叠一级转角，并按座位补帧平移。
 */
@OnlyIn(Dist.CLIENT)
@Mixin(value = ControlledContraptionEntity.class, remap = false)
public abstract class MixinControlledContraptionTelNestRender {

	@Inject(method = "applyLocalTransforms", at = @At("HEAD"), cancellable = true, require = 0)
	private void radaraddon$telNestPose(PoseStack matrixStack, float partialTicks, CallbackInfo ci) {
		ControlledContraptionEntity self = (ControlledContraptionEntity) (Object) this;
		if (!OrdinanceTelNestOps.ridingTel(self)) {
			return;
		}
		Entity vehicle = self.getVehicle();
		if (!(vehicle instanceof ControlledContraptionEntity parent) || matrixStack == null) {
			return;
		}
		Vec3 extra = OrdinanceTelNestOps.nestRenderOffset(self, partialTicks);
		if (extra != null && extra.lengthSqr() > 1.0E-8) {
			matrixStack.translate(extra.x, extra.y, extra.z);
		}
		Direction.Axis parentAxis = parent.getRotationAxis();
		Direction.Axis childAxis = self.getRotationAxis();
		TransformStack pose = TransformStack.cast(matrixStack).nudge(self.getId()).centre();
		if (parentAxis != null) {
			pose = pose.rotate((double) parent.getAngle(partialTicks), parentAxis);
		}
		if (childAxis != null) {
			pose.rotate((double) self.getAngle(partialTicks), childAxis);
		}
		pose.unCentre();
		ci.cancel();
	}
}
