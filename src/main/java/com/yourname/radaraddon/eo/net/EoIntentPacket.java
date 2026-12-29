package com.yourname.radaraddon.eo.net;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/**
 * Bounded input packet; no lock claims from the client. {@code point} is only an AIM_WORLD sight point: the server
 * turns it into a direction from its own optics and measures everything itself.
 */
public record EoIntentPacket(BlockPos pos, UUID session, long sequence, EoAction action,
                             float yaw, float pitch, float zoom, int mode, int code, int group, UUID source, Vec3 point) {
    /** BEGIN mode for a rack seeker opened as the corner tile: the session opens with no full-screen pod view. */
    public static final int BEGIN_SUBVIEW = 1;
    /** Mouse-flight subview; may command a real, available designator on this aircraft without taking the main view. */
    public static final int BEGIN_FLIGHT_SUBVIEW = 2;
    /** ENTER from the flight view requests a native pod on the pilot's own ship. */
    public static final int ENTER_FLIGHT_SUBVIEW = 2;
    /** TRACK from a deliberate pilot press. Ordinary TRACK carries a seeker mode ordinal. */
    public static final int TRACK_TURRET = 0x100;
    /** AIM_WORLD mode bit: the operator is moving the sight (the server follows it, not its own track). */
    public static final int AIM_SLEWING = 1;
    public EoIntentPacket(BlockPos pos, UUID session, long sequence, EoAction action,
                          float yaw, float pitch, float zoom, int mode, int code, int group, UUID source) {
        this(pos, session, sequence, action, yaw, pitch, zoom, mode, code, group, source, null);
    }
    public static void encode(EoIntentPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos); b.writeUUID(p.session); b.writeLong(p.sequence); b.writeEnum(p.action);
        b.writeFloat(p.yaw); b.writeFloat(p.pitch); b.writeFloat(p.zoom);
        b.writeVarInt(p.mode); b.writeVarInt(p.code); b.writeVarInt(p.group);
        b.writeBoolean(p.source != null); if(p.source != null)b.writeUUID(p.source);
        b.writeBoolean(p.point != null);
        if (p.point != null) { b.writeDouble(p.point.x); b.writeDouble(p.point.y); b.writeDouble(p.point.z); }
    }
    public static EoIntentPacket decode(FriendlyByteBuf b) {
        return new EoIntentPacket(b.readBlockPos(),b.readUUID(),b.readLong(),b.readEnum(EoAction.class),
                b.readFloat(),b.readFloat(),b.readFloat(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean()?b.readUUID():null,
                b.readBoolean()?new Vec3(b.readDouble(),b.readDouble(),b.readDouble()):null);
    }
    public static void handle(EoIntentPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var player = ctx.get().getSender();
            if (player != null) com.yourname.radaraddon.eo.EoStations.handle(player,p);
        }); ctx.get().setPacketHandled(true);
    }
}
