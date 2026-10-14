package com.yourname.radaraddon.eo.net;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Bounded input packet; no target coordinates or lock claims from the client. */
public record EoIntentPacket(BlockPos pos, UUID session, long sequence, EoAction action,
                             float yaw, float pitch, float zoom, int mode, int code, int group, UUID source) {
    /** BEGIN mode for a rack seeker opened as the corner tile: the session opens with no full-screen pod view. */
    public static final int BEGIN_SUBVIEW = 1;
    public static void encode(EoIntentPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos); b.writeUUID(p.session); b.writeLong(p.sequence); b.writeEnum(p.action);
        b.writeFloat(p.yaw); b.writeFloat(p.pitch); b.writeFloat(p.zoom);
        b.writeVarInt(p.mode); b.writeVarInt(p.code); b.writeVarInt(p.group);
        b.writeBoolean(p.source != null); if(p.source != null)b.writeUUID(p.source);
    }
    public static EoIntentPacket decode(FriendlyByteBuf b) {
        return new EoIntentPacket(b.readBlockPos(),b.readUUID(),b.readLong(),b.readEnum(EoAction.class),
                b.readFloat(),b.readFloat(),b.readFloat(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean()?b.readUUID():null);
    }
    public static void handle(EoIntentPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var player = ctx.get().getSender();
            if (player != null) com.yourname.radaraddon.eo.EoStations.handle(player,p);
        }); ctx.get().setPacketHandled(true);
    }
}
