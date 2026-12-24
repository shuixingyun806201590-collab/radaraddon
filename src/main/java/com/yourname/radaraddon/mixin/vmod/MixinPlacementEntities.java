package com.yourname.radaraddon.mixin.vmod;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.valkyrienskies.core.api.ships.QueryableShipData;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

/** VMod dereferences the remap and live ship even for empty entity lists.
 * Filter only this invocation's view. Keep the reusable schematic intact. */
@Pseudo
@Mixin(targets="net.spaceeye.vmod.schematic.SchematicActionsQueue$SchemPlacementItem", remap=false)
abstract class MixinPlacementEntities {
    @Shadow @Final private Map<Long, Long> oldToNewId;
    @Shadow @Final private ServerLevel level;

    @ModifyExpressionValue(method="place$lambda$38", require=1,
        at=@At(value="INVOKE", target="Lnet/spaceeye/valkyrien_ship_schematics/interfaces/v1/IShipSchematicDataV1;getEntityData()Ljava/util/Map;"))
    private static Map<?, ?> radaraddon$restore(Map<?, ?> data, @Coerce Object instance, Map<?, ?> infos) {
        if (data.isEmpty()) return data;
        var job = (MixinPlacementEntities)instance;
        return radaraddon$validGroups(data, job.oldToNewId, infos,
                VSGameUtilsKt.getShipObjectWorld(job.level).getAllShips());
    }

    @Unique
    private static Map<?, ?> radaraddon$validGroups(Map<?, ?> data, Map<?, ?> ids, Map<?, ?> infos,
                                                   QueryableShipData<?> ships) {
        Map<?, ?> valid = null;
        int orphaned = 0;
        String first = null;
        for (var entry : data.entrySet()) {
            Object old = entry.getKey();
            if (entry.getValue() instanceof List<?> entities && !entities.isEmpty()) {
                Object id = ids.get(old);
                String reason;
                if (!(id instanceof Long mapped)) reason = "missing remap";
                else if (ships.getById(mapped) == null) reason = "missing ship";
                else if (infos.get(old) == null) reason = "missing pose";
                else continue;
                if (first == null) first = reason + " old=" + old + " new=" + id;
                orphaned++;
            }
            if (valid == null) valid = new LinkedHashMap<>(data);
            valid.remove(old);
        }
        if (orphaned != 0) System.getLogger("radaraddon").log(System.Logger.Level.WARNING,
                "[VMod] Skipped orphan entity groups=" + orphaned + ", first " + first);
        return valid == null ? data : valid;
    }
}
