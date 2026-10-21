package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.contraption.ContraptionClimb;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 原版"走向梯子就往上爬"靠 move() 里的水平碰撞；机械动力结构的碰撞不在 move() 里，这里在推着前进时补上，
 * travel() 随后的 (horizontalCollision || jumping) && onClimbable() 就会上爬。顶层类。
 */
@Mixin(value = LocalPlayer.class)
public abstract class MixinLocalPlayerContraptionLadder {

	@Inject(method = {"move", "m_6478_"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$walkUpContraptionLadder(MoverType type, Vec3 delta, CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (type == MoverType.SELF && !self.horizontalCollision && self.zza > 0.0F && ContraptionClimb.climbing(self)) {
			self.horizontalCollision = true;
		}
	}
}
