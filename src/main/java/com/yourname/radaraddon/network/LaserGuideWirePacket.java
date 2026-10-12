package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 同 IFF 持笔玩家：弹头 → 激光落点虚线。 */
public class LaserGuideWirePacket {
    public final double[][] segs;

    public LaserGuideWirePacket(double[][] segs) {
        this.segs = segs == null ? new double[0][] : segs;
    }

    public static void encode(LaserGuideWirePacket pkt, FriendlyByteBuf buf) {
        int n = Math.min(pkt.segs.length, 16);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            double[] s = pkt.segs[i];
            buf.writeDouble(s.length > 0 ? s[0] : 0);
            buf.writeDouble(s.length > 1 ? s[1] : 0);
            buf.writeDouble(s.length > 2 ? s[2] : 0);
            buf.writeDouble(s.length > 3 ? s[3] : 0);
            buf.writeDouble(s.length > 4 ? s[4] : 0);
            buf.writeDouble(s.length > 5 ? s[5] : 0);
        }
    }

    public static LaserGuideWirePacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0) n = 0;
        if (n > 16) n = 16;
        double[][] segs = new double[n][6];
        for (int i = 0; i < n; i++) {
            segs[i][0] = buf.readDouble();
            segs[i][1] = buf.readDouble();
            segs[i][2] = buf.readDouble();
            segs[i][3] = buf.readDouble();
            segs[i][4] = buf.readDouble();
            segs[i][5] = buf.readDouble();
        }
        return new LaserGuideWirePacket(segs);
    }

    public static void handle(LaserGuideWirePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("laserGuideWire", LaserGuideWirePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
