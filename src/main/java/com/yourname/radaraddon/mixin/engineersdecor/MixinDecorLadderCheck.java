package com.yourname.radaraddon.mixin.engineersdecor;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Engineer's Decor checks every player's feet each tick to decide whether to apply its ladder boost. */
@Pseudo
@Mixin(targets = "wile.engineersdecor.ModEngineersDecor", remap = false)
public abstract class MixinDecorLadderCheck {
    @Redirect(method = "onPlayerEvent(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;m_6147_()Z"),
            remap = false, require = 0)
    private boolean radaraddon$decorClimbableSrg(Player player) {
        return radaraddon$decorClimbable(player);
    }

    @Redirect(method = "onPlayerEvent(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;onClimbable()Z"),
            remap = false, require = 0)
    private boolean radaraddon$decorClimbableDev(Player player) {
        return radaraddon$decorClimbable(player);
    }

    @Unique
    private static boolean radaraddon$decorClimbable(Player player) {
        if (player.level() instanceof ServerLevel server && server.getServer().isSameThread()) {
            var feet = player.blockPosition();
            if (server.getChunkSource().getChunkNow(feet.getX() >> 4, feet.getZ() >> 4) == null) return false;
        }
        return player.onClimbable();
    }
}
