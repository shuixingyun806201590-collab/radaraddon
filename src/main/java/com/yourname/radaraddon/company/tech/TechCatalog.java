package com.yourname.radaraddon.company.tech;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 全服共享树。内置节点可被存档覆盖；OP 可用 /gal tech 增改。
 * 研究材料：绿宝石券 + 研发点 + 可选物品；时间按秒，单项 ≤12 小时。
 */
public final class TechCatalog {

    public enum QuestKind { NONE, CARGO, SINK }

    public record Cost(String itemId, int count) {}

    public record Node(
            String id,
            String name,
            String branch,
            List<String> prereqs,
            int chequeNeed,
            int rpNeed,
            int timeNeed,
            int questNeed,
            QuestKind quest,
            String unlockRecipe,
            String iconId,
            String blurb,
            String media,
            List<Cost> extraMats,
            int col,
            int row,
            boolean builtin
    ) {
        public Node {
            prereqs = prereqs == null ? List.of() : List.copyOf(prereqs);
            extraMats = extraMats == null ? List.of() : List.copyOf(extraMats);
            blurb = blurb == null ? "" : blurb;
            media = media == null ? "" : media;
            name = name == null ? "" : name;
            branch = branch == null || branch.isBlank() ? "radar" : branch;
            unlockRecipe = unlockRecipe == null ? "" : unlockRecipe;
            iconId = iconId == null ? "" : iconId;
            quest = quest == null ? QuestKind.NONE : quest;
            timeNeed = Math.min(MAX_TIME_SEC, Math.max(1, timeNeed));
            chequeNeed = Math.max(0, chequeNeed);
            rpNeed = Math.max(0, rpNeed);
            col = clampCoord(col);
            row = clampCoord(row);
        }

        public int extraMatTotal() {
            int n = 0;
            for (Cost c : extraMats) n += Math.max(0, c.count());
            return n;
        }
    }

    public record Recipe(
            String id,
            String name,
            String techId,
            List<Cost> inputs,
            String outputId,
            int outputCount,
            int seconds
    ) {
        public Recipe {
            inputs = inputs == null ? List.of() : List.copyOf(inputs);
            name = name == null ? "" : name;
            techId = techId == null ? "" : techId;
            outputId = outputId == null ? "" : outputId;
            outputCount = Math.max(1, outputCount);
            seconds = Math.max(1, Math.min(MAX_FACTORY_SEC, seconds));
        }
    }

    public static final int FAB_LINES = 3;
    public static final int MAX_LINES = FAB_LINES + 2;
    public static final int MAX_CUSTOM = 32;
    public static final int MAX_MAT_SLOTS = 4;
    public static final int QUEST_TTL_MS = 45 * 60 * 1000;
    public static final int MAX_TIME_SEC = 12 * 60 * 60;
    /** 工厂单次制造秒数上限：7 天。 */
    public static final int MAX_FACTORY_SEC = 7 * 24 * 3600;
    /** 一次开工最多预定多少份（材料/工时按份数放大）。 */
    public static final int MAX_FACTORY_BATCH = 16;
    /** 内置种子大致占的列/行，仅参考；画布坐标不按这个封顶。 */
    public static final int LAYOUT_COLS = 32;
    public static final int LAYOUT_ROWS = 16;
    /** 单轴软上限（可负），防止拖到整型炸掉。 */
    public static final int LAYOUT_COORD_MAX = 512;

    public static int clampCoord(int v) {
        return Math.max(-LAYOUT_COORD_MAX, Math.min(LAYOUT_COORD_MAX, v));
    }
    /** 快照条数；扩树后必须 ≥ 内置节点/配方 + MAX_CUSTOM。 */
    public static final int SYNC_MAX_NODES = 128;
    public static final int SYNC_MAX_RECIPES = 448;

    private static final Map<String, Node> BUILTIN_NODES = new LinkedHashMap<>();
    private static final Map<String, Recipe> BUILTIN_RECIPES = new LinkedHashMap<>();
    private static final Map<String, Recipe> SEED_RECIPES = new LinkedHashMap<>();
    private static final Set<String> SEED_OUTPUTS = new java.util.HashSet<>();
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static Predicate<String> registered;

    private static volatile Map<String, Node> clientNodes;
    private static volatile Map<String, Recipe> clientRecipes;

