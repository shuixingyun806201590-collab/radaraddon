package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.vehicle.ladder.LadderPartIndex;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * BL-4: ladder parts are not in dragonParts any more, so getEntityOrPart (the interact / attack packets' target lookup,
 * ServerboundInteractPacket.getTarget) falls back to {@link LadderPartIndex}: right-click and hits on a part still reach the
 * ladder. SRG m_143317_ (MCPConfig 1.20.1-20230612.114412). Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(ServerLevel.class)
public abstract class MixinServerLevelLadderParts {

    @Inject(
            method = {"getEntityOrPart(I)Lnet/minecraft/world/entity/Entity;", "m_143317_(I)Lnet/minecraft/world/entity/Entity;"},
            at = @At("RETURN"),
            cancellable = true,
            remap = false,
            require = 1
    )
    private void radaraddon$ladderPart(int id, CallbackInfoReturnable<Entity> cir) {
        if (cir.getReturnValue() != null) return;
        Entity part = LadderPartIndex.part((ServerLevel) (Object) this, id);
        if (part != null) cir.setReturnValue(part);
    }
}
