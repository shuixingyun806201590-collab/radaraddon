package com.yourname.radaraddon.network;

import com.yourname.radaraddon.minefield.GhostMine;
import com.yourname.radaraddon.minefield.GhostMineKind;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 附近幽灵雷快照。顶层类，加在协议末尾。 */
public final class GhostMineSyncPacket {
    public static final int MAX = 192;
    public final List<GhostMine> mines;

    public GhostMineSyncPacket(List<GhostMine> mines) {
        this.mines = mines == null ? List.of() : mines;
    }

    public static void encode(GhostMineSyncPacket pkt, FriendlyByteBuf buf) {
        int n = pkt.mines == null ? 0 : Math.min(MAX, pkt.mines.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            GhostMine m = pkt.mines.get(i);
            buf.writeVarInt(m.id);
            buf.writeByte(m.kind.id);
            buf.writeFloat((float) m.x);
            buf.writeFloat((float) m.y);
            buf.writeFloat((float) m.z);
            buf.writeFloat(m.yaw);
        }
    }

    public static GhostMineSyncPacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > MAX) n = 0;
        List<GhostMine> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            GhostMine m = new GhostMine();
            m.id = buf.readVarInt();
            m.kind = GhostMineKind.byId(buf.readByte());
            m.x = buf.readFloat();
            m.y = buf.readFloat();
            m.z = buf.readFloat();
            m.yaw = buf.readFloat();
            list.add(m);
        }
        return new GhostMineSyncPacket(list);
    }

    public static void handle(GhostMineSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("ghostMines", GhostMineSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
