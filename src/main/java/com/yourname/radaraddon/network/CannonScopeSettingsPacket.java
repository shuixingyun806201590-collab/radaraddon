package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.yourname.radaraddon.item.CannonScopeItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：写入手持炮镜的倍率/准星设置。 */
public class CannonScopeSettingsPacket {

    public final InteractionHand hand;
    public final float defaultMag;
    public final float maxMag;
    public final String reticle;

    public CannonScopeSettingsPacket(InteractionHand hand, float defaultMag, float maxMag, String reticle) {
        this.hand = hand;
        this.defaultMag = defaultMag;
        this.maxMag = maxMag;
        this.reticle = reticle == null ? CannonScopeSettings.RETICLE_BASIC : reticle;
    }

    public static void encode(CannonScopeSettingsPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.hand);
        buf.writeFloat(pkt.defaultMag);
        buf.writeFloat(pkt.maxMag);
        buf.writeUtf(pkt.reticle, 128);
    }

    public static CannonScopeSettingsPacket decode(FriendlyByteBuf buf) {
        return new CannonScopeSettingsPacket(buf.readEnum(InteractionHand.class), buf.readFloat(), buf.readFloat(), buf.readUtf(128));
    }

    public static void handle(CannonScopeSettingsPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null) return;
            ItemStack stack = sp.getItemInHand(pkt.hand);
            if (!(stack.getItem() instanceof CannonScopeItem)
                    && !(stack.getItem() instanceof com.yourname.radaraddon.item.ModernCannonScopeItem)
                    && !com.yourname.radaraddon.cannon.ModernCannonScopeBind.isScopeItem(stack)) return;
            CannonScopeSettings.write(stack, new CannonScopeSettings.Data(pkt.defaultMag, pkt.maxMag, pkt.reticle));
        });
        ctx.get().setPacketHandled(true);
    }
}
