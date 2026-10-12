package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.RadarDiagChunkPacket;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** 把诊断 zip 的分块收齐，写到游戏目录 radaraddon/inbox。 */
public final class RadarDiagInbox {

    private static final Map<Integer, Parts> OPEN = new HashMap<>();

    private RadarDiagInbox() {}

    public static void accept(RadarDiagChunkPacket pkt) {
        if (pkt == null || pkt.count <= 0 || pkt.index < 0 || pkt.index >= pkt.count) return;
        Parts parts = OPEN.computeIfAbsent(pkt.session, id -> new Parts(pkt.count, safe(pkt.name)));
        if (pkt.index < parts.chunks.length && parts.chunks[pkt.index] == null) {
            parts.chunks[pkt.index] = pkt.data;
            parts.got++;
        }
        if (parts.got < parts.chunks.length) return;
        OPEN.remove(pkt.session);
        try {
            Path dir = FMLPaths.GAMEDIR.get().resolve("radaraddon").resolve("inbox");
            Files.createDirectories(dir);
            Path file = dir.resolve(parts.name);
            int n = 0;
            for (byte[] c : parts.chunks) if (c != null) n += c.length;
            byte[] all = new byte[n];
            int o = 0;
            for (byte[] c : parts.chunks) {
                if (c == null || c.length == 0) continue;
                System.arraycopy(c, 0, all, o, c.length);
                o += c.length;
            }
            Files.write(file, all);
            Files.writeString(dir.resolve("LATEST.txt"), file.getFileName().toString() + "\n", StandardCharsets.UTF_8);
        } catch (Throwable ignored) {}
    }

    private static String safe(String name) {
        if (name == null || name.isBlank()) return "diag.zip";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length() && sb.length() < 64; i++) {
            char c = name.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '-' || c == '_') {
                sb.append(c);
            }
        }
        if (sb.length() == 0) return "diag.zip";
        return sb.toString();
    }

    private static final class Parts {
        final byte[][] chunks;
        final String name;
        int got;

        Parts(int count, String name) {
            this.chunks = new byte[count][];
            this.name = name;
        }
    }
}
