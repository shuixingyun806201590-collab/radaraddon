package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhPoiDemandPacket;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;

/** A combined terrain viewer requests native roads without opting into city construction. */
final class DhPoiClient {
    private static final DhPoiClientLease LEASE = new DhPoiClientLease();
    private DhPoiClient() {}

    static void tick(Minecraft mc) { update(mc, requested(mc)); }

    private static int recheck;
    private static boolean rendering;
    private static boolean requested(Minecraft mc) {
        if ((!DhGroundConfig.nativeTerrain() && !DhGroundConfig.legacyTerrain()) || mc.level == null
                || mc.player == null || mc.level.dimensionType().hasCeiling()) {
            recheck = 0;
            return false;
        }
        if (--recheck <= 0) {
            rendering = DhGroundMeshDh.renderingEnabled(false);
            recheck = 20;
        }
        return rendering;
    }

    private static void update(Minecraft mc, boolean requested) {
        var listener = mc.getConnection();
        var connection = listener == null ? null : listener.getConnection();
        boolean canSend = connection != null && connection.isConnected()
                && DhGroundNetwork.CHANNEL.isRemotePresent(connection);
        DhPoiDemandPacket packet = LEASE.tick(connection, mc.level, canSend, requested, DhGroundConfig.poiRadius(), DhGroundConfig.legacyTerrain());
        if (packet != null) DhGroundNetwork.CHANNEL.sendToServer(packet);
    }

    /** LoggingOut may already have lost its channel; the server also expires/discards abandoned leases. */
    static void stop(Minecraft mc) {
        update(mc, false);
        LEASE.clear();
        recheck = 0;
    }

    static String status() {
        if (!DhGroundConfig.client()) return "[DhView] 扩展已停用（client.enabled=false）；DH 与独立云层仍使用各自设置";
        String mode = DhGroundConfig.terrainMode();
        if ("off".equals(mode)) return "[DhView] off：扩展地形与据点预备已停用；DH 与独立云层仍使用各自设置";
        if ("legacy".equals(mode)) return "[DhView] legacy：FarMesh；道路预热" + (LEASE.advertised() ? "已请求" : "休眠") + "，未订阅据点；从 native/off 切入后重进世界以刷新 DH 覆盖数据；独立云层设置不变";
        if (!ModList.get().isLoaded("distanthorizons"))
            return "[DhView] native：未安装 DH，扩展地形与据点预备停用；保留原版，独立云层设置不变";
        return "[DhView] native：DH 原生远景；城市/据点预备" + (LEASE.advertised() ? "已请求" : "等待可用世界与连接")
                + "，请求范围 " + DhGroundConfig.poiRadius() + " 格（受服务端限制）；实际可见距离由 DH 决定；独立云层设置不变";
    }
}