    static {
        TechCatalogSeed.install();
        SEED_RECIPES.putAll(BUILTIN_RECIPES);
        SEED_RECIPES.values().forEach(r -> SEED_OUTPUTS.add(r.outputId()));
        TechPackIO.installJarDefault();
    }

    private TechCatalog() {}

    public static Map<String, Node> builtinNodes() {
        return BUILTIN_NODES;
    }

    public static Map<String, Recipe> builtinRecipes() {
        return BUILTIN_RECIPES;
    }

    public static Node asBuiltin(Node n) {
        if (n == null) return null;
        return new Node(n.id(), n.name(), n.branch(), n.prereqs(), n.chequeNeed(), n.rpNeed(), n.timeNeed(),
                n.questNeed(), n.quest(), n.unlockRecipe(), n.iconId(), n.blurb(), n.media(), n.extraMats(),
                n.col(), n.row(), true);
    }

    static void replaceBuiltins(List<Node> nodes, List<Recipe> recipes, boolean replace) {
        if (replace) {
            BUILTIN_NODES.clear();
            BUILTIN_RECIPES.clear();
        }
        if (nodes != null) {
            for (Node n : nodes) {
                if (n == null || n.id() == null || n.id().isBlank() || retiredAi(n)) continue;
                BUILTIN_NODES.put(n.id(), asBuiltin(n));
            }
        }
        if (recipes != null) {
            for (Recipe r : recipes) {
                if (r == null || r.id() == null || r.id().isBlank() || retiredAi(r)) continue;
                BUILTIN_RECIPES.put(r.id(), r);
            }
        }
    }

    public static Map<String, Node> merged(WorldTechSavedData data) {
        LinkedHashMap<String, Node> out = new LinkedHashMap<>();
        for (Node n : BUILTIN_NODES.values()) {
            if (!retiredAi(n)) out.put(n.id(), n);
        }
        if (data != null) {
            for (Node n : data.overlays.values()) {
                if (n != null && n.id() != null && !n.id().isBlank() && !retiredAi(n)) out.put(n.id(), n);
            }
            for (String id : data.removedIds) {
                if (id != null) out.remove(id);
            }
        }
        return out;
    }

    /** Called after Forge registration, before loading any world. The registry is stable during play. */
    static void bindItems(Predicate<String> items) {
        registered = items;
        HeavyRecipes.bindMaterials(SEED_RECIPES, items);
        HeavyRecipes.bindMaterials(BUILTIN_RECIPES, items);
        BUILTIN_RECIPES.replaceAll((id, r) -> checkedRecipe(r));
        BUILTIN_RECIPES.values().removeIf(java.util.Objects::isNull);
    }

    private static boolean known(String itemId) {
        if (registered == null || registered.test(itemId)) return true;
        if (WARNED.size() < 1024 && WARNED.add(itemId)) {
            com.mojang.logging.LogUtils.getLogger().warn("[Factory] Ignoring recipes with unregistered item {}", itemId);
        }
        return false;
    }

    /** Imported packs and world overrides cannot shadow a unit, revive a retired order or
     * bypass industrial costs. Keep valid custom recipes and old overlays on disk unchanged. */
    private static Recipe checkedRecipe(Recipe r) {
        if (r == null || r.id() == null || r.id().isBlank() || r.outputId().isBlank()) return null;
        Recipe original = SEED_RECIPES.get(r.id());
        if (HeavyRecipes.isUnit(r.id())) {
            if (!r.equals(original)) return null;
        } else if (!known(r.outputId())) return null;
        if (retiredAi(r)) return null;
        if (!knownInputs(r)) return null;
        if (original != null) {
            // Do not let an old pack change product, gate, batch yield or cut material/time costs.
            if (!original.outputId().equals(r.outputId()) || !original.techId().equals(r.techId())) return null;
            if (original.outputCount() != r.outputCount() || !original.inputs().equals(r.inputs())
                    || original.seconds() > r.seconds()) return knownInputs(original) ? original : null;
            return r;
        }
        if (SEED_OUTPUTS.contains(r.outputId()) || !r.outputId().startsWith("radaraddon:")
                || r.id().startsWith("unit_") || r.outputId().startsWith("radaraddon:unit_")
                || r.outputCount() != 1 || r.seconds() < 20) return null;
        boolean materials = false, fuel = false;
        for (Cost c : r.inputs()) {
            if (c.count() < 1 || c.count() > 256) return null;
            if (HeavyRecipes.MATERIALS.equals(c.itemId()) && !materials) materials = true;
            else if (HeavyRecipes.FUEL.equals(c.itemId()) && !fuel) fuel = true;
            else return null;
        }
        return materials ? r : null;
    }

