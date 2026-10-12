package com.yourname.radaraddon.network;

import com.yourname.radaraddon.carrier.CarrierGhostPlane;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 航母幽灵机位姿同步（按 sessionId 分会话，不经过实体 tracking） */
public class CarrierPlaneSyncPacket {

    public final int sessionId;
    public final List<CarrierGhostPlane> planes;
    /** true=清空该 session 的客户端缓存 */
    public final boolean clear;

    public CarrierPlaneSyncPacket(int sessionId, List<CarrierGhostPlane> planes, boolean clear) {
        this.sessionId = sessionId;
        this.planes = planes != null ? planes : List.of();
        this.clear = clear;
    }

    public static void encode(CarrierPlaneSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeVarInt(pkt.sessionId);
        buf.writeBoolean(pkt.clear);
        buf.writeVarInt(pkt.planes.size());
        for (CarrierGhostPlane p : pkt.planes) p.write(buf);
    }

    public static CarrierPlaneSyncPacket decode(FriendlyByteBuf buf) {
        int sessionId = buf.readVarInt();
        boolean clear = buf.readBoolean();
        int n = buf.readVarInt();
        List<CarrierGhostPlane> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(CarrierGhostPlane.read(buf));
        return new CarrierPlaneSyncPacket(sessionId, list, clear);
    }

    public static void handle(CarrierPlaneSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("carrierPlaneSync", CarrierPlaneSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
