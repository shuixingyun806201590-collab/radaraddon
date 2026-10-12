package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 二级转台 Contraption 必须能骑在一级转台上，并跟轴承点走。
 */
@Mixin(value = AbstractContraptionEntity.class, remap = false)
public abstract class MixinContraptionTelPassenger {

	@Inject(method = {"canAddPassenger", "m_7310_"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void radaraddon$telNestPassenger(Entity passenger, CallbackInfoReturnable<Boolean> cir) {
		if (OrdinanceTelNestOps.nestPassenger(this, passenger)) {
			cir.setReturnValue(Boolean.TRUE);
		}
	}

	@Inject(method = "getPassengerPosition", at = @At("HEAD"), cancellable = true, require = 0)
	private void radaraddon$telNestSeat(Entity passenger, float partialTicks, CallbackInfoReturnable<Vec3> cir) {
		Vec3 at = OrdinanceTelNestOps.nestSeat((AbstractContraptionEntity) (Object) this, passenger, partialTicks);
		if (at != null) {
			cir.setReturnValue(at);
		}
	}

	@Inject(method = "disassemble", at = @At("HEAD"), require = 0)
	private void radaraddon$telNestDisassemble(CallbackInfo ci) {
		OrdinanceTelNestOps.disassembleRiders((AbstractContraptionEntity) (Object) this);
	}

	@Inject(method = "contraptionInitialize", at = @At("RETURN"), require = 0)
	private void radaraddon$telNestRemount(CallbackInfo ci) {
		AbstractContraptionEntity self = (AbstractContraptionEntity) (Object) this;
		OrdinanceTelNestOps.remountSaved(self, self.level());
	}
}
