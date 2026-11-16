package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.airc.game.AircDry;
import net.minecraft.world.entity.vehicle.Boat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AIRC-3: a boat reads the world's blocks itself to see whether it floats, so in a ship's dry cabin under the sea it floated
 * up through air. In a chamber, over the chamber's own water, a boat is not in water: it stands on the floor or falls.
 */
@Mixin(value = Boat.class, priority = 900)
public abstract class MixinBoatAircDry {
	@Inject(method = {"getStatus()Lnet/minecraft/world/entity/vehicle/Boat$Status;", "m_38392_()Lnet/minecraft/world/entity/vehicle/Boat$Status;"}, at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$aircBoat(CallbackInfoReturnable<Boat.Status> cir) {
		try {
			Boat.Status now = cir.getReturnValue();
			if (now != Boat.Status.IN_WATER && now != Boat.Status.UNDER_WATER && now != Boat.Status.UNDER_FLOWING_WATER) return;
			Boat self = (Boat) (Object) this;
			double surface = AircDry.surfaceAt(self.level(), self.getX(), self.getY() + 0.3, self.getZ());
			if (Double.isNaN(surface) || self.getY() < surface) return;
			cir.setReturnValue(self.onGround() ? Boat.Status.ON_LAND : Boat.Status.IN_AIR);
		} catch (Throwable t) {
			AircDry.hookFailed("boat", t);
		}
	}
}
