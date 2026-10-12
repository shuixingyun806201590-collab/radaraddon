package com.yourname.radaraddon.network;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.item.AamRackItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：写入手持空空挂架的冷发射设置。 */
public class AamRackSettingsPacket {

    public final InteractionHand hand;
    public final int igniteTicks;
    public final float pitchDeg;

    public AamRackSettingsPacket(InteractionHand hand, int igniteTicks, float pitchDeg) {
        this.hand = hand;
        this.igniteTicks = igniteTicks;
        this.pitchDeg = pitchDeg;
    }

    public static void encode(AamRackSettingsPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.hand);
        buf.writeVarInt(pkt.igniteTicks);
        buf.writeFloat(pkt.pitchDeg);
    }

    public static AamRackSettingsPacket decode(FriendlyByteBuf buf) {
        return new AamRackSettingsPacket(buf.readEnum(InteractionHand.class), buf.readVarInt(), buf.readFloat());
    }

    public static void handle(AamRackSettingsPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null) return;
            ItemStack stack = sp.getItemInHand(pkt.hand);
            if (!(stack.getItem() instanceof AamRackItem)) return;
            AamRackSettings.write(stack, new AamRackSettings.Data(pkt.igniteTicks, pkt.pitchDeg));
        });
        ctx.get().setPacketHandled(true);
    }
}
