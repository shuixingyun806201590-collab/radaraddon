package com.yourname.radaraddon.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** S2C: a round ended. kind: 0 block, 1 ship, 2 body, 3 prox, 4 expire. */
public final class RcwsImpactPacket {
    public static final byte BLOCK = 0;
    public static final byte SHIP = 1;
    public static final byte BODY = 2;
    public static final byte PROX = 3;
    public static final byte EXPIRE = 4;
    public static final byte DUAL_MG = 5, DUAL_GL = 6;

    public final int roundId;
    public final Vec3 at;
    public final byte kind;

    public RcwsImpactPacket(int roundId, Vec3 at, byte kind) {
        this.roundId = roundId;
        this.at = at == null ? Vec3.ZERO : at;
        this.kind = kind;
    }

    public static void encode(RcwsImpactPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.roundId);
        buf.writeDouble(p.at.x);
        buf.writeDouble(p.at.y);
        buf.writeDouble(p.at.z);
        buf.writeByte(p.kind);
    }

    public static RcwsImpactPacket decode(FriendlyByteBuf buf) {
        return new RcwsImpactPacket(buf.readVarInt(),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readByte());
    }

    public static void handle(RcwsImpactPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "com.yourname.radaraddon.client.rcws.RcwsTracerRenderer", "onImpact", RcwsImpactPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
