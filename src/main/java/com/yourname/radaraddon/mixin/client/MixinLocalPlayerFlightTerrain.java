package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.dhground.client.DhGroundFlightRadius;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** LocalPlayer.tick otherwise skips passenger input when the centre terrain chunk is absent.
 * Only relax that one test. All world reads still see the real client cache. */
@Mixin(LocalPlayer.class)
public abstract class MixinLocalPlayerFlightTerrain {
    @Redirect(method = "m_8119_()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_151577_(II)Z"), remap = false, require = 0)
    private boolean radaraddon$flightTick(Level level, int x, int z) {
        return radaraddon$canTick(level, x, z);
    }

    @Redirect(method = "tick()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;hasChunkAt(II)Z"), remap = false, require = 0)
    private boolean radaraddon$flightTickDev(Level level, int x, int z) {
        return radaraddon$canTick(level, x, z);
    }

    @org.spongepowered.asm.mixin.Unique
    private boolean radaraddon$canTick(Level level, int x, int z) {
        return level.hasChunkAt(x, z) || (DhGroundFlightRadius.suspended() && ((LocalPlayer)(Object)this).isPassenger());
    }
}
