package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.crew.CrewShiftGate;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * CREW-P3 (card 3.1, TK-018 #16): in one of our crew seats a Shift tap opens the gun sight; vanilla's Shift dismount
 * (Player.wantsToStopRiding = isShiftKeyDown, read by the server's rideTick) waits until Shift has been held 0.6 s
 * ({@link CrewShiftGate#holds}). Nothing else changes: getting off by code does not ask this method.
 */
@Mixin(Player.class)
public abstract class MixinPlayerCrewShift {
	@Inject(method = {"wantsToStopRiding()Z", "m_36342_()Z"}, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
	private void radaraddon$crewShiftHold(CallbackInfoReturnable<Boolean> cir) {
		if (CrewShiftGate.holds((Player) (Object) this)) cir.setReturnValue(false);
	}
}
