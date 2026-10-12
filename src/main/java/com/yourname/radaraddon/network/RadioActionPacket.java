package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radio.RadioBlockSfx;
import com.yourname.radaraddon.radio.RadioCommsHub;
import com.yourname.radaraddon.radio.RadioSession;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：关台 / 按键音 / 墙屏退听 */
public class RadioActionPacket {
    public static final int CLOSE = 0;       // 兼容：整台关闭
    public static final int KEY_CLICK = 1;
    public static final int CRT_CLOSE = 2;   // 关电报台，墙屏可继续听
    public static final int WALL_UNLISTEN = 3;

    public final int action;

    public RadioActionPacket(int action) {
        this.action = action;
    }

    public static void encode(RadioActionPacket p, FriendlyByteBuf b) {
        b.writeVarInt(p.action);
    }

    public static RadioActionPacket decode(FriendlyByteBuf b) {
        return new RadioActionPacket(b.readVarInt());
    }

    public static void handle(RadioActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer s = ctx.get().getSender();
            if (s == null) return;
            RadioSession before = RadioCommsHub.get(s.getUUID());
            int freq = before != null ? before.freq : 0;
            if (p.action == CLOSE) {
                RadioCommsHub.forcePttOff(s.getUUID());
                RadioCommsHub.close(s.getUUID());
                if (freq > 0) RadioCommsHub.syncPresenceFreq(s.serverLevel(), freq);
                return;
            }
            if (p.action == CRT_CLOSE) {
                RadioCommsHub.closeCrt(s.getUUID());
                if (freq > 0) RadioCommsHub.syncPresenceFreq(s.serverLevel(), freq);
                return;
            }
            if (p.action == WALL_UNLISTEN) {
                RadioCommsHub.closeWall(s.getUUID());
                if (freq > 0) RadioCommsHub.syncPresenceFreq(s.serverLevel(), freq);
                return;
            }
            if (p.action == KEY_CLICK) {
                RadioSession sess = RadioCommsHub.get(s.getUUID());
                if (sess == null) return;
                long now = System.currentTimeMillis();
                if (now - sess.lastKeyClickMs < 30) return;
                sess.lastKeyClickMs = now;
                RadioBlockSfx.playKey(s.serverLevel(), sess.displayPos, s.getUUID());
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
