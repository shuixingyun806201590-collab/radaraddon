package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radio.RadioBlockSfx;
import com.yourname.radaraddon.radio.RadioCommsHub;
import com.yourname.radaraddon.radio.RadioSession;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：PTT（松开走服务端防抖，开关键音在真正切换时播） */
public class RadioPttPacket {
    public final boolean down;

    public RadioPttPacket(boolean down) {
        this.down = down;
    }

    public static void encode(RadioPttPacket p, FriendlyByteBuf b) {
        b.writeBoolean(p.down);
    }

    public static RadioPttPacket decode(FriendlyByteBuf b) {
        return new RadioPttPacket(b.readBoolean());
    }

    public static void handle(RadioPttPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer s = ctx.get().getSender();
            if (s == null) return;
            RadioSession sess = RadioCommsHub.get(s.getUUID());
            if (sess == null || !sess.listening()) return;
            boolean was = sess.ptt;
            if (p.down) {
                RadioCommsHub.setPtt(s, true);
                if (!was) {
                    RadioBlockSfx.playPtt(s.serverLevel(), sess.displayPos, true);
                    RadioCommsHub.syncPresenceFreq(s.serverLevel(), sess.freq);
                }
            } else {
                // 防抖松开：音效在 tickDebounce 真正关断时播放
                RadioCommsHub.setPtt(s, false);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
