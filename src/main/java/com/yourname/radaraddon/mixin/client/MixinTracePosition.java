package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.perf.FlightTraceContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ClientPacketListener.class, remap=false)
abstract class MixinTracePosition {
    @Unique private Vec3 radaraddon$beforePosition;

    @Inject(method={"handleMovePlayer","m_5682_"}, at=@At("HEAD"), require=0)
    private void radaraddon$beforeJump(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (client.isSameThread())
            radaraddon$beforePosition = client.player == null ? null : client.player.position();
    }

    @Inject(method={"handleMovePlayer","m_5682_"}, at=@At("RETURN"), require=0)
    private void radaraddon$afterJump(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread()) return;
        if (radaraddon$beforePosition != null && client.player != null
                && client.player.position().distanceToSqr(radaraddon$beforePosition) >= 1024)
            FlightTraceContext.corrected(System.nanoTime());
        radaraddon$beforePosition = null;
    }
}
