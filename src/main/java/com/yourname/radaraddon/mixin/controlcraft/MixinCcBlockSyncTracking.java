package com.yourname.radaraddon.mixin.controlcraft;

import com.yourname.radaraddon.compat.controlcraft.ControlCraftSyncTargets;
import net.minecraftforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * ControlCraft 2.25 block entities that broadcast their own state packet: camera pitch / yaw, slider distance,
 * propeller speed, jet-rudder angles. To the block's chunk trackers (remote camera viewers included, ControlCraft adds
 * them to ChunkMap.getPlayers). See {@link ControlCraftSyncTargets}. Enabled by RadarMixinPlugin per target.
 */
@Pseudo
@Mixin(targets = {
        "com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity",
        "com.verr1.controlcraft.content.blocks.slider.AbstractSlider",
        "com.verr1.controlcraft.content.blocks.propeller.PropellerBlockEntity",
        "com.verr1.controlcraft.content.blocks.jet.JetRudderBlockEntity"
}, remap = false)
public abstract class MixinCcBlockSyncTracking {

    @Redirect(method = {"syncClient", "syncForOtherPlayers", "setPitchYawForceServer"}, remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false,
                    target = "Lnet/minecraftforge/network/PacketDistributor;noArg()Lnet/minecraftforge/network/PacketDistributor$PacketTarget;"))
    private PacketDistributor.PacketTarget radaraddon$trackers(PacketDistributor<?> dist) {
        return ControlCraftSyncTargets.target(dist, this);
    }
}
