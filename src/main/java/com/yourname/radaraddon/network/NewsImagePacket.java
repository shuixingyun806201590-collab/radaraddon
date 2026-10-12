package com.yourname.radaraddon.network;

import com.yourname.radaraddon.newspaper.NewsDailySync;
import com.yourname.radaraddon.newspaper.NewsPaperCatalog;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 日报插图：C2S 上传/清除（OP），S2C 同步 figure + PNG。
 * 顶层类，禁止塞进 Screen。
 */
public final class NewsImagePacket {

    public final String figure;
    public final boolean clear;
    public final byte[] png;

    public NewsImagePacket(String figure, boolean clear, byte[] png) {
        this.figure = figure == null ? "" : figure;
        this.clear = clear;
        this.png = png == null ? new byte[0] : png;
    }

    public static NewsImagePacket upload(byte[] png) {
        return new NewsImagePacket("", false, png == null ? new byte[0] : png);
    }

    public static NewsImagePacket clearImage() {
        return new NewsImagePacket("", true, new byte[0]);
    }

    public static NewsImagePacket sync(String figure, byte[] png) {
        return new NewsImagePacket(figure == null ? "" : figure, false, png == null ? new byte[0] : png);
    }

    public static void encode(NewsImagePacket pkt, FriendlyByteBuf buf) {
        buf.writeUtf(pkt.figure, 96);
        buf.writeBoolean(pkt.clear);
        byte[] png = pkt.png == null ? new byte[0] : pkt.png;
        int n = Math.min(png.length, NewsPaperCatalog.MAX_IMAGE_BYTES);
        buf.writeVarInt(n);
        if (n > 0) buf.writeBytes(png, 0, n);
    }

    public static NewsImagePacket decode(FriendlyByteBuf buf) {
        String figure = buf.readUtf(96);
        boolean clear = buf.readBoolean();
        int n = buf.readVarInt();
        if (n < 0 || n > NewsPaperCatalog.MAX_IMAGE_BYTES) n = 0;
        byte[] png = new byte[n];
        if (n > 0) buf.readBytes(png);
        return new NewsImagePacket(figure, clear, png);
    }

    public static void handle(NewsImagePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) {
                NewsDailySync.applyUpload(sender, pkt.figure, pkt.png, pkt.clear);
                return;
            }
            SafeClientDispatch.run("newsImage", NewsImagePacket.class, pkt);
        });
        ctx.get().setPacketHandled(true);
    }
}
