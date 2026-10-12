package com.yourname.radaraddon.network;

import com.yourname.radaraddon.airstrike.SquadronAI;
import com.yourname.radaraddon.airstrike.Squadron;
import com.yourname.radaraddon.airstrike.SquadronRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 起飞命令包（客户端→服务端）
 * 玩家在RTS面板点击"起飞"按钮时发送
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/network/TakeoffPacket.java
 */
public class TakeoffPacket {

    private final UUID squadronId;

    public TakeoffPacket(UUID squadronId) {
        this.squadronId = squadronId;
    }

    public static void encode(TakeoffPacket pkt, FriendlyByteBuf buf) {
        buf.writeUUID(pkt.squadronId);
    }

    public static TakeoffPacket decode(FriendlyByteBuf buf) {
        return new TakeoffPacket(buf.readUUID());
    }

    public static void handle(TakeoffPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var player = ctx.get().getSender();
            if (player == null) return;

            ServerLevel level = player.serverLevel();
            Squadron sq = SquadronRegistry.get(level, pkt.squadronId);
            if (sq == null) return;

            // 只有STANDBY状态可以起飞
            if (sq.state == Squadron.State.STANDBY) {
                SquadronAI.commandTakeoff(sq);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
