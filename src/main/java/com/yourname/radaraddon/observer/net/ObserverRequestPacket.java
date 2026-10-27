package com.yourname.radaraddon.observer.net;

import com.yourname.radaraddon.observer.ObserverServer;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/**
 * Client supplies an action and roster ID (or, for FOLLOW_MUNITION, an entity ID) only. Camera coordinates never control
 * the server player's position.
 */
public record ObserverRequestPacket(int action, long shipId) {
    /** RECORD_ON / RECORD_OFF (channel v3, OBS-05): the observer's client is recording; the server streams the replay feed while on. */
    public static final int START = 0, STOP = 1, SELECT = 2, HEARTBEAT = 3, FOLLOW_MUNITION = 4, UNFOLLOW = 5, RECORD_ON = 6, RECORD_OFF = 7;

    public boolean valid() {
        return action >= START && action <= RECORD_OFF && shipId >= 0
                && (action != SELECT || shipId > 0)
                && (action != FOLLOW_MUNITION || (shipId > 0 && shipId <= Integer.MAX_VALUE))
                && (action != UNFOLLOW || shipId == 0)
                && (action < RECORD_ON || shipId == 0);
    }

    /** FOLLOW_MUNITION carries the munition's entity ID in the ID field. */
    public int entityId() { return action == FOLLOW_MUNITION ? (int) shipId : -1; }

    public static void encode(ObserverRequestPacket p, FriendlyByteBuf b) {
        if (!p.valid()) throw new IllegalArgumentException("Invalid observer request");
        b.writeByte(p.action); b.writeLong(p.shipId);
    }

    public static ObserverRequestPacket decode(FriendlyByteBuf b) {
        if (b.readableBytes() != 9) throw new DecoderException("Observer request must contain 9 bytes");
        ObserverRequestPacket p = new ObserverRequestPacket(b.readUnsignedByte(), b.readLong());
        if (!p.valid()) throw new DecoderException("Invalid observer action or target");
        return p;
    }

    public static void handle(ObserverRequestPacket p, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context c = context.get();
        c.enqueueWork(() -> { if (c.getSender() != null) ObserverServer.request(c.getSender(), p); });
        c.setPacketHandled(true);
    }
}
