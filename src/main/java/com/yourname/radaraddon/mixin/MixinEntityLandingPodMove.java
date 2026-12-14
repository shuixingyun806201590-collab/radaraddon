package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.testflight.craft.EscapeSeat;

import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 坐进登陆仓后玩家 AABB 仍是 1.8 高，会顶进地板/邻格。
 * {@code noPhysics} 在 {@code Player.tick} 开头被清掉，必须直接跳过 {@code move}/{@code isInWall}。
 * 顶层类。
 */
@Mixin(value = Entity.class, priority = 2500)
public abstract class MixinEntityLandingPodMove {

	@Inject(
			method = {"move", "m_6478_"},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$skipMoveOnLandingPod(MoverType type, Vec3 movement, CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		if (self.getVehicle() instanceof NavalLandingPodProjectile || EscapeSeat.carryingPilot(self)) {
			ci.cancel();
		}
	}

	@Inject(
			method = {"isInWall", "m_5830_"},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$notInWallOnLandingPod(CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (self.getVehicle() instanceof NavalLandingPodProjectile || EscapeSeat.carryingPilot(self)) {
			cir.setReturnValue(false);
		}
	}
}
