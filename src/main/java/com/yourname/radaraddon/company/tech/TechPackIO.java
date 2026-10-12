package com.yourname.radaraddon.company.tech;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 科技树 + 工厂配方文件包，位置与蓝图同级：游戏目录/radaraddon/tech/*.json。
 * 测服改完导出，拷回 {@code src/main/resources/data/radaraddon/tech/default.json} 再打包即成内置。
 */
public final class TechPackIO {

    public static final String KIND = "radaraddon_tech";
    public static final String EXT = ".json";
    public static final int VERSION = 1;
    public static final int MAX_BYTES = 512 * 1024;

    private static final Logger LOG = LoggerFactory.getLogger("radaraddon");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("MMdd_HHmm");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId TZ = ZoneId.of("Asia/Shanghai");
    /** 仅写入游戏目录；禁止在玩家磁盘根创建 D:\\5。 */

    private TechPackIO() {}

    public static Path dir() {
        Path root = FMLPaths.GAMEDIR.get().resolve("radaraddon").resolve("tech");
        try {
            Files.createDirectories(root);
        } catch (Exception ignored) {}
        return root.toAbsolutePath().normalize();
    }

    public static String sanitizeName(String raw) {
        if (raw == null) raw = "";
        String s = raw.trim();
        if (s.toLowerCase(Locale.ROOT).endsWith(EXT)) s = s.substring(0, s.length() - EXT.length());
        s = s.replaceAll("[^\\w\\u4e00-\\u9fff\\-]+", "_");
        if (s.length() > 40) s = s.substring(0, 40);
        if (s.isBlank()) s = "tech_" + STAMP.format(ZonedDateTime.now(TZ));
        return s;
    }

