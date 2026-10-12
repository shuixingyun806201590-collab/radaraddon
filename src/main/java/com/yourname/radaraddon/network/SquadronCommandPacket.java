package com.yourname.radaraddon.network;

import com.yourname.radaraddon.airstrike.Squadron;
import com.yourname.radaraddon.airstrike.SquadronAI;
import com.yourname.radaraddon.airstrike.SquadronRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 中队命令包（客户端→服务端）
 *
 * 命令类型：
 * - MOVE: 移动到目标（清除航点，直接移动）
 * - ADD_WAYPOINT: 添加航点
 * - CLEAR_WAYPOINTS: 清除所有航点
 * - RETURN: 返航
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/network/SquadronCommandPacket.java
 */
public class SquadronCommandPacket {

    public enum CommandType {
        MOVE, ADD_WAYPOINT, CLEAR_WAYPOINTS, RETURN
    }

    private final UUID squadronId;
    private final CommandType type;
    private final double targetX, targetY, targetZ;

    public SquadronCommandPacket(UUID squadronId, CommandType type, double tx, double ty, double tz) {
        this.squadronId = squadronId;
        this.type = type;
        this.targetX = tx; this.targetY = ty; this.targetZ = tz;
    }

    public static void encode(SquadronCommandPacket pkt, FriendlyByteBuf buf) {
        buf.writeUUID(pkt.squadronId);
        buf.writeEnum(pkt.type);
        buf.writeDouble(pkt.targetX);
        buf.writeDouble(pkt.targetY);
        buf.writeDouble(pkt.targetZ);
    }

    public static SquadronCommandPacket decode(FriendlyByteBuf buf) {
        return new SquadronCommandPacket(buf.readUUID(), buf.readEnum(CommandType.class),
                buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(SquadronCommandPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var player = ctx.get().getSender();
            if (player == null) return;
            ServerLevel level = player.serverLevel();
            Squadron sq = SquadronRegistry.get(level, pkt.squadronId);
            if (sq == null) return;

            switch (pkt.type) {
                case MOVE -> {
                    if (sq.state == Squadron.State.CRUISING) {
                        SquadronAI.commandMove(sq, new Vec3(pkt.targetX, pkt.targetY, pkt.targetZ));
                    }
                }
                case ADD_WAYPOINT -> {
                    if (sq.state == Squadron.State.CRUISING) {
                        SquadronAI.commandAddWaypoint(sq, new Vec3(pkt.targetX, pkt.targetY, pkt.targetZ));
                    }
                }
                case CLEAR_WAYPOINTS -> {
                    sq.clearWaypoints();
                    sq.beginOrbitFromCurrentPosition();
                }
                case RETURN -> SquadronAI.commandReturn(sq);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
