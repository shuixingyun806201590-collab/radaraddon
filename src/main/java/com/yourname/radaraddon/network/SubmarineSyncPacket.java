package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.SubmersibleControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SubmarineSyncPacket {
    public final BlockPos pos;
    public final double targetAlt, currentAlt, lastForce;
    public final boolean connected, enabled, forceReady, boHint;

    public SubmarineSyncPacket(BlockPos pos, double targetAlt, double currentAlt, boolean connected,
                               boolean enabled, boolean forceReady, double lastForce, boolean boHint) {
        this.pos = pos;
        this.targetAlt = targetAlt;
        this.currentAlt = currentAlt;
        this.connected = connected;
        this.enabled = enabled;
        this.forceReady = forceReady;
        this.lastForce = lastForce;
        this.boHint = boHint;
    }

    public static void encode(SubmarineSyncPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos);
        b.writeDouble(p.targetAlt);
        b.writeDouble(p.currentAlt);
        b.writeBoolean(p.connected);
        b.writeBoolean(p.enabled);
        b.writeBoolean(p.forceReady);
        b.writeDouble(p.lastForce);
        b.writeBoolean(p.boHint);
    }

    public static SubmarineSyncPacket decode(FriendlyByteBuf b) {
        return new SubmarineSyncPacket(
                b.readBlockPos(), b.readDouble(), b.readDouble(), b.readBoolean(),
                b.readBoolean(), b.readBoolean(), b.readDouble(), b.readBoolean());
    }

    public static void handle(SubmarineSyncPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("submarineSync", SubmarineSyncPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
