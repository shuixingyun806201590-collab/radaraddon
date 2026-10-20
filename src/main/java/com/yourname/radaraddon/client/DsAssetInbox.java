package com.yourname.radaraddon.client;

import com.yourname.radaraddon.deadlystrike.DsAssetDownloadPacket;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetDownloadStore;
import com.yourname.radaraddon.client.screen.DsAiWorkbenchScreen;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Only this connection's explicitly requested downloads may write files. */
@OnlyIn(Dist.CLIENT)
public final class DsAssetInbox {
    private static final DsAssetDownloadStore STORE = new DsAssetDownloadStore();
    private static Object connection;
    private DsAssetInbox() {}
    private static long now() { return System.nanoTime() / 50_000_000L; }
    private static void checkConnection() {
        Object current = Minecraft.getInstance().getConnection();
        if (current != connection) { STORE.clear(); connection = current; }
    }
    public static void expect(String request) { checkConnection(); STORE.expect(request, now()); }
    public static void accept(DsAssetDownloadPacket pkt) {
        checkConnection();
        if (pkt == null || connection == null) return;
        Minecraft mc = Minecraft.getInstance();
        String code = STORE.accept(mc.gameDirectory.toPath().resolve("radaraddon-export"), pkt.requestId,
                pkt.name, pkt.total, pkt.hash, pkt.index, pkt.count, pkt.payload, now());
        if (!"PARTIAL".equals(code) && !"IGNORED".equals(code) && mc.screen instanceof DsAiWorkbenchScreen screen)
            screen.downloaded(pkt.requestId, "OK".equals(code) ? "已导出到 radaraddon-export/" + pkt.name : "导出保存失败：" + code);
    }
}
