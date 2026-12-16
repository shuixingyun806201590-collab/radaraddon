package com.yourname.radaraddon.mixin.vmod;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pinned VMod 1.3.0. Keep the outer scheduler and both inner passes on
 * the same clock. After advancing the round-robin cursor never spin on a cold item. */
@Pseudo
@Mixin(targets="net.spaceeye.vmod.schematic.SchematicActionsQueue", remap=false)
abstract class MixinPlacementQueue {
    @ModifyExpressionValue(method="_init_$lambda$1", require=1,
            at=@At(value="INVOKE", target="Lnet/spaceeye/vmod/VMConfig$Server$Schematics;getTIMEOUT_TIME()I"))
    private static int radaraddon$slice(int original) {
        return Math.min(original, 4);
    }

    @Inject(method="_init_$lambda$1", cancellable=true, require=1,
            at=@At(value="FIELD", target="Lnet/spaceeye/vmod/schematic/SchematicActionsQueue;placeLastPosition:I",
                    opcode=org.objectweb.asm.Opcodes.PUTSTATIC, ordinal=1, shift=At.Shift.AFTER))
    private static void radaraddon$yieldCursor(CallbackInfo ci) {
        ci.cancel();
    }
}
