package com.yourname.radaraddon.network;

import com.yourname.radaraddon.guidance.SeekerLampSnap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 出站导引头灯语。顶层类，加在协议末尾。
 */
public final class SeekerLampPacket {
    public static final int MAX = 16;
    public final List<SeekerLampSnap> lamps;

    public SeekerLampPacket(List<SeekerLampSnap> lamps) {
        this.lamps = lamps == null ? List.of() : lamps;
    }

    public static void encode(SeekerLampPacket pkt, FriendlyByteBuf buf) {
        int n = pkt.lamps == null ? 0 : Math.min(MAX, pkt.lamps.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            SeekerLampSnap s = pkt.lamps.get(i);
            buf.writeVarInt(s.entityId);
            buf.writeByte(s.flags);
        }
    }

    public static SeekerLampPacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > MAX) n = 0;
        List<SeekerLampSnap> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new SeekerLampSnap(buf.readVarInt(), buf.readByte()));
        }
        return new SeekerLampPacket(list);
    }

    public static void handle(SeekerLampPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("seekerLamps", SeekerLampPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
