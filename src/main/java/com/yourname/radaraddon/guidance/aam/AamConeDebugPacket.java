package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AamConeDebugPacket {
    public final boolean enabled;

    public AamConeDebugPacket(boolean enabled) {
        this.enabled = enabled;
    }

    public static void encode(AamConeDebugPacket p, FriendlyByteBuf buf) {
        buf.writeBoolean(p.enabled);
    }

    public static AamConeDebugPacket decode(FriendlyByteBuf buf) {
        return new AamConeDebugPacket(buf.readBoolean());
    }

    public static void handle(AamConeDebugPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "aamConeDebug", AamConeDebugPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
