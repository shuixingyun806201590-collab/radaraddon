package com.yourname.radaraddon.mixin.create;

import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 嵌套轴承网格要叠上面每一级的转角（最多 MAX_LEVELS 级），并按座位补帧平移。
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
		// every level above, outermost first, then this one: the same parent∘child order as nestApplyRotation
		List<ControlledContraptionEntity> chain = new ArrayList<>();
		Entity at = self;
		while (chain.size() < OrdinanceTelNestOps.MAX_LEVELS && OrdinanceTelNestOps.ridingTel(at)
				&& at.getVehicle() instanceof ControlledContraptionEntity up) {
			chain.add(0, up);
			at = up;
		}
		chain.add(self);
		TransformStack pose = TransformStack.cast(matrixStack).nudge(self.getId()).centre();
		for (ControlledContraptionEntity level : chain) {
			if (level.getRotationAxis() != null) {
				pose = pose.rotate((double) level.getAngle(partialTicks), level.getRotationAxis());
			}
		}
		pose.unCentre();
		ci.cancel();
	}
}
