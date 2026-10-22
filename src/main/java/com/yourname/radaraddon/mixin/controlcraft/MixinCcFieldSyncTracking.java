package com.yourname.radaraddon.mixin.controlcraft;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.yourname.radaraddon.compat.controlcraft.ControlCraftSyncTargets;
import net.minecraftforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * ControlCraft 2.25 field sync (flaps, rudders...): the per-tick flush goes to the block's chunk trackers instead of
 * the whole server. See {@link ControlCraftSyncTargets}. Enabled by RadarMixinPlugin only for the 2.25 layout.
 */
@Pseudo
@Mixin(targets = "com.verr1.controlcraft.foundation.network.sync.ClientboundFieldSyncHandler", remap = false)
public abstract class MixinCcFieldSyncTracking {

    @Shadow(remap = false) @Final private SmartBlockEntity delegate;

    @Redirect(method = "flushQueued", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraftforge/network/PacketDistributor;noArg()Lnet/minecraftforge/network/PacketDistributor$PacketTarget;"))
    private PacketDistributor.PacketTarget radaraddon$trackers(PacketDistributor<?> dist) {
        return ControlCraftSyncTargets.target(dist, delegate);
    }
}
