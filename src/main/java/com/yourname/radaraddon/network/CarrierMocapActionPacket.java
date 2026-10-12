package com.yourname.radaraddon.network;

import com.yourname.radaraddon.carrier.CarrierMocapRecorder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端快捷键 → 服务端 mocap：mark / 循环 tag / 指定 tag。
 */
public final class CarrierMocapActionPacket {

    public static final byte MARK = 0;
    public static final byte CYCLE_TAG = 1;
    public static final byte TAG = 2;
    public static final byte ARM_KEYS = 3;
    public static final byte DISARM_KEYS = 4;

    private static final String[] CYCLE = {
            "takeoff", "orbit", "strike", "orbit2", "land"
    };

    public final byte action;
    public final String tag;

    public CarrierMocapActionPacket(byte action, String tag) {
        this.action = action;
        this.tag = tag == null ? "" : tag;
    }

    public static void encode(CarrierMocapActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeByte(pkt.action);
        buf.writeUtf(pkt.tag == null ? "" : pkt.tag, 32);
    }

    public static CarrierMocapActionPacket decode(FriendlyByteBuf buf) {
        return new CarrierMocapActionPacket(buf.readByte(), buf.readUtf(32));
    }

    public static void handle(CarrierMocapActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) {
                if (pkt.action == ARM_KEYS || pkt.action == DISARM_KEYS) {
                    ClientGuiDispatch.call("mocapHotkeysArm", CarrierMocapActionPacket.class, pkt);
                }
                return;
            }
            if (pkt.action == ARM_KEYS || pkt.action == DISARM_KEYS) return;
            CarrierMocapRecorder rec = CarrierMocapRecorder.get();
            if (!rec.isActive()) return;
            String msg;
            switch (pkt.action) {
                case MARK -> msg = rec.markRelease();
                case CYCLE_TAG -> msg = rec.cycleTag();
                case TAG -> msg = rec.tag(pkt.tag);
                default -> {
                    return;
                }
            }
            if (msg != null && !msg.isEmpty()) {
                player.sendSystemMessage(Component.literal(msg));
            }
        });
        ctx.get().setPacketHandled(true);
    }

    public static void syncHotkeys(ServerPlayer player, boolean armed) {
        if (player == null) return;
        RadarAddonNetwork.sendToClient(player, new CarrierMocapActionPacket(armed ? ARM_KEYS : DISARM_KEYS, ""));
    }

    public static String[] cycleTags() {
        return CYCLE;
    }
}
