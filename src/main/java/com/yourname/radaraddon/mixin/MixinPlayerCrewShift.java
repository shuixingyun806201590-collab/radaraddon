package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.testflight.craft.EscapeSeat;

import com.yourname.radaraddon.crew.CrewShiftGate;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * CREW-P3 (card 3.1, TK-018 #16): in one of our crew seats a Shift tap opens the gun sight; vanilla's Shift dismount
 * (Player.wantsToStopRiding = isShiftKeyDown, read by the server's rideTick) waits until Shift has been held 0.6 s
 * ({@link CrewShiftGate#holds}). Nothing else changes: getting off by code does not ask this method. {@code require = 0} (card
 * review 8.2 H2): a signature that does not match must not crash the game - {@link CrewShiftGate} notices the hook never runs
 * and says so (Shift then gets off at once, as vanilla; the sight key still works).
 */
@Mixin(Player.class)
public abstract class MixinPlayerCrewShift {
	@Inject(method = {"wantsToStopRiding()Z", "m_36342_()Z"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$crewShiftHold(CallbackInfoReturnable<Boolean> cir) {
		Player self = (Player) (Object) this;
		if (!self.level().isClientSide) CrewShiftGate.hooked = true;
		// Player.rideTick skips passenger positioning on a rejected Shift dismount.
		if (EscapeSeat.carryingPilot(self) || CrewShiftGate.holds(self)) cir.setReturnValue(false);
	}
}
