package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：诊断 zip 的一块。客户端收齐后写到 radaraddon/inbox。 */
public final class RadarDiagChunkPacket {

    public static final int MAX = 16 * 1024;
    private static final String HOOK = "com.yourname.radaraddon.client.RadarDiagInbox";

    public final int session;
    public final int index;
    public final int count;
    public final String name;
    public final byte[] data;

    public RadarDiagChunkPacket(int session, int index, int count, String name, byte[] data) {
        this.session = session;
        this.index = index;
        this.count = count;
        this.name = name == null ? "diag.zip" : name;
        this.data = data == null ? new byte[0] : data;
    }

    public static void encode(RadarDiagChunkPacket pkt, FriendlyByteBuf buf) {
        buf.writeVarInt(pkt.session);
        buf.writeVarInt(pkt.index);
        buf.writeVarInt(pkt.count);
        buf.writeUtf(pkt.name, 80);
        int n = Math.min(pkt.data.length, MAX);
        buf.writeVarInt(n);
        if (n > 0) buf.writeBytes(pkt.data, 0, n);
    }

    public static RadarDiagChunkPacket decode(FriendlyByteBuf buf) {
        try {
            int session = buf.readVarInt();
            int index = buf.readVarInt();
            int count = buf.readVarInt();
            String name = buf.readUtf(80);
            int n = Math.min(buf.readVarInt(), MAX);
            if (n < 0) n = 0;
            byte[] data = new byte[n];
            if (n > 0) buf.readBytes(data);
            return new RadarDiagChunkPacket(session, index, count, name, data);
        } catch (Throwable ignored) {
            return new RadarDiagChunkPacket(0, 0, 0, "", new byte[0]);
        }
    }

    public static void handle(RadarDiagChunkPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist != Dist.CLIENT) return;
            try {
                Class.forName(HOOK).getMethod("accept", RadarDiagChunkPacket.class).invoke(null, pkt);
            } catch (Throwable ignored) {}
        });
        ctx.get().setPacketHandled(true);
    }
}
