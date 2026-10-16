package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.RunwayBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 跑道检测请求包（客户端→服务端）
 * 玩家右键跑道方块时请求检测并显示粒子
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/network/RunwayCheckPacket.java
 */
public class RunwayCheckPacket {

    private final BlockPos runwayPos;

    public RunwayCheckPacket(BlockPos runwayPos) {
        this.runwayPos = runwayPos;
    }

    public static void encode(RunwayCheckPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.runwayPos);
    }

    public static RunwayCheckPacket decode(FriendlyByteBuf buf) {
        return new RunwayCheckPacket(buf.readBlockPos());
    }

    public static void handle(RunwayCheckPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.runwayPos)) return;

            var level = player.serverLevel();
            var be = level.getBlockEntity(pkt.runwayPos);
            if (be instanceof RunwayBlockEntity runway) {
                runway.checkAndShowParticles(player);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
