package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.BlueprintImportResultPacket;
import com.yourname.radaraddon.network.BlueprintTransferPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.shipyard.BlueprintImportOps;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;
import java.util.UUID;

/** 客户端：收导出文件、发上传分片、记住审查报价。 */
public final class BlueprintImportClient {

    public static volatile BlueprintImportResultPacket lastResult;
    private static byte[][] downloadParts;
    private static int downloadTotal;
    private static int downloadSize;
    private static String downloadName = "ship";

    private BlueprintImportClient() {}

    public static void onTransfer(BlueprintTransferPacket pkt) {
        if (pkt == null) return;
        if (pkt.kind == BlueprintTransferPacket.Kind.DOWNLOAD_BEGIN) {
            downloadName = pkt.name == null || pkt.name.isBlank() ? "ship" : pkt.name;
            downloadTotal = Math.max(1, pkt.total);
            downloadSize = pkt.size;
            downloadParts = new byte[downloadTotal][];
            return;
        }
        if (pkt.kind == BlueprintTransferPacket.Kind.DOWNLOAD_CHUNK) {
            if (downloadParts == null || pkt.index < 0 || pkt.index >= downloadParts.length) return;
            downloadParts[pkt.index] = pkt.payload;
            boolean done = true;
            int got = 0;
            for (byte[] p : downloadParts) {
                if (p == null) {
                    done = false;
                    break;
                }
                got += p.length;
            }
            if (!done) return;
            byte[] all = new byte[got];
            int o = 0;
            for (byte[] p : downloadParts) {
                System.arraycopy(p, 0, all, o, p.length);
                o += p.length;
            }
            downloadParts = null;
            try {
                Path dest = BlueprintLocalFiles.write(downloadName, all);
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "§a蓝图已保存 " + dest.getFileName() + "（" + all.length + "B）"), false);
                }
                if (mc.screen instanceof com.yourname.radaraddon.client.screen.ShipYardScreen screen) {
                    screen.refreshLocalBlueprints();
                }
            } catch (Exception e) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "§c保存蓝图失败: " + e.getMessage()), false);
                }
            }
        }
    }

    public static void onResult(BlueprintImportResultPacket pkt) {
        lastResult = pkt;
        Minecraft mc = Minecraft.getInstance();
        BlueprintReviewHud.onResult(pkt);
        if (mc.screen instanceof com.yourname.radaraddon.client.screen.ShipYardScreen screen) {
            screen.onImportResult(pkt);
        }
    }

    public static void upload(Path file, String name) {
        try {
            byte[] raw = BlueprintLocalFiles.read(file);
            if (raw.length == 0 || raw.length > BlueprintImportOps.MAX_COMPRESSED) return;
            int total = Math.max(1, (raw.length + BlueprintImportOps.CHUNK - 1) / BlueprintImportOps.CHUNK);
            String sha = BlueprintImportOps.sha256(raw);
            RadarAddonNetwork.sendToServer(new BlueprintTransferPacket(
                    BlueprintTransferPacket.Kind.UPLOAD_BEGIN, new UUID(0, 0), name, sha,
                    0, total, raw.length, new byte[0]));
            for (int i = 0; i < total; i++) {
                int from = i * BlueprintImportOps.CHUNK;
                int to = Math.min(raw.length, from + BlueprintImportOps.CHUNK);
                byte[] slice = new byte[to - from];
                System.arraycopy(raw, from, slice, 0, slice.length);
                RadarAddonNetwork.sendToServer(new BlueprintTransferPacket(
                        BlueprintTransferPacket.Kind.UPLOAD_CHUNK, new UUID(0, 0), name, "",
                        i, total, raw.length, slice));
            }
            RadarAddonNetwork.sendToServer(new BlueprintTransferPacket(
                    BlueprintTransferPacket.Kind.UPLOAD_END, new UUID(0, 0), name, sha,
                    total, total, raw.length, new byte[0]));
        } catch (Exception e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        "§c读取本地蓝图失败: " + e.getMessage()), false);
            }
        }
    }

    public static void pay(UUID quoteId) {
        RadarAddonNetwork.sendToServer(new BlueprintTransferPacket(
                BlueprintTransferPacket.Kind.PAY, quoteId, "", "", 0, 0, 0, new byte[0]));
    }
}
