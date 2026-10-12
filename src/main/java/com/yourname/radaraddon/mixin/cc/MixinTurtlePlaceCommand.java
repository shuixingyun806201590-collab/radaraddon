package com.yourname.radaraddon.mixin.cc;

import com.yourname.radaraddon.munition.TurtleLaunchGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dan200.computercraft.shared.turtle.core.TurtlePlaceCommand", remap = false)
public abstract class MixinTurtlePlaceCommand {

    @Inject(
            method = "execute(Ldan200/computercraft/api/turtle/ITurtleAccess;)Ldan200/computercraft/api/turtle/TurtleCommandResult;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0)
    private void radar$cdHead(@Coerce Object turtle, CallbackInfoReturnable<?> cir) {
        TurtleLaunchGuard.atHead(turtle, cir);
    }

    @Inject(
            method = "execute(Ldan200/computercraft/api/turtle/ITurtleAccess;)Ldan200/computercraft/api/turtle/TurtleCommandResult;",
            at = @At("RETURN"),
            remap = false,
            require = 0)
    private void radar$cdTail(@Coerce Object turtle, CallbackInfoReturnable<?> cir) {
        TurtleLaunchGuard.atReturn(turtle, cir);
    }
}
