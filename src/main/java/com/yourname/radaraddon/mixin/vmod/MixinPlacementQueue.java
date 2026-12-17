package com.yourname.radaraddon.mixin.vmod;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import java.util.List;
import kotlin.Pair;
import kotlin.Unit;
import kotlin.jvm.internal.Ref;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.core.api.ships.ServerShip;

/** VMod 1.3.0 subscribes a one-shot callback with its own tick counter.
 * Preserve native creation and first writes within the same tick. Only defer
 * the finalizer, before any attachment, teleport or entity callback runs. */
@Pseudo
@Mixin(targets="net.spaceeye.vmod.schematic.SchematicActionsQueue", remap=false)
abstract class MixinPlacementQueue {
    // The compile-only Ship stub exposes getId only. Query the actual
    // VS interface used by VMod, once per part at finalization, never per block.
    @org.spongepowered.asm.mixin.Unique
    private static boolean radaraddon$missingBounds(ServerShip ship) {
        try {
            return ServerShip.class.getMethod("getShipAABB").invoke(ship) == null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot inspect VMod ship bounds", e);
        }
    }

    @ModifyExpressionValue(method="lambda$1$lambda$0", require=1,
        at=@At(value="INVOKE", target="Lnet/spaceeye/vmod/schematic/SchematicActionsQueue$SchemPlacementItem;getCreatedShips()Ljava/util/List;"))
    private static List<?> radaraddon$checkBounds(List<?> created,
            @Local(argsOnly=true, index=0) Ref.IntRef ticks,
            @Share("radaraddon$pending") LocalBooleanRef pending) {
        // Native attempts start at 3. Never wait forever on an empty part.
        if (ticks.element < 43) {
            for (Object row : created) {
                if (row instanceof Pair<?,?> pair && pair.getSecond() instanceof ServerShip ship
                        && radaraddon$missingBounds(ship)) {
                    pending.set(true);
                    break;
                }
            }
        }
        return created;
    }

    @Inject(method="lambda$1$lambda$0", cancellable=true, require=1,
        at=@At(value="INVOKE", target="Lnet/spaceeye/vmod/schematic/SchematicActionsQueue$SchemPlacementItem;getCenterPositions()Ljava/util/Map;"))
    private static void radaraddon$awaitBounds(CallbackInfoReturnable<Unit> ci,
            @Share("radaraddon$pending") LocalBooleanRef pending) {
        // The original unsubscribe follows postPlacementFn. Leave it subscribed on retry.
        if (pending.get()) ci.setReturnValue(Unit.INSTANCE);
    }
}
