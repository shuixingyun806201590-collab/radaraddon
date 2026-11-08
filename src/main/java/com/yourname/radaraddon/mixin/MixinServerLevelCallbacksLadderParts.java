package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.vehicle.ladder.LadderPartIndex;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * BL-4: the server's tracking callbacks put a multipart entity's parts into dragonParts, which every Level.getEntities walks
 * whole (spark k4o903l3G9: 14 ladders = 854 parts, ~20% of the main thread). For a boarding ladder the
 * {@code isMultipartEntity()} test answers false and the ladder goes to {@link LadderPartIndex} instead; other entities
 * get their own answer. Forge 1.20.1-47.2.0 ServerLevel.java.patch: onTrackingStart (m_141985_) / onTrackingEnd (m_141981_)
 * each test it once, before the parts loop. Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(targets = "net.minecraft.server.level.ServerLevel$EntityCallbacks")
public abstract class MixinServerLevelCallbacksLadderParts {

    @Redirect(
            method = {"onTrackingStart(Lnet/minecraft/world/entity/Entity;)V", "m_141985_(Lnet/minecraft/world/entity/Entity;)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;isMultipartEntity()Z"),
            remap = false,
            require = 1
    )
    private boolean radaraddon$ladderStart(Entity entity) {
        return LadderPartIndex.trackStart(entity);
    }

    @Redirect(
            method = {"onTrackingEnd(Lnet/minecraft/world/entity/Entity;)V", "m_141981_(Lnet/minecraft/world/entity/Entity;)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;isMultipartEntity()Z"),
            remap = false,
            require = 1
    )
    private boolean radaraddon$ladderEnd(Entity entity) {
        return LadderPartIndex.trackEnd(entity);
    }
}
