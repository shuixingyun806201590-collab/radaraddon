package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radio.RadioCommsHub;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：调频/开台确认 */
public class RadioTuneAckPacket {
    public final int freq;
    public final boolean open;

    public RadioTuneAckPacket(int freq, boolean open) {
        this.freq = freq;
        this.open = open;
    }

    public static void encode(RadioTuneAckPacket p, FriendlyByteBuf b) {
        b.writeVarInt(p.freq);
        b.writeBoolean(p.open);
    }

    public static RadioTuneAckPacket decode(FriendlyByteBuf b) {
        return new RadioTuneAckPacket(b.readVarInt(), b.readBoolean());
    }

    public static void handle(RadioTuneAckPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("radioTuneAck", RadioTuneAckPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
