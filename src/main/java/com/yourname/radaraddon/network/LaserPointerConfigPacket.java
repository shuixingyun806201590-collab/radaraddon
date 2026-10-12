package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 手持激光指示器：IFF + 优先级。 */
public class LaserPointerConfigPacket {
    public final int handOrdinal;
    public final int iff;
    public final int priority;

    public LaserPointerConfigPacket(int handOrdinal, int iff, int priority) {
        this.handOrdinal = handOrdinal;
        this.iff = iff;
        this.priority = priority;
    }

    public static void encode(LaserPointerConfigPacket pkt, FriendlyByteBuf buf) {
        buf.writeByte(pkt.handOrdinal);
        buf.writeVarInt(pkt.iff);
        buf.writeByte(pkt.priority);
    }

    public static LaserPointerConfigPacket decode(FriendlyByteBuf buf) {
        return new LaserPointerConfigPacket(buf.readByte(), buf.readVarInt(), buf.readByte());
    }

    public static void handle(LaserPointerConfigPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            net.minecraft.world.InteractionHand hand = pkt.handOrdinal == 1
                    ? net.minecraft.world.InteractionHand.OFF_HAND
                    : net.minecraft.world.InteractionHand.MAIN_HAND;
            var stack = sender.getItemInHand(hand);
            if (!com.yourname.radaraddon.item.LaserPointerOps.isPointer(stack)) {
                stack = com.yourname.radaraddon.item.LaserPointerOps.held(sender);
            }
            if (stack == null) return;
            com.yourname.radaraddon.item.LaserPointerOps.setConfig(stack, pkt.iff, pkt.priority);
            sender.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    pkt.iff == 0
                            ? "§eIFF 已清除 · PRI " + com.yourname.radaraddon.item.LaserPointerOps.priority(stack)
                            : String.format("§aIFF %04d · PRI %d",
                            com.yourname.radaraddon.item.LaserPointerOps.iff(stack),
                            com.yourname.radaraddon.item.LaserPointerOps.priority(stack))));
        });
        ctx.get().setPacketHandled(true);
    }
}
