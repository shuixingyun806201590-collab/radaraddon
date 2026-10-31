package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * 独立通道 {@code radaraddon:console}（TK-007 3.8），照 {@code ArrayNetwork} 写法，不占主通道编号。
 * 编号按 TK-007 表<b>写死</b>，不靠注册顺序：0 Act(C2S, D2a) 1 Template(C2S, D6) 2 PanelSync(S2C, D1+D2a)
 * 3 CoreSync(S2C, D1+D2b) 4 Value(S2C, D2a) 5 Feedback(S2C, D2b) 6 Seat(S2C, D5) 7 RadarSync(S2C, D3b)。
 * 现注册 0..7 全部。改任何包字段或注册集合 → 升 {@link #PROTOCOL}；编号只追加不复用。
 * 协议 "2"（D2b）：包 3 加 Cables、包 5 新增、CRT 状态加 Video 字段（包 2/4 编码变）。
 * 协议 "3"（D3b）：包 7 新增（核心显示状态）；CRT 状态追加 AzMark/RngMark/Mti/Iff（接线值，包 2/4 编码变）。
 * 协议 "4"（D6）：包 1 {@link ConsoleTemplatePacket} 注册（说明书：摆放模板 / 只接线 / 修复）；反馈码追加 14..16 / 24..29。均未部署过。
 */
public final class ConsoleNetwork {

    public static final String PROTOCOL = "10"; // 10：FC_OWN_LOCK含手动跟踪，客户端按服务器天线占用状态让路；9：包 7 末尾加 MARK 选中目标； A4：部件 13 → 23 种、动作 STICK_TO、视频 E；FC-2：包 7 加火控席段；FC-3：敌我识别器部件
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ConsoleContent.id("console"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public static final int ID_ACT = 0;
    public static final int ID_TEMPLATE = 1;
    public static final int ID_PANEL_SYNC = 2;
    public static final int ID_CORE_SYNC = 3;
    public static final int ID_VALUE = 4;
    public static final int ID_FEEDBACK = 5;
    public static final int ID_SEAT = 6;
    public static final int ID_RADAR_SYNC = 7;

    private ConsoleNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(ID_ACT, ConsoleActPacket.class, ConsoleActPacket::encode, ConsoleActPacket::decode,
                ConsoleActPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(ID_TEMPLATE, ConsoleTemplatePacket.class, ConsoleTemplatePacket::encode,
                ConsoleTemplatePacket::decode, ConsoleTemplatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(ID_PANEL_SYNC, ConsolePanelSyncPacket.class, ConsolePanelSyncPacket::encode,
                ConsolePanelSyncPacket::decode, ConsolePanelSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(ID_CORE_SYNC, ConsoleCoreSyncPacket.class, ConsoleCoreSyncPacket::encode,
                ConsoleCoreSyncPacket::decode, ConsoleCoreSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(ID_VALUE, ConsoleValuePacket.class, ConsoleValuePacket::encode, ConsoleValuePacket::decode,
                ConsoleValuePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(ID_FEEDBACK, ConsoleFeedbackPacket.class, ConsoleFeedbackPacket::encode,
                ConsoleFeedbackPacket::decode, ConsoleFeedbackPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(ID_SEAT, ConsoleSeatPacket.class, ConsoleSeatPacket::encode, ConsoleSeatPacket::decode,
                ConsoleSeatPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(ID_RADAR_SYNC, ConsoleRadarSyncPacket.class, ConsoleRadarSyncPacket::encode,
                ConsoleRadarSyncPacket::decode, ConsoleRadarSyncPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    /** 接线 / 操作反馈（包 5）：action bar + 短音，只发给当事人。 */
    public static void feedback(ServerPlayer player, int code, String arg) {
        sendTo(player, new ConsoleFeedbackPacket(code, arg));
    }

    /** 面板部件增删 / 所属核心变化：发给追踪该区块的玩家（船坞块同样被追踪）。 */
    public static void panelChanged(ConsolePanelBlockEntity panel) {
        send(panel, ConsolePanelSyncPacket.of(panel));
    }

    /** 成员 / 线缆 / 席位变化（D2b 填 Cables 等字段）。 */
    public static void coreChanged(ConsoleCoreBlockEntity core) {
        send(core, ConsoleCoreSyncPacket.of(core));
    }

    /** 核心显示状态变化（包 7，CRT 回退用）。 */
    public static void radarChanged(ConsoleCoreBlockEntity core, ConsoleRadarSyncPacket packet) {
        send(core, packet);
    }

    /** 玩家开始追踪区块：补发该区块里的面板与核心。 */
    public static void sendChunkTo(ServerPlayer player, LevelChunk chunk) {
        if (player == null || chunk == null) return;
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (be instanceof ConsolePanelBlockEntity p) {
                sendTo(player, ConsolePanelSyncPacket.of(p));
            } else if (be instanceof ConsoleCoreBlockEntity c) {
                sendTo(player, ConsoleCoreSyncPacket.of(c));
                sendTo(player, ConsoleRadarSyncPacket.of(c));
            }
        }
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendTo(ServerPlayer player, Object packet) {
        if (player != null) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    /** 核心/面板所在块的追踪者（船坞块同样被追踪，照 {@code ArrayNetwork.changed}）；块未加载不发。 */
    public static boolean sendTracking(ServerLevel level, BlockPos pos, Object packet) {
        if (level == null || pos == null || !VsPhysics.isLiveLevel(level)) return false;
        // ServerChunkCache.getChunkNow 已是 LevelChunk（Java 17 不许对同类型做 instanceof 模式）
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk), packet);
        return true;
    }

    private static void send(BlockEntity be, Object packet) {
        if (be.getLevel() instanceof ServerLevel sl) sendTracking(sl, be.getBlockPos(), packet);
    }
}
