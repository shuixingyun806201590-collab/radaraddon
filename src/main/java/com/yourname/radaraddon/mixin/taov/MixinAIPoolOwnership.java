package com.yourname.radaraddon.mixin.taov;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.management.AIPool;
import com.verr1.taov.unstable.management.AISpawnResult;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TAOV 0.7.21 repairs at the stored center, then moves the ship looked up by ID.
 * Both center lookups used by AISchematic.repairAt must agree with that ID before
 * removing the slot from availableAI. Never clean blocks on another claim.
 */
@Mixin(value = AIPool.class, remap = false)
public abstract class MixinAIPoolOwnership {
    @Unique private static long radarOwner$reportAfter;

    // The VS compile stub omits this method. Check the same nullable bounds
    // TAOV 0.7.21 reads at the start of repairAt, once per candidate.
    @Unique
    private static boolean radarOwner$hasBounds(org.valkyrienskies.core.api.ships.ServerShip ship) {
        try {
            return org.valkyrienskies.core.api.ships.ServerShip.class.getMethod("getShipAABB").invoke(ship) != null;
        } catch (ReflectiveOperationException unavailable) {
            return false;
        }
    }

    @Unique
    private static boolean radarOwner$ready(AIPool pool, long id) {
        var data = pool.getDataOf(id).orElse(null);
        var level = pool.getLevelOf(id).orElse(null);
        if (level == null || data == null || data.center == null || !pool.isAI(id)) return false;
        var at = pool.getShipAt(WorldBlockPos.of(level, data.center)).orElse(null);
        var owner = ValkyrienSkies.getShipManagingBlock(level, data.center);
        if (at != null && owner != null && at.getId() == id && owner.getId() == id
                && radarOwner$hasBounds(at)) return true;
        long now = System.nanoTime();
        if (radarOwner$reportAfter == 0 || now - radarOwner$reportAfter >= 0) {
            radarOwner$reportAfter = now + 5_000_000_000L;
            org.slf4j.LoggerFactory.getLogger("radaraddon").warn(
                    "[VSOwner] skipped unready TAOV slot {} center={} vs={} craft={}", id, data.center,
                    at == null ? null : at.getId(), owner == null ? null : owner.getId());
        }
        return false;
    }

    // Includes /cai spawn. When the first slot is bad, try other available ships in
    // the same call. Returning NOT_AVAILABLE avoids creating endless new blanks.
    @Inject(method = "spawn(Lcom/verr1/taov/unstable/data/schematic/SchematicKey;Lorg/joml/Vector3dc;Lorg/joml/Quaterniondc;Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;)Lcom/verr1/taov/unstable/management/AISpawnResult;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void radarOwner$choose(SchematicKey key, Vector3dc pos, Quaterniondc rot, Vector3dc vel, Vector3dc omega,
                                   CallbackInfoReturnable<AISpawnResult> cir) {
        AIPool pool = (AIPool)(Object)this;
        var ids = pool.listAvailableAI();
        if (ids.isEmpty()) return; // preserve USE_UP and TAOV's normal cold start
        for (long id : ids) {
            if (radarOwner$ready(pool, id)) {
                cir.setReturnValue(pool.spawn(id, key, pos, rot, vel, omega));
                return;
            }
        }
        cir.setReturnValue(AISpawnResult.NOT_AVAILABLE);
    }

    @Inject(method = "spawn(JLcom/verr1/taov/unstable/data/schematic/SchematicKey;Lorg/joml/Vector3dc;Lorg/joml/Quaterniondc;Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;)Lcom/verr1/taov/unstable/management/AISpawnResult;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void radarOwner$validate(long id, SchematicKey key, Vector3dc pos, Quaterniondc rot, Vector3dc vel,
                                     Vector3dc omega, CallbackInfoReturnable<AISpawnResult> cir) {
        AIPool pool = (AIPool)(Object)this;
        if (pool.isInPool(id) && !radarOwner$ready(pool, id)) cir.setReturnValue(AISpawnResult.NOT_AVAILABLE);
    }
}
