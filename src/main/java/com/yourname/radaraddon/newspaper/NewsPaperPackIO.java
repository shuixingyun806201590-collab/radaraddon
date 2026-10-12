package com.yourname.radaraddon.newspaper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** 报纸 JSON 包，位置与科技包同级：游戏目录/radaraddon/news/*.json。 */
public final class NewsPaperPackIO {

    public static final String KIND = "radaraddon_news";
    public static final String EXT = ".json";
    public static final int VERSION = 1;
    public static final int MAX_BYTES = 512 * 1024;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("MMdd_HHmm");
    private static final ZoneId TZ = ZoneId.of("Asia/Shanghai");
    /** 仅写入游戏目录；禁止在玩家磁盘根创建 D:\\5。 */

    private NewsPaperPackIO() {}

    public static Path dir() {
        Path root = FMLPaths.GAMEDIR.get().resolve("radaraddon").resolve("news");
        try {
            Files.createDirectories(root);
        } catch (Exception ignored) {
        }
        return root.toAbsolutePath().normalize();
    }

    public static String sanitizeName(String raw) {
        if (raw == null) raw = "";
        String s = raw.trim();
        if (s.toLowerCase(Locale.ROOT).endsWith(EXT)) s = s.substring(0, s.length() - EXT.length());
        s = s.replaceAll("[^\\w\\u4e00-\\u9fff\\-]+", "_");
        if (s.length() > 40) s = s.substring(0, 40);
        if (s.isBlank()) s = "news_" + STAMP.format(ZonedDateTime.now(TZ));
        return s;
    }

    public static JsonObject toJson(NewsPaperSavedData data) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", KIND);
        o.addProperty("version", VERSION);
        o.addProperty("current", data.currentId == null ? "" : data.currentId);
        JsonArray arr = new JsonArray();
        for (NewsPaperIssue i : data.issues.values()) arr.add(i.toJson());
        o.add("issues", arr);
        return o;
    }

    public static String exportPack(MinecraftServer server, String name) {
        if (server == null) return "§c无服务器";
        NewsPaperSavedData data = NewsPaperSavedData.get(server);
        boolean auto = name == null || name.isBlank();
        name = sanitizeName(name);
        JsonObject o = toJson(data);
        String pretty = GSON.toJson(o);
        Path root = dir();
        Path dest = root.resolve(name + EXT);
        if (auto) {
            int n = 2;
            while (Files.exists(dest) && n < 99) {
                dest = root.resolve(name + "_" + n + EXT);
                n++;
            }
        }
        dest = dest.normalize();
        if (!dest.startsWith(root)) return "§c文件名不合法";
        try {
            Files.writeString(dest, pretty, StandardCharsets.UTF_8);
            return "§a已导出 " + data.issues.size() + " 期报纸\n§7"
                    + root.relativize(dest) + "  （游戏目录 radaraddon/news/）";
        } catch (Exception e) {
            return "§c写出失败 " + e.getMessage();
        }
    }

    public static String importPack(MinecraftServer server, String name) {
        if (server == null) return "§c无服务器";
        name = sanitizeName(name);
        Path root = dir();
        Path src = root.resolve(name + EXT).normalize();
        if (!src.startsWith(root) || !Files.isRegularFile(src)) {
            return "§c没有 " + name + EXT + "\n" + listPacks();
        }
        try {
            long size = Files.size(src);
            if (size <= 0 || size > MAX_BYTES) return "§c文件过大或空";
            JsonObject o = JsonParser.parseString(Files.readString(src, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!o.has("kind") || !KIND.equals(o.get("kind").getAsString())) {
                return "§c不是报纸包（需要 kind=" + KIND + "）";
            }
            List<NewsPaperIssue> loaded = NewsPaperCatalog.readIssues(o);
            if (loaded.isEmpty()) return "§c包里没有期号";
            NewsPaperSavedData data = NewsPaperSavedData.get(server);
            data.issues.clear();
            for (NewsPaperIssue i : loaded) data.put(i);
            if (o.has("current")) data.currentId = NewsPaperCatalog.sanitizeId(o.get("current").getAsString());
            if (data.currentId.isEmpty() || data.get(data.currentId) == null) {
                NewsPaperIssue front = data.front();
                data.currentId = front == null ? "" : front.id;
            }
            data.setDirty();
            return "§a已导入 " + name + "  → " + loaded.size() + " 期";
        } catch (Exception e) {
            return "§c解析失败 " + e.getMessage();
        }
    }

    public static String listPacks() {
        Path dir = dir();
        StringBuilder sb = new StringBuilder("§a报纸包 §7（").append(dir).append("）");
        int n = 0;
        try {
            if (!Files.isDirectory(dir)) return sb.append("\n§7（还没有文件，先 /gal news export）").toString();
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*" + EXT)) {
                for (Path p : ds) {
                    n++;
                    sb.append("\n§e").append(p.getFileName());
                }
            }
        } catch (Exception ignored) {
        }
        if (n == 0) sb.append("\n§7（还没有文件，先 /gal news export）");
        return sb.toString();
    }
}
