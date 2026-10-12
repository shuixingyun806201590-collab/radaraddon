package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** S2C：同频在听列表 */
public class RadioPresencePacket {
    public final int freq;
    public final List<RadioPresenceMember> members;

    public RadioPresencePacket(int freq, List<RadioPresenceMember> members) {
        this.freq = freq;
        this.members = members;
    }

    public static void encode(RadioPresencePacket p, FriendlyByteBuf b) {
        b.writeVarInt(p.freq);
        b.writeVarInt(p.members.size());
        for (RadioPresenceMember m : p.members) {
            b.writeUtf(m.callsign, 16);
            b.writeBoolean(m.ptt);
        }
    }

    public static RadioPresencePacket decode(FriendlyByteBuf b) {
        int freq = b.readVarInt();
        int n = b.readVarInt();
        List<RadioPresenceMember> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new RadioPresenceMember(b.readUtf(16), b.readBoolean()));
        }
        return new RadioPresencePacket(freq, list);
    }

    public static void handle(RadioPresencePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("radioPresence", RadioPresencePacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