    private static boolean knownInputs(Recipe recipe) {
        for (Cost c : recipe.inputs()) {
            if (c.itemId() == null || !known(c.itemId())) return false;
        }
        return true;
    }

    public static Map<String, Recipe> mergedRecipes(WorldTechSavedData data) {
        Map<String, Node> nodes = merged(data);
        LinkedHashMap<String, Recipe> out = new LinkedHashMap<>();
        for (Recipe r : BUILTIN_RECIPES.values()) {
            // Seed items were checked once in bindItems. Re-check non-seed entries at merge.
            if (r != SEED_RECIPES.get(r.id())) r = checkedRecipe(r);
            if (r != null && (r.techId().isBlank() || nodes.containsKey(r.techId()))) out.put(r.id(), r);
        }
        if (data != null) {
            for (Recipe overlay : data.recipeOverlays.values()) {
                Recipe r = checkedRecipe(overlay);
                if (r != null && (r.techId().isBlank() || nodes.containsKey(r.techId()))) out.put(r.id(), r);
            }
            out.entrySet().removeIf(e -> {
                Recipe r = e.getValue();
                if (r == null) return true;
                if (data.removedRecipeIds.contains(r.id())) return true;
                return data.removedIds.contains(r.techId());
            });
        }
        return out;
    }

    private static boolean retiredAi(Node n) {
        if (n == null) return true;
        if ("ecm_ai".equals(n.id())) return true;
        return isAiItem(n.iconId()) || isRetiredItem(n.iconId());
    }

    private static boolean retiredAi(Recipe r) {
        if (r == null) return true;
        if ("ecm_ai".equals(r.techId())) return true;
        if (TechCatalogSeed.retiredOrderOutput(r.id()) != null) return true;
        return isAiItem(r.outputId()) || isRetiredItem(r.outputId());
    }

    private static boolean isAiItem(String itemId) {
        return itemId != null && itemId.startsWith("radaraddon:ai_");
    }

    /** 创造栏已下架：工厂/科技树也不再列出。 */
    private static boolean isRetiredItem(String itemId) {
        if (itemId == null) return false;
        return switch (itemId) {
            case "radaraddon:runway",
                 "radaraddon:carrier",
                 "radaraddon:aircraft_bay",
                 "radaraddon:carrier_deck",
                 "radaraddon:air_strike_controller",
                 "radaraddon:hangar",
                 "radaraddon:adventure_daily",
                 "radaraddon:route_board",
                 "radaraddon:airship_gasbag",
                 "radaraddon:airship_ballast",
                 "radaraddon:airship_drive_coupler",
                 "radaraddon:airship_helm_console",
                 "radaraddon:dianzuan",
                 "radaraddon:chennelchanger",
                 "radaraddon:coordinatechanger",
                 "radaraddon:terminalconector",
                 "radaraddon:terminalsaver",
                 "radaraddon:movementtracker",
                 "radaraddon:heavy_rocket",
                 "radaraddon:rocket_warhead",
                 "radaraddon:rocket_fuel_tank",
                 "radaraddon:rocket_thruster",
                 "radaraddon:weapon_hardpoint_placeholder",
                 "radaraddon:quad_modular_charge", "radaraddon:quad_modular_cluster",
                 "radaraddon:quad_modular_engine", "radaraddon:quad_modular_fuel",
                 "radaraddon:quad_modular_gps", "radaraddon:quad_modular_he",
                 "radaraddon:kg240_bomb", "radaraddon:kg540_bomb", "radaraddon:kg870_bomb",
                 "radaraddon:fire250_bomb", "radaraddon:fire500_bomb", "radaraddon:fire1000_bomb",
                 "radaraddon:cluster250_bomb", "radaraddon:cluster500_bomb", "radaraddon:cluster1000_bomb" -> true;
            default -> false;
        };
    }

    public static Map<String, Node> nodes() {
        Map<String, Node> c = clientNodes;
        return c != null ? c : BUILTIN_NODES;
    }

    public static Node node(String id) {
        if (id == null) return null;
        Map<String, Node> c = clientNodes;
        if (c != null) return c.get(id);
        return BUILTIN_NODES.get(id);
    }

