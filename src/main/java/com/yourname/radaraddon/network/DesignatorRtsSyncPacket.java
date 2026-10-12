package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 坐标指示器RTS数据同步（服务端→客户端）
 * 包含扫描结果、装定目标、雷达世界坐标
 */
public class DesignatorRtsSyncPacket {

    public final BlockPos designatorPos;
    public final List<ShipScanResult> scanResults;
    public final long designatedShipId;
    public final Vec3 designatedPos;
    public final Vec3 radarWorldPos;
    public final boolean isManualTarget;

    public DesignatorRtsSyncPacket(BlockPos designatorPos, List<ShipScanResult> scanResults,
                                    long designatedShipId, Vec3 designatedPos,
                                    Vec3 radarWorldPos, boolean isManualTarget) {
        this.designatorPos = designatorPos;
        this.scanResults = scanResults != null ? scanResults : new ArrayList<>();
        this.designatedShipId = designatedShipId;
        this.designatedPos = designatedPos != null ? designatedPos : Vec3.ZERO;
        this.radarWorldPos = radarWorldPos != null ? radarWorldPos : Vec3.ZERO;
        this.isManualTarget = isManualTarget;
    }

    public static void encode(DesignatorRtsSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.designatorPos);
        buf.writeLong(pkt.designatedShipId);
        buf.writeDouble(pkt.designatedPos.x);
        buf.writeDouble(pkt.designatedPos.y);
        buf.writeDouble(pkt.designatedPos.z);
        buf.writeDouble(pkt.radarWorldPos.x);
        buf.writeDouble(pkt.radarWorldPos.y);
        buf.writeDouble(pkt.radarWorldPos.z);
        buf.writeBoolean(pkt.isManualTarget);
        buf.writeInt(pkt.scanResults.size());
        for (ShipScanResult s : pkt.scanResults) {
            buf.writeLong(s.shipId);
            buf.writeDouble(s.center.x);
            buf.writeDouble(s.center.y);
            buf.writeDouble(s.center.z);
            buf.writeDouble(s.velocity.x);
            buf.writeDouble(s.velocity.y);
            buf.writeDouble(s.velocity.z);
            buf.writeDouble(s.maxDim);
            buf.writeDouble(s.volume);
            buf.writeDouble(s.distance);
            buf.writeUtf(s.targetType != null ? s.targetType : "");
        }
    }

    public static DesignatorRtsSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        long designatedShipId = buf.readLong();
        Vec3 designatedPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 radarWorldPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        boolean isManualTarget = buf.readBoolean();
        int count = buf.readInt();
        List<ShipScanResult> results = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long shipId = buf.readLong();
            Vec3 center = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 velocity = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            double maxDim = buf.readDouble();
            double volume = buf.readDouble();
            double distance = buf.readDouble();
            String name = buf.readUtf();
            results.add(new ShipScanResult(shipId, center, velocity, maxDim, maxDim, maxDim, volume, maxDim, distance, name));
        }
        return new DesignatorRtsSyncPacket(pos, results, designatedShipId, designatedPos, radarWorldPos, isManualTarget);
    }

    public static void handle(DesignatorRtsSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("designatorRtsSync", DesignatorRtsSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
