package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodOps;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code Player.tick} 开头把 {@code noPhysics} 打成 spectator 才为真。
 * 坐在登陆仓里必须保持穿墙，否则 AABB 顶进邻格炮管会被挤下车。
 */
@Mixin(value = Player.class, priority = 1200)
public abstract class MixinPlayerLandingPodRide {

	@Inject(
			method = {"tick", "m_8119_"},
			at = @At("HEAD"),
			remap = false,
			require = 0
	)
	private void radaraddon$podKeepNoPhysicsHead(CallbackInfo ci) {
		radaraddon$holdIfRiding();
	}

	@Inject(
			method = {"tick", "m_8119_"},
			at = @At("RETURN"),
			remap = false,
			require = 0
	)
	private void radaraddon$podKeepNoPhysics(CallbackInfo ci) {
		radaraddon$holdIfRiding();
	}

	private void radaraddon$holdIfRiding() {
		Player self = (Player) (Object) this;
		if (self.getVehicle() instanceof NavalLandingPodProjectile) {
			NavalLandingPodOps.holdRider(self);
			self.setDeltaMovement(Vec3.ZERO);
		}
	}
}