    public static Node node(WorldTechSavedData data, String id) {
        if (id == null) return null;
        return merged(data).get(id);
    }

    public static Recipe recipe(String id) {
        if (id == null) return null;
        Map<String, Recipe> c = clientRecipes;
        if (c != null) return c.get(id);
        return BUILTIN_RECIPES.get(id);
    }

    public static Recipe recipe(WorldTechSavedData data, String id) {
        if (id == null) return null;
        return mergedRecipes(data).get(id);
    }

    public static List<Recipe> recipes() {
        Map<String, Recipe> c = clientRecipes;
        return new ArrayList<>((c != null ? c : BUILTIN_RECIPES).values());
    }

    public static List<Recipe> recipes(WorldTechSavedData data) {
        return new ArrayList<>(mergedRecipes(data).values());
    }

    public static void installClient(List<Node> nodes, List<Recipe> recipes) {
        LinkedHashMap<String, Node> n = new LinkedHashMap<>();
        if (nodes != null) {
            for (Node x : nodes) {
                if (x != null && x.id() != null && !x.id().isBlank()) n.put(x.id(), x);
            }
        }
        LinkedHashMap<String, Recipe> r = new LinkedHashMap<>();
        if (recipes != null) {
            for (Recipe x : recipes) {
                if (x != null && x.id() != null && !x.id().isBlank()) r.put(x.id(), x);
            }
        }
        clientNodes = n;
        clientRecipes = r;
    }

    public static boolean isBuiltin(String id) {
        return id != null && BUILTIN_NODES.containsKey(id);
    }

    public static boolean isBuiltinRecipe(String id) {
        return id != null && BUILTIN_RECIPES.containsKey(id);
    }

    public static String formatSec(int sec) {
        sec = Math.max(0, sec);
        if (sec < 60) return sec + "秒";
        int d = sec / 86400;
        int h = (sec % 86400) / 3600;
        int m = (sec % 3600) / 60;
        int s = sec % 60;
        if (d > 0) return h > 0 ? d + "天" + h + "时" : d + "天";
        if (h > 0) return m > 0 ? h + "时" + m + "分" : h + "时";
        return s > 0 ? m + "分" + s + "秒" : m + "分";
    }

    /** 列表/箭头用：只留最大单位。 */
    public static String formatSecShort(int sec) {
        sec = Math.max(0, sec);
        if (sec < 60) return sec + "秒";
        if (sec < 3600) return (sec / 60) + "分";
        if (sec < 86400) return (sec / 3600) + "时";
        int d = sec / 86400;
        int h = (sec % 86400) / 3600;
        return h > 0 ? d + "天" + h + "时" : d + "天";
    }

    private static final Pattern DURATION = Pattern.compile("(\\d+)\\s*([dhms天时分秒])", Pattern.CASE_INSENSITIVE);

    /** 纯数字当秒；也认 2d / 20h / 30m / 90s / 1天2时。 */
    public static int parseDuration(String raw, int fallback) {
        if (raw == null) return clampFactorySec(fallback);
        String s = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        if (s.isEmpty()) return clampFactorySec(fallback);
        try {
            if (s.matches("\\d+")) return clampFactorySec(Integer.parseInt(s));
            Matcher m = DURATION.matcher(s);
            long total = 0;
            boolean any = false;
            while (m.find()) {
                any = true;
                long n = Long.parseLong(m.group(1));
                if (n > 1_000_000L) n = 1_000_000L;
                String u = m.group(2);
                if ("d".equals(u) || "天".equals(u)) total += n * 86400L;
                else if ("h".equals(u) || "时".equals(u)) total += n * 3600L;
                else if ("m".equals(u) || "分".equals(u)) total += n * 60L;
                else total += n;
                if (total > Integer.MAX_VALUE) {
                    total = Integer.MAX_VALUE;
                    break;
                }
            }
            if (!any) return clampFactorySec(fallback);
            if (total > Integer.MAX_VALUE) total = Integer.MAX_VALUE;
            return clampFactorySec((int) total);
        } catch (Exception e) {
            return clampFactorySec(fallback);
        }
    }

    public static int clampFactorySec(int sec) {
        return Math.max(1, Math.min(MAX_FACTORY_SEC, sec));
    }

