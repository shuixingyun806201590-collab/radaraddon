package com.yourname.radaraddon.network;

import io.netty.handler.codec.DecoderException;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Only a viewer with confirmed exposure receives this envelope. */
public record SoldierFlashPacket(float intensity, int durationTicks) {
    public SoldierFlashPacket {
        if (!(intensity > 0 && intensity <= 1) || durationTicks < 1 || durationTicks > 120)
            throw new IllegalArgumentException("Invalid stun envelope");
    }

    public static void send(ServerPlayer player, float intensity, int durationTicks) {
        ExtNetwork.sendToClient(player, new SoldierFlashPacket(intensity, durationTicks));
    }

    static void encode(SoldierFlashPacket packet, FriendlyByteBuf buf) {
        buf.writeFloat(packet.intensity).writeByte(packet.durationTicks);
    }

    static SoldierFlashPacket decode(FriendlyByteBuf buf) {
        if (buf.readableBytes() != 5) throw new DecoderException("Invalid stun envelope length");
        return new SoldierFlashPacket(buf.readFloat(), buf.readUnsignedByte());
    }

    static void handle(SoldierFlashPacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "com.yourname.radaraddon.campaign.soldier.client.SoldierFlashHud", "receive", SoldierFlashPacket.class, packet));
        ctx.get().setPacketHandled(true);
    }
}
