package com.yourname.radaraddon.newspaper;

import com.yourname.radaraddon.network.NewsImagePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** 登录 / 保存后把日报插图同步给客户端。顶层类。 */
public final class NewsDailySync {

    private NewsDailySync() {}

    public static void broadcast(MinecraftServer server) {
        if (server == null) return;
        NewsPaperSavedData data = NewsPaperSavedData.get(server);
        NewsImagePacket pkt = NewsImagePacket.sync(data.figure, data.heroPng);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            RadarAddonNetwork.sendToClient(p, pkt);
        }
    }

    public static void sendTo(ServerPlayer player) {
        if (player == null || player.server == null) return;
        NewsPaperSavedData data = NewsPaperSavedData.get(player.server);
        RadarAddonNetwork.sendToClient(player, NewsImagePacket.sync(data.figure, data.heroPng));
    }

    public static String applyUpload(ServerPlayer player, String figure, byte[] png, boolean clear) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        NewsPaperSavedData data = NewsPaperSavedData.get(player.server);
        if (figure != null && !figure.isBlank()) {
            data.figure = NewsPaperCatalog.sanitizeFigure(figure);
        }
        if (clear) {
            data.heroPng = new byte[0];
        } else if (png != null && png.length > 8) {
            byte[] ok = NewsDailyImage.acceptPng(png);
            if (ok.length < 8) return "§c只接受 PNG（请在客户端选 png/jpg，会自动转）";
            data.heroPng = ok;
        }
        data.setDirty();
        broadcast(player.server);
        if (clear) return "§a已清除自定义插图";
        if (data.heroPng.length > 8) return "§a已上传插图 " + data.heroPng.length + "B";
        return "§a已更新插图路径";
    }
}