    static void installJarDefault() {
        try (InputStream in = TechCatalog.class.getResourceAsStream("/data/radaraddon/tech/default.json")) {
            if (in == null) return;
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!accept(o)) {
                LOG.warn("tech default.json kind 不对，继续用 Java 种子");
                return;
            }
            boolean replace = !o.has("replace") || o.get("replace").getAsBoolean();
            List<TechCatalog.Node> nodes = readNodes(o);
            List<TechCatalog.Recipe> recs = readRecipes(o);
            if (nodes.isEmpty() && recs.isEmpty()) return;
            TechCatalog.replaceBuiltins(nodes, recs, replace);
            LOG.info("tech default.json 已作为内置：{} 科技 / {} 配方 replace={}",
                    nodes.size(), recs.size(), replace);
        } catch (Exception e) {
            LOG.warn("读取 tech default.json 失败，继续用 Java 种子", e);
        }
    }

    public static String exportPack(MinecraftServer server, String name) {
        if (server == null) return "§c无服务器";
        WorldTechSavedData data = WorldTechSavedData.get(server);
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
            Path seed = dest.resolveSibling(stripExt(dest.getFileName().toString()) + ".seed.java");
            Files.writeString(seed, toSeedJava(o), StandardCharsets.UTF_8);
            int nodes = o.getAsJsonArray("nodes").size();
            int recs = o.getAsJsonArray("recipes").size();
            return "§a已导出 " + nodes + " 科技 / " + recs + " 配方\n§7"
                    + root.relativize(dest) + "  （游戏目录 radaraddon/tech/，和蓝图同级）";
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
            if (!accept(o)) return "§c不是科技包（需要 kind=radaraddon_tech）";
            List<TechCatalog.Node> nodes = readNodes(o);
            List<TechCatalog.Recipe> recs = readRecipes(o);
            if (nodes.size() > TechCatalog.SYNC_MAX_NODES) return "§c科技过多";
            if (recs.size() > TechCatalog.SYNC_MAX_RECIPES) return "§c配方过多";
            applyToWorld(WorldTechSavedData.get(server), nodes, recs);
            return "§a已导入 " + name + "  → " + nodes.size() + " 科技 / " + recs.size() + " 配方（本世界）";
        } catch (Exception e) {
            return "§c解析失败 " + e.getMessage();
        }
    }

    public static String listPacks() {
        Path dir = dir();
        StringBuilder sb = new StringBuilder("§a科技包 §7（").append(dir).append("）");
        int n = 0;
        try {
            if (!Files.isDirectory(dir)) return sb.append("\n§7（还没有文件，先 /gal tech export）").toString();
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*" + EXT)) {
                for (Path p : ds) {
                    n++;
                    long kb = Math.max(1, Files.size(p) / 1024);
                    sb.append("\n  ").append(stripExt(p.getFileName().toString())).append("  §7").append(kb).append("k");
                }
            }
        } catch (Exception e) {
            return "§c无法列出 " + e.getMessage();
        }
        if (n == 0) sb.append("\n§7没有 .json。先 /gal tech export [名]");
        return sb.toString();
    }

    static JsonObject toJson(WorldTechSavedData data) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", KIND);
        o.addProperty("version", VERSION);
        o.addProperty("replace", true);
        o.addProperty("exportedAt", ISO.format(ZonedDateTime.now(TZ)));
        o.addProperty("note", "科技树+工厂配方。放到 resources/data/radaraddon/tech/default.json 后重新打包即成内置。");
        JsonArray nodes = new JsonArray();
        for (TechCatalog.Node n : TechCatalog.merged(data).values()) {
            if (n != null) nodes.add(TechCatalog.nodeJson(n));
        }
        o.add("nodes", nodes);
        JsonArray recs = new JsonArray();
        for (TechCatalog.Recipe r : TechCatalog.mergedRecipes(data).values()) {
            if (r != null) recs.add(TechCatalog.recipeJson(r));
        }
        o.add("recipes", recs);
        return o;
    }

    static void applyToWorld(WorldTechSavedData data, List<TechCatalog.Node> nodes, List<TechCatalog.Recipe> recs) {
        Set<String> keepN = new LinkedHashSet<>();
        Set<String> keepR = new LinkedHashSet<>();
        data.overlays.clear();
        data.recipeOverlays.clear();
        data.removedIds.clear();
        data.removedRecipeIds.clear();
        for (TechCatalog.Node n : nodes) {
            if (n == null || n.id() == null || n.id().isBlank()) continue;
            data.overlays.put(n.id(), n);
            keepN.add(n.id());
        }
        for (TechCatalog.Recipe r : recs) {
            if (r == null || r.id() == null || r.id().isBlank()) continue;
            data.recipeOverlays.put(r.id(), r);
            keepR.add(r.id());
        }
        for (String id : new ArrayList<>(TechCatalog.builtinNodes().keySet())) {
            if (!keepN.contains(id)) data.removedIds.add(id);
        }
        for (String id : new ArrayList<>(TechCatalog.builtinRecipes().keySet())) {
            if (!keepR.contains(id)) data.removedRecipeIds.add(id);
        }
        data.setDirty();
    }

    private static boolean accept(JsonObject o) {
        if (o == null) return false;
        if (o.has("kind")) {
            try {
                if (!KIND.equals(o.get("kind").getAsString())) return false;
            } catch (Exception e) {
                return false;
            }
        }
        return o.has("nodes") || o.has("recipes");
    }

    private static List<TechCatalog.Node> readNodes(JsonObject o) {
        List<TechCatalog.Node> out = new ArrayList<>();
        if (o == null || !o.has("nodes") || !o.get("nodes").isJsonArray()) return out;
        for (JsonElement e : o.getAsJsonArray("nodes")) {
            if (!e.isJsonObject()) continue;
            TechCatalog.Node n = TechCatalog.nodeFromJson(e.getAsJsonObject());
            if (n == null) continue;
            String icon = n.iconId() == null ? "" : n.iconId();
            if (icon.startsWith("radaraddon:ai_") || "ecm_ai".equals(n.id())) continue;
            out.add(n);
        }
        return out;
    }

    private static List<TechCatalog.Recipe> readRecipes(JsonObject o) {
        List<TechCatalog.Recipe> out = new ArrayList<>();
        if (o == null || !o.has("recipes") || !o.get("recipes").isJsonArray()) return out;
        for (JsonElement e : o.getAsJsonArray("recipes")) {
            if (!e.isJsonObject()) continue;
            TechCatalog.Recipe r = TechCatalog.recipeFromJson(e.getAsJsonObject());
            if (r == null) continue;
            String outId = r.outputId() == null ? "" : r.outputId();
            if (outId.startsWith("radaraddon:ai_")) continue;
            out.add(r);
        }
        return out;
    }

    private static String stripExt(String fn) {
        if (fn == null) return "";
        if (fn.toLowerCase(Locale.ROOT).endsWith(EXT)) return fn.substring(0, fn.length() - EXT.length());
        return fn;
    }

    private static String toSeedJava(JsonObject o) {
        StringBuilder sb = new StringBuilder();
        sb.append("// AUTO 由 /gal tech export 生成。把 n()/r() 贴进 TechCatalogSeed，\n");
        sb.append("// 或把同名 .json 放到 src/main/resources/data/radaraddon/tech/default.json 后重新打包。\n");
        for (JsonElement e : o.getAsJsonArray("nodes")) {
            if (!e.isJsonObject()) continue;
            TechCatalog.Node n = TechCatalog.nodeFromJson(e.getAsJsonObject());
            if (n == null) continue;
            sb.append("n(").append(j(n.id())).append(", ").append(j(n.name())).append(", ").append(j(n.branch()))
                    .append(", ").append(idList(n.prereqs())).append(",\n        ")
                    .append(n.chequeNeed()).append(", ").append(n.rpNeed()).append(", ").append(n.timeNeed())
                    .append(", ").append(n.questNeed()).append(", TechCatalog.QuestKind.").append(n.quest().name()).append(", ")
                    .append(j(n.unlockRecipe())).append(", ").append(j(n.iconId())).append(",\n        ")
                    .append(j(n.blurb()));
            if (n.extraMats() != null && !n.extraMats().isEmpty()) {
                sb.append(", ").append(costList(n.extraMats()));
            }
            sb.append(", ").append(n.col()).append(", ").append(n.row()).append(");\n");
        }
        sb.append('\n');
        for (JsonElement e : o.getAsJsonArray("recipes")) {
            if (!e.isJsonObject()) continue;
            TechCatalog.Recipe r = TechCatalog.recipeFromJson(e.getAsJsonObject());
            if (r == null) continue;
            sb.append("r(").append(j(r.id())).append(", ").append(j(r.name())).append(", ").append(j(r.techId()))
                    .append(", ").append(costList(r.inputs())).append(", ").append(j(r.outputId()))
                    .append(", ").append(r.outputCount()).append(", ").append(r.seconds()).append(");\n");
        }
        return sb.toString();
    }

    private static String idList(List<String> ids) {
        if (ids == null || ids.isEmpty()) return "List.of()";
        StringBuilder sb = new StringBuilder("List.of(");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(j(ids.get(i)));
        }
        return sb.append(')').toString();
    }

    private static String costList(List<TechCatalog.Cost> costs) {
        if (costs == null || costs.isEmpty()) return "List.of()";
        StringBuilder sb = new StringBuilder("List.of(");
        for (int i = 0; i < costs.size(); i++) {
            if (i > 0) sb.append(", ");
            TechCatalog.Cost c = costs.get(i);
            sb.append("cost(").append(j(c.itemId())).append(", ").append(c.count()).append(')');
        }
        return sb.append(')').toString();
    }

    private static String j(String s) {
        if (s == null) s = "";
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
