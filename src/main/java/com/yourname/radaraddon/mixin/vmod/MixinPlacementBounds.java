package com.yourname.radaraddon.mixin.vmod;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.ArrayList;
import java.util.List;
import kotlin.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.api.ships.ServerShip;

/** Guard the exact zip used by the positioning loop, after ship/pose pairing.
 * The original lists, IDs, attachment map and final cleanup stay intact. */
@Pseudo
@Mixin(targets="net.spaceeye.vmod.schematic.VModShipSchematicV2Kt", remap=false)
abstract class MixinPlacementBounds {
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

    @ModifyExpressionValue(method="placeAt$lambda$3", require=1,
        at=@At(value="INVOKE", target="Lkotlin/collections/CollectionsKt;zip(Ljava/lang/Iterable;Ljava/lang/Iterable;)Ljava/util/List;"))
    private static List<?> radaraddon$readyPairs(List<?> poses) {
        ArrayList<Object> ready = null;
        for (int i=0; i<poses.size(); i++) {
            Object row = poses.get(i);
            if (row instanceof Pair<?,?> pair && pair.getFirst() instanceof ServerShip ship
                    && radaraddon$missingBounds(ship)) {
                if (ready == null) ready = new ArrayList<>(poses.subList(0,i));
                var provider = ship.getTransformProvider();
                if (provider != null && provider.getClass().getName().equals(
                        "net.spaceeye.vmod.transformProviders.SchemTempPositionSetter"))
                    ship.setTransformProvider(null);
                System.getLogger("radaraddon").log(System.Logger.Level.WARNING,
                        "[VMod] No bounds at placement finalization, skipped pose for ship " + ship.getId());
            } else if (ready != null) ready.add(row);
        }
        return ready == null ? poses : ready;
    }
}
