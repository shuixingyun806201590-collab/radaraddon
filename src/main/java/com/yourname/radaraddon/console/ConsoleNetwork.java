package com.yourname.radaraddon.console;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 独立通道 {@code radaraddon:console}（TK-007 §3.8，照 {@code ArrayNetwork} 写法）。主通道不加包、不升协议。
 * <p>包编号<b>写死</b>（TK-007 表）：0 Act(C2S) / 1 Template(C2S, D6) / 2 PanelSync(S2C) / 3 CoreSync(S2C, D1/D2b) /
 * 4 Value(S2C) / 5 Feedback(S2C, D2b) / 6 Seat(S2C, D5)。各卡用 {@code registerMessage(编号, …)} 填自己的号，
 * 不靠注册顺序。改任何包字段 → 升 {@link #PROTOCOL}。
 */
public final class ConsoleNetwork {

    public static final String PROTOCOL = "1";
    public static final ResourceLocation ID = new ResourceLocation("radaraddon", "console");
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(ID, () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public static final int ID_ACT = 0;
    public static final int ID_TEMPLATE = 1;
    public static final int ID_PANEL_SYNC = 2;
    public static final int ID_CORE_SYNC = 3;
    public static final int ID_VALUE = 4;
    public static final int ID_FEEDBACK = 5;
    public static final int ID_SEAT = 6;

    private ConsoleNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(ID_ACT, ConsoleActPacket.class, ConsoleActPacket::encode, ConsoleActPacket::decode,
                ConsoleActPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(ID_PANEL_SYNC, ConsolePanelSyncPacket.class, ConsolePanelSyncPacket::encode,
                ConsolePanelSyncPacket::decode, ConsolePanelSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(ID_VALUE, ConsoleValuePacket.class, ConsoleValuePacket::encode, ConsoleValuePacket::decode,
                ConsoleValuePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendTo(ServerPlayer player, Object packet) {
        if (player != null) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    /** 核心/面板所在块的追踪者（船坞块同样被追踪，照 {@code ArrayNetwork.changed}）；块未加载不发。 */
    public static boolean sendTracking(ServerLevel level, BlockPos pos, Object packet) {
        if (level == null || pos == null) return false;
        // ServerChunkCache.getChunkNow 已是 LevelChunk（Java 17 不许对同类型做 instanceof 模式）
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk), packet);
        return true;
    }
}
