package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radio.RadioBlockSfx;
import com.yourname.radaraddon.radio.RadioBroadcast;
import com.yourname.radaraddon.radio.RadioCommsHub;
import com.yourname.radaraddon.radio.RadioSession;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：打开/绑定电台（CRT 或墙屏 RADIO 窗） */
public class RadioOpenPacket {
    public final BlockPos display;
    public final int freq;
    /** true=墙屏在听；false=CRT 电报台 */
    public final boolean fromWall;

    public RadioOpenPacket(BlockPos display, int freq, boolean fromWall) {
        this.display = display;
        this.freq = freq;
        this.fromWall = fromWall;
    }

    public static void encode(RadioOpenPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.display);
        b.writeVarInt(p.freq);
        b.writeBoolean(p.fromWall);
    }

    public static RadioOpenPacket decode(FriendlyByteBuf b) {
        return new RadioOpenPacket(b.readBlockPos(), b.readVarInt(), b.readBoolean());
    }

    public static void handle(RadioOpenPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer s = ctx.get().getSender();
            if (s == null) return;
            if (!ShipBlockAccess.isPlayerNear(s, s.serverLevel(), p.display, 16.0)) return;
            RadioSession sess = RadioCommsHub.open(s, p.display, p.fromWall);
            sess.freq = RadioCommsHub.clampFreq(p.freq);
            long now = System.currentTimeMillis();
            if (!p.fromWall || now - sess.lastTuneSfxMs > 800) {
                RadioBlockSfx.playTune(s.serverLevel(), p.display);
                sess.lastTuneSfxMs = now;
            }
            RadioBroadcast.syncFullLog(s);
            RadarAddonNetwork.sendToClient(s, new RadioTuneAckPacket(sess.freq, true));
            RadioCommsHub.syncPresenceFreq(s.serverLevel(), sess.freq);
        });
        ctx.get().setPacketHandled(true);
    }
}
