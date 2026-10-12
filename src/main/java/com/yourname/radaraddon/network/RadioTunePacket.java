package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radio.RadioBlockSfx;
import com.yourname.radaraddon.radio.RadioBroadcast;
import com.yourname.radaraddon.radio.RadioCommsHub;
import com.yourname.radaraddon.radio.RadioSession;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：调频 */
public class RadioTunePacket {
    public final int freq;

    public RadioTunePacket(int freq) {
        this.freq = freq;
    }

    public static void encode(RadioTunePacket p, FriendlyByteBuf b) {
        b.writeVarInt(p.freq);
    }

    public static RadioTunePacket decode(FriendlyByteBuf b) {
        return new RadioTunePacket(b.readVarInt());
    }

    public static void handle(RadioTunePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer s = ctx.get().getSender();
            if (s == null) return;
            RadioSession sess = RadioCommsHub.get(s.getUUID());
            if (sess == null) return;
            RadioCommsHub.tune(s, p.freq);
            RadioBlockSfx.playTune(s.serverLevel(), sess.displayPos);
            RadioBroadcast.syncFullLog(s);
            RadarAddonNetwork.sendToClient(s, new RadioTuneAckPacket(sess.freq, true));
            RadioCommsHub.syncPresenceFreq(s.serverLevel(), sess.freq);
        });
        ctx.get().setPacketHandled(true);
    }
}