    public static String sanitizeId(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.length() > 24) s = s.substring(0, 24);
        if (!s.matches("^[a-z][a-z0-9_]{0,23}$")) return "";
        return s;
    }

    public static int branchRow(String branch) {
        if (branch == null) return 0;
        return switch (branch) {
            case "radar" -> 0;
            case "missile" -> 2;
            case "bomb" -> 4;
            case "ecm" -> 5;
            default -> 7;
        };
    }

    public static List<Recipe> recipesForTech(String techId) {
        List<Recipe> all = recipes();
        if (techId == null || techId.isBlank()) return all;
        List<Recipe> hit = new ArrayList<>();
        for (Recipe r : all) {
            if (techId.equals(r.techId())) hit.add(r);
        }
        return hit;
    }

    public static int[] nextSlot(WorldTechSavedData data, String branch) {
        String b = branch == null || branch.isBlank() ? "radar" : branch;
        int row = branchRow(b);
        int maxCol = -1;
        for (Node n : merged(data).values()) {
            if (n.row() == row) maxCol = Math.max(maxCol, n.col());
        }
        int col = maxCol + 1;
        if (col > LAYOUT_COORD_MAX) {
            row = clampCoord(row + 1);
            col = 0;
            for (Node n : merged(data).values()) {
                if (n.row() == row) col = Math.max(col, n.col() + 1);
            }
        }
        return new int[]{clampCoord(col), clampCoord(row)};
    }

    public static Node copy(Node n) {
        return n;
    }

    public static Node withMats(Node n, List<Cost> mats) {
        return new Node(n.id(), n.name(), n.branch(), n.prereqs(), n.chequeNeed(), n.rpNeed(), n.timeNeed(),
                n.questNeed(), n.quest(), n.unlockRecipe(), n.iconId(), n.blurb(), n.media(),
                mats, n.col(), n.row(), n.builtin());
    }

    public static Node withProduct(Node n, String itemId, String recipeId) {
        String icon = itemId == null ? n.iconId() : itemId;
        String rec = recipeId == null || recipeId.isBlank() ? n.unlockRecipe() : recipeId;
        return new Node(n.id(), n.name(), n.branch(), n.prereqs(), n.chequeNeed(), n.rpNeed(), n.timeNeed(),
                n.questNeed(), n.quest(), rec, icon, n.blurb(), n.media(), n.extraMats(), n.col(), n.row(), n.builtin());
    }

    public static Node withLayout(Node n, int col, int row) {
        return new Node(n.id(), n.name(), n.branch(), n.prereqs(), n.chequeNeed(), n.rpNeed(), n.timeNeed(),
                n.questNeed(), n.quest(), n.unlockRecipe(), n.iconId(), n.blurb(), n.media(), n.extraMats(),
                col, row, n.builtin());
    }

    public static Node withPrereqs(Node n, List<String> pre) {
        return new Node(n.id(), n.name(), n.branch(), pre, n.chequeNeed(), n.rpNeed(), n.timeNeed(),
                n.questNeed(), n.quest(), n.unlockRecipe(), n.iconId(), n.blurb(), n.media(), n.extraMats(),
                n.col(), n.row(), n.builtin());
    }

    public static Recipe withRecipeInputs(Recipe r, List<Cost> in) {
        return new Recipe(r.id(), r.name(), r.techId(), in, r.outputId(), r.outputCount(), r.seconds());
    }

    public static Recipe withRecipeSeconds(Recipe r, int sec) {
        return new Recipe(r.id(), r.name(), r.techId(), r.inputs(), r.outputId(), r.outputCount(), sec);
    }

    public static JsonObject nodeJson(Node n) {
        JsonObject o = new JsonObject();
        o.addProperty("id", n.id());
        o.addProperty("name", n.name());
        o.addProperty("branch", n.branch());
        JsonArray pre = new JsonArray();
        for (String p : n.prereqs()) pre.add(p);
        o.add("prereqs", pre);
        o.addProperty("cheque", n.chequeNeed());
        o.addProperty("rp", n.rpNeed());
        o.addProperty("time", n.timeNeed());
        o.addProperty("quest", n.questNeed());
        o.addProperty("questKind", n.quest().name());
        o.addProperty("unlock", n.unlockRecipe());
        o.addProperty("icon", n.iconId());
        o.addProperty("blurb", n.blurb());
        o.addProperty("media", n.media());
        o.addProperty("col", n.col());
        o.addProperty("row", n.row());
        o.addProperty("builtin", n.builtin());
        JsonArray mats = new JsonArray();
        for (Cost c : n.extraMats()) {
            JsonObject m = new JsonObject();
            m.addProperty("id", c.itemId());
            m.addProperty("n", c.count());
            mats.add(m);
        }
        o.add("mats", mats);
        return o;
    }

    public static Node nodeFromJson(JsonObject o) {
        if (o == null || !o.has("id")) return null;
        String id = sanitizeId(str(o, "id", ""));
        if (id.isEmpty()) return null;
        List<String> pre = new ArrayList<>();
        if (o.has("prereqs") && o.get("prereqs").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("prereqs")) {
                String p = sanitizeId(e.getAsString());
                if (!p.isEmpty()) pre.add(p);
            }
        }
        List<Cost> mats = readMatsJson(o);
        QuestKind qk = QuestKind.NONE;
        try {
            qk = QuestKind.valueOf(str(o, "questKind", "NONE"));
        } catch (Exception ignored) {
        }
        boolean builtin = BUILTIN_NODES.containsKey(id);
        return new Node(id, str(o, "name", id), str(o, "branch", "radar"), pre,
                num(o, "cheque", 0), num(o, "rp", 0), num(o, "time", 300),
                num(o, "quest", 0), qk, str(o, "unlock", ""), str(o, "icon", ""),
                str(o, "blurb", ""), str(o, "media", ""), mats,
                num(o, "col", 0), num(o, "row", 0), builtin);
    }

    public static JsonObject recipeJson(Recipe r) {
        JsonObject o = new JsonObject();
        o.addProperty("id", r.id());
        o.addProperty("name", r.name());
        o.addProperty("techId", r.techId());
        o.addProperty("out", r.outputId());
        o.addProperty("n", r.outputCount());
        o.addProperty("sec", r.seconds());
        JsonArray ins = new JsonArray();
        for (Cost c : r.inputs()) {
            JsonObject m = new JsonObject();
            m.addProperty("id", c.itemId());
            m.addProperty("n", c.count());
            ins.add(m);
        }
        o.add("in", ins);
        return o;
    }

    public static Recipe recipeFromJson(JsonObject o) {
        if (o == null || !o.has("id")) return null;
        String id = sanitizeId(str(o, "id", ""));
        if (id.isEmpty()) return null;
        List<Cost> ins = new ArrayList<>();
        if (o.has("in") && o.get("in").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("in")) {
                if (!e.isJsonObject()) continue;
                JsonObject m = e.getAsJsonObject();
                String iid = str(m, "id", "");
                int n = num(m, "n", 1);
                if (!iid.isBlank() && n > 0) ins.add(new Cost(iid, Math.min(256, n)));
            }
        }
        return new Recipe(id, str(o, "name", id), str(o, "techId", ""), ins,
                str(o, "out", ""), num(o, "n", 1), num(o, "sec", 30));
    }

    public static CompoundTag nodeNbt(Node n) {
        CompoundTag t = new CompoundTag();
        t.putString("id", n.id());
        t.putString("name", n.name());
        t.putString("branch", n.branch());
        ListTag pre = new ListTag();
        for (String p : n.prereqs()) pre.add(StringTag.valueOf(p));
        t.put("pre", pre);
        t.putInt("cheque", n.chequeNeed());
        t.putInt("rp", n.rpNeed());
        t.putInt("time", n.timeNeed());
        t.putInt("quest", n.questNeed());
        t.putString("qk", n.quest().name());
        t.putString("unlock", n.unlockRecipe());
        t.putString("icon", n.iconId());
        t.putString("blurb", n.blurb());
        t.putString("media", n.media());
        t.putInt("col", n.col());
        t.putInt("row", n.row());
        ListTag mats = new ListTag();
        for (Cost c : n.extraMats()) {
            CompoundTag m = new CompoundTag();
            m.putString("id", c.itemId());
            m.putInt("n", c.count());
            mats.add(m);
        }
        t.put("mats", mats);
        return t;
    }

    public static Node nodeFromNbt(CompoundTag t) {
        if (t == null) return null;
        String id = sanitizeId(t.getString("id"));
        if (id.isEmpty()) return null;
        List<String> pre = new ArrayList<>();
        ListTag preTag = t.getList("pre", Tag.TAG_STRING);
        for (int i = 0; i < preTag.size(); i++) {
            String p = sanitizeId(preTag.getString(i));
            if (!p.isEmpty()) pre.add(p);
        }
        List<Cost> mats = new ArrayList<>();
        ListTag mt = t.getList("mats", Tag.TAG_COMPOUND);
        for (int i = 0; i < mt.size() && mats.size() < MAX_MAT_SLOTS; i++) {
            CompoundTag m = mt.getCompound(i);
            String iid = m.getString("id");
            int n = Math.max(1, Math.min(64, m.getInt("n")));
            if (!iid.isBlank()) mats.add(new Cost(iid, n));
        }
        QuestKind qk = QuestKind.NONE;
        try {
            qk = QuestKind.valueOf(t.getString("qk"));
        } catch (Exception ignored) {
        }
        return new Node(id, t.getString("name"), t.getString("branch"), pre,
                t.getInt("cheque"), t.getInt("rp"), t.getInt("time"), t.getInt("quest"),
                qk, t.getString("unlock"), t.getString("icon"), t.getString("blurb"),
                t.getString("media"), mats, t.getInt("col"), t.getInt("row"),
                BUILTIN_NODES.containsKey(id));
    }

    public static CompoundTag recipeNbt(Recipe r) {
        CompoundTag t = new CompoundTag();
        t.putString("id", r.id());
        t.putString("name", r.name());
        t.putString("tech", r.techId());
        t.putString("out", r.outputId());
        t.putInt("n", r.outputCount());
        t.putInt("sec", r.seconds());
        ListTag ins = new ListTag();
        for (Cost c : r.inputs()) {
            CompoundTag m = new CompoundTag();
            m.putString("id", c.itemId());
            m.putInt("n", c.count());
            ins.add(m);
        }
        t.put("in", ins);
        return t;
    }

    public static Recipe recipeFromNbt(CompoundTag t) {
        if (t == null) return null;
        String id = sanitizeId(t.getString("id"));
        if (id.isEmpty()) return null;
        List<Cost> ins = new ArrayList<>();
        ListTag in = t.getList("in", Tag.TAG_COMPOUND);
        for (int i = 0; i < in.size(); i++) {
            CompoundTag m = in.getCompound(i);
            String iid = m.getString("id");
            int n = Math.max(1, Math.min(256, m.getInt("n")));
            if (!iid.isBlank()) ins.add(new Cost(iid, n));
        }
        return new Recipe(id, t.getString("name"), t.getString("tech"), ins,
                t.getString("out"), t.getInt("n"), t.getInt("sec"));
    }

    private static List<Cost> readMatsJson(JsonObject o) {
        List<Cost> mats = new ArrayList<>();
        if (o.has("mats") && o.get("mats").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("mats")) {
                if (!e.isJsonObject() || mats.size() >= MAX_MAT_SLOTS) continue;
                JsonObject m = e.getAsJsonObject();
                String iid = str(m, "id", "");
                int n = num(m, "n", 1);
                if (!iid.isBlank() && n > 0) mats.add(new Cost(iid, Math.min(64, n)));
            }
        }
        return mats;
    }

    private static String str(JsonObject o, String k, String d) {
        if (o == null || !o.has(k) || o.get(k).isJsonNull()) return d;
        try {
            String v = o.get(k).getAsString();
            return v == null ? d : v;
        } catch (Exception e) {
            return d;
        }
    }

    private static int num(JsonObject o, String k, int d) {
        if (o == null || !o.has(k) || o.get(k).isJsonNull()) return d;
        try {
            return o.get(k).getAsInt();
        } catch (Exception e) {
            return d;
        }
    }

    static void node(String id, String name, String branch, List<String> prereqs,
                     int cheque, int rp, int time, int quest, QuestKind q,
                     String recipe, String icon, String blurb, String media,
                     List<Cost> mats, int col, int row) {
        BUILTIN_NODES.put(id, new Node(id, name, branch, prereqs, cheque, rp, time, quest, q,
                recipe, icon, blurb, media, mats, col, row, true));
    }

    static void recipe(String id, String name, String tech, List<Cost> in, String out, int n, int sec) {
        BUILTIN_RECIPES.put(id, new Recipe(id, name, tech, in, out, n, sec));
    }

    public static Cost cost(String item, int n) {
        return new Cost(item, n);
    }
}
