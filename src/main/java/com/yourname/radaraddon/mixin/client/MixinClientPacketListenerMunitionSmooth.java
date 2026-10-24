package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.MunitionSmoothing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feeds server positions of this mod's weapons to MunitionSmoothing. Runs at TAIL on the client thread (the handlers
 * bounce off the network thread first). The packet position is the entity's position codec base, which both handlers
 * set to what the server sent. SRG names: handleMoveEntity m_7865_, handleTeleportEntity m_6435_. No inner classes.
 */
@Mixin(ClientPacketListener.class)
public abstract class MixinClientPacketListenerMunitionSmooth {

    @Inject(method = {"handleMoveEntity", "m_7865_"}, at = @At("TAIL"), remap = false, require = 0)
    private void radaraddon$smoothMove(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
        try {
            var level = Minecraft.getInstance().level;
            if (level == null || !packet.hasPosition()) return;
            Entity e = packet.getEntity(level);
            if (e != null) MunitionSmoothing.server(e, e.getPositionCodec().decode(0L, 0L, 0L));
        } catch (Throwable ignored) {
        }
    }

    @Inject(method = {"handleTeleportEntity", "m_6435_"}, at = @At("TAIL"), remap = false, require = 0)
    private void radaraddon$smoothTeleport(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
        try {
            var level = Minecraft.getInstance().level;
            if (level == null) return;
            Entity e = level.getEntity(packet.getId());
            if (e != null) MunitionSmoothing.server(e, new net.minecraft.world.phys.Vec3(packet.getX(), packet.getY(), packet.getZ()));
        } catch (Throwable ignored) {
        }
    }
}
