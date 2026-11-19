package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.VsPhysics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.ServerShip;

/**
 * CREW-P1 card 3.3b: VS 2.3.0-beta.10 {@code ShipObjectServerWorld.deleteShip(ServerShip)} (javap of the beta.10 jar:
 * {@code public void deleteShip(org.valkyrienskies.core.api.ships.ServerShip)}) - tell {@link VsPhysics#shipDeleting} first,
 * while the ship and its transform still exist. Needed because the shipyard chunk unloads within a tick or two of the deletion
 * and carries any entity in it out of the world (container real-VS spike 11-17); polling cannot catch that window. Only calls
 * the VsPhysics listener entry, never a feature class. require = 0: a VS without this method logs nothing here and the crew
 * falls back to its polling (which logs a WARN when it has to act).
 */
@Mixin(targets = "org.valkyrienskies.core.impl.game.ships.ShipObjectServerWorld", remap = false)
public abstract class MixinVsServerDeleteShip {

    @Inject(method = "deleteShip(Lorg/valkyrienskies/core/api/ships/ServerShip;)V", at = @At("HEAD"), remap = false, require = 0)
    private void radar$beforeDelete(ServerShip ship, CallbackInfo ci) {
        VsPhysics.shipDeleting(ship);
    }
}
