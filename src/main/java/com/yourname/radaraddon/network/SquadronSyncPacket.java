package com.yourname.radaraddon.network;

import com.yourname.radaraddon.airstrike.Squadron;
import com.yourname.radaraddon.airstrike.Waypoint;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.*;
import java.util.function.Supplier;

/**
 * 中队数据同步包（服务端→客户端）
 *
 * 借鉴MC RTS Carrier：同步航点队列、中队中心位置
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/network/SquadronSyncPacket.java
 */
public class SquadronSyncPacket {

    private final BlockPos controllerPos;
    public final List<SquadronSyncData> squadrons;
    public final List<long[]> scanTargets;

    public SquadronSyncPacket(BlockPos controllerPos, Collection<Squadron> squadrons) {
        this.controllerPos = controllerPos;
        this.squadrons = new ArrayList<>();
        this.scanTargets = new ArrayList<>();

        for (Squadron sq : squadrons) {
            SquadronSyncData data = new SquadronSyncData();
            data.id = sq.id;
            data.callsign = sq.callsign;
            data.state = sq.state;
            data.centerX = sq.x;
            data.centerY = sq.y;
            data.centerZ = sq.z;
            data.holdX = sq.holdX;
            data.holdZ = sq.holdZ;
            data.orbitAngle = sq.orbitAngle;

            for (var p : sq.planes) {
                data.planePositions.add(p.position);
                data.planeYaws.add(p.yaw);
                data.planeVisible.add(p.visible);
            }

            // 航点
            data.waypoints.addAll(sq.waypoints);

            this.squadrons.add(data);
        }
    }

    // ── 序列化 ──

    public static void encode(SquadronSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.controllerPos);
        buf.writeVarInt(pkt.squadrons.size());

        for (SquadronSyncData sd : pkt.squadrons) {
            buf.writeUUID(sd.id);
            buf.writeUtf(sd.callsign);
            buf.writeEnum(sd.state);
            buf.writeDouble(sd.centerX);
            buf.writeDouble(sd.centerY);
            buf.writeDouble(sd.centerZ);
            buf.writeDouble(sd.holdX);
            buf.writeDouble(sd.holdZ);
            buf.writeDouble(sd.orbitAngle);

            // 飞机
            for (int i = 0; i < 10; i++) {
                Vec3 pos = sd.planePositions.size() > i ? sd.planePositions.get(i) : Vec3.ZERO;
                buf.writeDouble(pos.x);
                buf.writeDouble(pos.y);
                buf.writeDouble(pos.z);
                buf.writeFloat(sd.planeYaws.size() > i ? sd.planeYaws.get(i) : 0);
                buf.writeBoolean(sd.planeVisible.size() > i && sd.planeVisible.get(i));
            }

            // 航点
            buf.writeVarInt(sd.waypoints.size());
            for (Waypoint wp : sd.waypoints) {
                buf.writeDouble(wp.x);
                buf.writeDouble(wp.y);
                buf.writeDouble(wp.z);
                buf.writeBoolean(wp.attack);
            }
        }

        // 扫描目标
        buf.writeVarInt(pkt.scanTargets.size());
        for (long[] t : pkt.scanTargets) {
            buf.writeLong(t[0]);
            buf.writeLong(t[1]);
            buf.writeLong(t[2]);
            buf.writeLong(t[3]);
        }
    }

    public static SquadronSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int squadronCount = buf.readVarInt();
        List<SquadronSyncData> squadrons = new ArrayList<>();

        for (int s = 0; s < squadronCount; s++) {
            SquadronSyncData sd = new SquadronSyncData();
            sd.id = buf.readUUID();
            sd.callsign = buf.readUtf();
            sd.state = buf.readEnum(Squadron.State.class);
            sd.centerX = buf.readDouble();
            sd.centerY = buf.readDouble();
            sd.centerZ = buf.readDouble();
            sd.holdX = buf.readDouble();
            sd.holdZ = buf.readDouble();
            sd.orbitAngle = buf.readDouble();

            for (int i = 0; i < 10; i++) {
                sd.planePositions.add(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
                sd.planeYaws.add(buf.readFloat());
                sd.planeVisible.add(buf.readBoolean());
            }

            int wpCount = buf.readVarInt();
            for (int w = 0; w < wpCount; w++) {
                sd.waypoints.add(new Waypoint(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean()));
            }

            squadrons.add(sd);
        }

        int targetCount = buf.readVarInt();
        List<long[]> targets = new ArrayList<>();
        for (int t = 0; t < targetCount; t++) {
            targets.add(new long[]{buf.readLong(), buf.readLong(), buf.readLong(), buf.readLong()});
        }

        SquadronSyncPacket pkt = new SquadronSyncPacket(pos, java.util.Collections.emptyList());
        pkt.squadrons.clear();
        pkt.squadrons.addAll(squadrons);
        pkt.scanTargets.addAll(targets);
        return pkt;
    }

    // ── 处理 ──

    public static void handle(SquadronSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("squadronSync", SquadronSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
