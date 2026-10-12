package com.yourname.radaraddon.company.tech;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.network.GalOpenPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.TechSyncPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/** OP 用 /gal tech 改全服科技树：背包填材料/产品。 */
public final class TechEditOps {

    public static final int MAX_JSON = 8000;

    private TechEditOps() {}

    public static String openEditor(ServerPlayer player, String selectedId) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        String payload = editorPayload(player.server, selectedId);
        RadarAddonNetwork.sendToClient(player, new GalOpenPacket(true, payload, selectedId == null ? "" : selectedId));
        return "§a科技树编辑器";
    }

    public static String openFactoryEditor(ServerPlayer player, String focusId) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        String payload = factoryPayload(player.server, focusId);
        RadarAddonNetwork.sendToClient(player, new GalOpenPacket(true, payload, focusId == null ? "" : focusId));
        return "§a工厂配方编辑器";
    }

    public static String factoryPayload(MinecraftServer server, String focusId) {
        WorldTechSavedData data = WorldTechSavedData.get(server);
        JsonObject o = new JsonObject();
        o.addProperty("kind", "factory");
        String sel = focusId == null ? "" : TechCatalog.sanitizeId(focusId);
        java.util.Map<String, TechCatalog.Recipe> recs = TechCatalog.mergedRecipes(data);
        if (!sel.isEmpty() && recs.containsKey(sel)) {
            o.addProperty("selected", sel);
            o.addProperty("tech", recs.get(sel).techId());
        } else if (!sel.isEmpty()) {
            o.addProperty("tech", sel);
            for (TechCatalog.Recipe r : recs.values()) {
                if (sel.equals(r.techId())) {
                    o.addProperty("selected", r.id());
                    break;
                }
            }
        }
        JsonArray techs = new JsonArray();
        for (TechCatalog.Node n : TechCatalog.merged(data).values()) {
            JsonObject t = new JsonObject();
            t.addProperty("id", n.id());
            t.addProperty("name", n.name() == null ? n.id() : n.name());
            techs.add(t);
        }
        o.add("techs", techs);
        JsonArray arr = new JsonArray();
        for (TechCatalog.Recipe r : recs.values()) arr.add(TechCatalog.recipeJson(r));
        o.add("recipes", arr);
        String out = o.toString();
        if (out.length() > 28000) {
            String tech = o.has("tech") ? o.get("tech").getAsString() : "";
            JsonArray slim = new JsonArray();
            for (TechCatalog.Recipe r : recs.values()) {
                if (tech.isEmpty() || tech.equals(r.techId())) slim.add(TechCatalog.recipeJson(r));
            }
            o.add("recipes", slim);
            out = o.toString();
        }
        return out;
    }

    public static String editorPayload(MinecraftServer server, String selectedId) {
        WorldTechSavedData data = WorldTechSavedData.get(server);
        JsonObject o = new JsonObject();
        o.addProperty("kind", "tech");
        o.addProperty("selected", selectedId == null ? "" : selectedId);
        JsonArray nodes = new JsonArray();
        for (TechCatalog.Node n : TechCatalog.merged(data).values()) {
            nodes.add(TechCatalog.nodeJson(n));
        }
        o.add("nodes", nodes);
        JsonArray recs = new JsonArray();
        for (TechCatalog.Recipe r : TechCatalog.mergedRecipes(data).values()) {
            recs.add(TechCatalog.recipeJson(r));
        }
        o.add("recipes", recs);
        String out = o.toString();
        if (out.length() > 28000) {
            o.remove("recipes");
            out = o.toString();
        }
        return out;
    }

    public static String saveJson(ServerPlayer player, String raw) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        if (raw == null || raw.length() > MAX_JSON) return "§cJSON 过长";
        JsonObject o;
        try {
            JsonElement el = JsonParser.parseString(raw);
            if (!el.isJsonObject()) return "§c解析失败";
            o = el.getAsJsonObject();
        } catch (Exception e) {
            return "§c解析失败";
        }
        if (o.has("kind") && "recipe".equals(str(o, "kind"))) {
            return saveRecipeJson(player, o);
        }
        TechCatalog.Node n = TechCatalog.nodeFromJson(o);
        if (n == null) return "§c科技 id 不合法（小写字母开头，仅字母数字下划线）";
        String icon = n.iconId() == null ? "" : n.iconId();
        if (icon.startsWith("radaraddon:ai_") || "ecm_ai".equals(n.id())) {
            return "§cAI 方块不进科技树";
        }
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        if (!TechCatalog.isBuiltin(n.id()) && !data.overlays.containsKey(n.id())
                && data.overlays.size() >= TechCatalog.MAX_CUSTOM) {
            return "§c自定义科技已满（" + TechCatalog.MAX_CUSTOM + "）";
        }
        data.overlays.put(n.id(), n);
        data.removedIds.remove(n.id());
        boolean syncFactory = o.has("syncFactory") && o.get("syncFactory").getAsBoolean();
        String recId = n.unlockRecipe();
        boolean missingRecipe = recId != null && !recId.isBlank()
                && TechCatalog.recipe(data, recId) == null;
        if (syncFactory || missingRecipe) {
            syncRecipeFromNode(data, n, o);
        }
        data.setDirty();
        pushAll(player.server);
        return "§a已保存科技 " + n.id();
    }

    public static String delete(ServerPlayer player, String id) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        id = TechCatalog.sanitizeId(id);
        if (id.isEmpty()) return "§c无效 id";
        final String rid = id;
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Node cur = TechCatalog.node(data, rid);
        if (cur == null && !TechCatalog.isBuiltin(rid) && !data.removedIds.contains(rid)) {
            return "§c没有科技 " + rid;
        }
        if (cur != null && cur.unlockRecipe() != null && !cur.unlockRecipe().isBlank()) {
            data.recipeOverlays.remove(cur.unlockRecipe());
        }
        data.recipeOverlays.values().removeIf(r -> r != null && rid.equals(r.techId()));
        data.overlays.remove(rid);
        for (TechCatalog.Node n : new ArrayList<>(data.overlays.values())) {
            if (n == null || !n.prereqs().contains(rid)) continue;
            List<String> pre = new ArrayList<>(n.prereqs());
            pre.remove(rid);
            data.overlays.put(n.id(), TechCatalog.withPrereqs(n, pre));
        }
        data.removedIds.add(rid);
        data.setDirty();
        pushAll(player.server);
        return "§a已删除 " + rid;
    }

    public static String deleteRecipe(ServerPlayer player, String id) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        id = TechCatalog.sanitizeId(id);
        if (id.isEmpty()) return "§c无效配方 id";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Recipe cur = TechCatalog.recipe(data, id);
        if (cur == null && !TechCatalog.isBuiltinRecipe(id) && !data.recipeOverlays.containsKey(id)
                && !data.removedRecipeIds.contains(id)) {
            return "§c没有配方 " + id;
        }
        String tech = cur == null ? "" : cur.techId();
        data.recipeOverlays.remove(id);
        data.removedRecipeIds.add(id);
        data.setDirty();
        pushAll(player.server);
        openFactoryEditor(player, tech);
        return "§a已删除配方 " + id;
    }

    public static String exportPack(ServerPlayer player, String name) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        return TechPackIO.exportPack(player.server, name);
    }

    public static String importPack(ServerPlayer player, String name) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        String msg = TechPackIO.importPack(player.server, name);
        if (msg != null && msg.startsWith("§a")) {
            pushAll(player.server);
            openEditor(player, "");
        }
        return msg;
    }

    public static String listPacks() {
        return TechPackIO.listPacks();
    }

    public static String createBlankRecipe(ServerPlayer player, String id, String techId) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        techId = TechCatalog.sanitizeId(techId);
        if (techId.isEmpty()) {
            java.util.Map<String, TechCatalog.Node> nodes = TechCatalog.merged(data);
            techId = nodes.isEmpty() ? "radar" : nodes.values().iterator().next().id();
        }
        id = TechCatalog.sanitizeId(id);
        if (id.isEmpty()) {
            String base = techId.length() > 18 ? techId.substring(0, 18) : techId;
            java.util.Map<String, TechCatalog.Recipe> recs = TechCatalog.mergedRecipes(data);
            for (int i = 1; i <= 99; i++) {
                String cand = TechCatalog.sanitizeId("r_" + base + "_" + i);
                if (!cand.isEmpty() && !recs.containsKey(cand)) {
                    id = cand;
                    break;
                }
            }
        }
        if (id.isEmpty()) return "§c无法生成配方 id";
        if (TechCatalog.mergedRecipes(data).containsKey(id)) {
            return openFactoryEditor(player, id);
        }
        if (!TechCatalog.isBuiltinRecipe(id) && customRecipeCount(data) >= TechCatalog.MAX_CUSTOM) {
            return "§c自定义配方已满（" + TechCatalog.MAX_CUSTOM + "）";
        }
        TechCatalog.Recipe r = new TechCatalog.Recipe(id, "新配方", techId, List.of(), "", 1, 30);
        data.recipeOverlays.put(id, r);
        data.removedRecipeIds.remove(id);
        data.setDirty();
        pushAll(player.server);
        return openFactoryEditor(player, id);
    }

    private static int customRecipeCount(WorldTechSavedData data) {
        int n = 0;
        for (String rid : data.recipeOverlays.keySet()) {
            if (rid != null && !TechCatalog.isBuiltinRecipe(rid) && !data.removedRecipeIds.contains(rid)) n++;
        }
        return n;
    }

    public static String createBlank(ServerPlayer player, String id) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        id = TechCatalog.sanitizeId(id);
        if (id.isEmpty()) return "§c id 需小写字母开头";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        if (TechCatalog.merged(data).containsKey(id)) return "§e已有 " + id + "，打开编辑器改它";
        if (data.overlays.size() >= TechCatalog.MAX_CUSTOM) return "§c自定义科技已满";
        int[] slot = TechCatalog.nextSlot(data, "radar");
        String recId = "craft_" + id;
        TechCatalog.Node n = new TechCatalog.Node(id, id, "radar", List.of(),
                10, 6, 300, 0, TechCatalog.QuestKind.NONE, recId, "",
                "新科技。用背包点选填材料和产品。", "", List.of(), slot[0], slot[1], false);
        data.overlays.put(id, n);
        data.removedIds.remove(id);
        data.setDirty();
        pushAll(player.server);
        return openEditor(player, id);
    }

    public static String addMatFromHand(ServerPlayer player, String id) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        id = TechCatalog.sanitizeId(id);
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return "§e主手拿着要当材料的物品";
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(held.getItem());
        if (key == null) return "§c这个物品没有注册名";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Node cur = TechCatalog.node(data, id);
        if (cur == null) return "§c没有 " + id;
        List<TechCatalog.Cost> mats = new ArrayList<>(cur.extraMats());
        String iid = key.toString();
        int add = Math.max(1, Math.min(64, held.getCount()));
        boolean merged = false;
        for (int i = 0; i < mats.size(); i++) {
            if (iid.equals(mats.get(i).itemId())) {
                mats.set(i, new TechCatalog.Cost(iid, Math.min(64, mats.get(i).count() + add)));
                merged = true;
                break;
            }
        }
        if (!merged) {
            if (mats.size() >= TechCatalog.MAX_MAT_SLOTS) return "§e材料槽已满（" + TechCatalog.MAX_MAT_SLOTS + "）";
            mats.add(new TechCatalog.Cost(iid, add));
        }
        TechCatalog.Node next = TechCatalog.withMats(cur, mats);
        data.overlays.put(id, next);
        data.setDirty();
        pushAll(player.server);
        return "§a「" + id + "」材料 +" + held.getHoverName().getString() + "×" + add;
    }

    public static String productFromHand(ServerPlayer player, String id) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        id = TechCatalog.sanitizeId(id);
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return "§e主手拿着研究完成后要产出的物品";
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(held.getItem());
        if (key == null) return "§c这个物品没有注册名";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Node cur = TechCatalog.node(data, id);
        if (cur == null) return "§c没有 " + id;
        String itemId = key.toString();
        if (itemId.startsWith("radaraddon:ai_")) return "§cAI 方块不进科技树";
        String recId = cur.unlockRecipe() == null || cur.unlockRecipe().isBlank() ? "craft_" + id : cur.unlockRecipe();
        TechCatalog.Node next = TechCatalog.withProduct(cur, itemId, recId);
        data.overlays.put(id, next);
        JsonObject dummy = new JsonObject();
        dummy.addProperty("productCount", Math.max(1, Math.min(64, held.getCount())));
        dummy.addProperty("factorySec", Math.max(10, Math.min(120, next.timeNeed() / 20)));
        syncRecipeFromNode(data, next, dummy);
        data.setDirty();
        pushAll(player.server);
        return "§a「" + id + "」产品 = " + held.getHoverName().getString();
    }

    public static String patchField(ServerPlayer player, String id, String field, String value) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        id = TechCatalog.sanitizeId(id);
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Node cur = TechCatalog.node(data, id);
        if (cur == null) return "§c没有 " + id;
        String f = field == null ? "" : field.toLowerCase();
        TechCatalog.Node next = switch (f) {
            case "name" -> new TechCatalog.Node(cur.id(), clip(value, 24), cur.branch(), cur.prereqs(),
                    cur.chequeNeed(), cur.rpNeed(), cur.timeNeed(), cur.questNeed(), cur.quest(),
                    cur.unlockRecipe(), cur.iconId(), cur.blurb(), cur.media(), cur.extraMats(),
                    cur.col(), cur.row(), cur.builtin());
            case "blurb" -> new TechCatalog.Node(cur.id(), cur.name(), cur.branch(), cur.prereqs(),
                    cur.chequeNeed(), cur.rpNeed(), cur.timeNeed(), cur.questNeed(), cur.quest(),
                    cur.unlockRecipe(), cur.iconId(), clip(value, 240), cur.media(), cur.extraMats(),
                    cur.col(), cur.row(), cur.builtin());
            case "media" -> new TechCatalog.Node(cur.id(), cur.name(), cur.branch(), cur.prereqs(),
                    cur.chequeNeed(), cur.rpNeed(), cur.timeNeed(), cur.questNeed(), cur.quest(),
                    cur.unlockRecipe(), cur.iconId(), cur.blurb(), clip(value, 80), cur.extraMats(),
                    cur.col(), cur.row(), cur.builtin());
            case "time" -> new TechCatalog.Node(cur.id(), cur.name(), cur.branch(), cur.prereqs(),
                    cur.chequeNeed(), cur.rpNeed(), parseInt(value, cur.timeNeed()), cur.questNeed(), cur.quest(),
                    cur.unlockRecipe(), cur.iconId(), cur.blurb(), cur.media(), cur.extraMats(),
                    cur.col(), cur.row(), cur.builtin());
            case "cheque" -> new TechCatalog.Node(cur.id(), cur.name(), cur.branch(), cur.prereqs(),
                    parseInt(value, cur.chequeNeed()), cur.rpNeed(), cur.timeNeed(), cur.questNeed(), cur.quest(),
                    cur.unlockRecipe(), cur.iconId(), cur.blurb(), cur.media(), cur.extraMats(),
                    cur.col(), cur.row(), cur.builtin());
            case "rp" -> new TechCatalog.Node(cur.id(), cur.name(), cur.branch(), cur.prereqs(),
                    cur.chequeNeed(), parseInt(value, cur.rpNeed()), cur.timeNeed(), cur.questNeed(), cur.quest(),
                    cur.unlockRecipe(), cur.iconId(), cur.blurb(), cur.media(), cur.extraMats(),
                    cur.col(), cur.row(), cur.builtin());
            case "prereq" -> {
                String pid = TechCatalog.sanitizeId(value);
                List<String> pre = new ArrayList<>();
                if (!pid.isEmpty()) pre.add(pid);
                yield new TechCatalog.Node(cur.id(), cur.name(), cur.branch(), pre,
                        cur.chequeNeed(), cur.rpNeed(), cur.timeNeed(), cur.questNeed(), cur.quest(),
                        cur.unlockRecipe(), cur.iconId(), cur.blurb(), cur.media(), cur.extraMats(),
                        cur.col(), cur.row(), cur.builtin());
            }
            case "branch" -> {
                String b = value == null ? "radar" : value.trim().toLowerCase();
                if (!b.equals("radar") && !b.equals("missile")) b = "radar";
                yield new TechCatalog.Node(cur.id(), cur.name(), b, cur.prereqs(),
                        cur.chequeNeed(), cur.rpNeed(), cur.timeNeed(), cur.questNeed(), cur.quest(),
                        cur.unlockRecipe(), cur.iconId(), cur.blurb(), cur.media(), cur.extraMats(),
                        cur.col(), cur.row(), cur.builtin());
            }
            default -> null;
        };
        if (next == null) return "§c字段：name/blurb/media/time/cheque/rp/prereq/branch";
        data.overlays.put(id, next);
        data.setDirty();
        pushAll(player.server);
        return "§a已改 " + id + "." + f;
    }

    public static String listText(MinecraftServer server) {
        WorldTechSavedData data = WorldTechSavedData.get(server);
        StringBuilder sb = new StringBuilder("科技：");
        for (TechCatalog.Node n : TechCatalog.merged(data).values()) {
            sb.append("\n  ").append(n.id()).append("  ").append(n.name())
                    .append(n.builtin() && !data.overlays.containsKey(n.id()) ? " §7内置" : " §a改")
                    .append("  ").append(TechCatalog.formatSec(n.timeNeed()));
        }
        return sb.toString();
    }

    public static String listRecipes(MinecraftServer server) {
        WorldTechSavedData data = WorldTechSavedData.get(server);
        StringBuilder sb = new StringBuilder("工厂配方：");
        int n = 0;
        for (TechCatalog.Recipe r : TechCatalog.mergedRecipes(data).values()) {
            n++;
            if (n > 40) {
                sb.append("\n  §7…共 ").append(TechCatalog.mergedRecipes(data).size()).append(" 条，用 /gal tech factory 打开编辑器");
                break;
            }
            sb.append("\n  ").append(r.id()).append("  ").append(r.name())
                    .append("  ").append(TechCatalog.formatSec(r.seconds()))
                    .append(data.recipeOverlays.containsKey(r.id()) ? " §a改" : " §7内置");
        }
        return sb.toString();
    }

    public static String addRecipeMatFromHand(ServerPlayer player, String recipeId) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        recipeId = TechCatalog.sanitizeId(recipeId);
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return "§e主手拿着工厂要消耗的物品";
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(held.getItem());
        if (key == null) return "§c这个物品没有注册名";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Recipe cur = TechCatalog.recipe(data, recipeId);
        if (cur == null) return "§c没有配方 " + recipeId;
        List<TechCatalog.Cost> ins = new ArrayList<>(cur.inputs());
        String iid = key.toString();
        int add = Math.max(1, Math.min(64, held.getCount()));
        boolean merged = false;
        for (int i = 0; i < ins.size(); i++) {
            if (iid.equals(ins.get(i).itemId())) {
                ins.set(i, new TechCatalog.Cost(iid, Math.min(64, ins.get(i).count() + add)));
                merged = true;
                break;
            }
        }
        if (!merged) {
            if (ins.size() >= TechCatalog.MAX_MAT_SLOTS) return "§e材料槽已满（" + TechCatalog.MAX_MAT_SLOTS + "）";
            ins.add(new TechCatalog.Cost(iid, add));
        }
        data.recipeOverlays.put(recipeId, TechCatalog.withRecipeInputs(cur, ins));
        data.setDirty();
        pushAll(player.server);
        return "§a配方「" + recipeId + "」材料 +" + held.getHoverName().getString() + "×" + add;
    }

    public static String clearRecipeMats(ServerPlayer player, String recipeId) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        recipeId = TechCatalog.sanitizeId(recipeId);
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Recipe cur = TechCatalog.recipe(data, recipeId);
        if (cur == null) return "§c没有配方 " + recipeId;
        data.recipeOverlays.put(recipeId, TechCatalog.withRecipeInputs(cur, List.of()));
        data.setDirty();
        pushAll(player.server);
        return "§a已清空配方「" + recipeId + "」材料";
    }

    public static String patchRecipe(ServerPlayer player, String recipeId, String field, String value) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        recipeId = TechCatalog.sanitizeId(recipeId);
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        TechCatalog.Recipe cur = TechCatalog.recipe(data, recipeId);
        if (cur == null) return "§c没有配方 " + recipeId;
        String f = field == null ? "" : field.toLowerCase();
        TechCatalog.Recipe next = switch (f) {
            case "time", "sec" -> TechCatalog.withRecipeSeconds(cur, TechCatalog.parseDuration(value, cur.seconds()));
            case "name" -> new TechCatalog.Recipe(cur.id(), clip(value, 24), cur.techId(),
                    cur.inputs(), cur.outputId(), cur.outputCount(), cur.seconds());
            default -> null;
        };
        if (next == null) return "§c配方字段：time / name";
        data.recipeOverlays.put(recipeId, next);
        data.setDirty();
        pushAll(player.server);
        return "§a已改配方 " + recipeId + "." + f
                + (f.equals("time") || f.equals("sec") ? " = " + TechCatalog.formatSec(next.seconds()) : "");
    }

    private static String saveRecipeJson(ServerPlayer player, JsonObject o) {
        TechCatalog.Recipe r = TechCatalog.recipeFromJson(o);
        if (r == null) return "§c配方 id 不合法";
        String out = r.outputId() == null ? "" : r.outputId();
        if (out.startsWith("radaraddon:ai_")) return "§cAI 方块不进工厂";
        WorldTechSavedData data = WorldTechSavedData.get(player.server);
        boolean existed = TechCatalog.recipe(data, r.id()) != null || data.recipeOverlays.containsKey(r.id());
        if (!existed && !TechCatalog.isBuiltinRecipe(r.id()) && customRecipeCount(data) >= TechCatalog.MAX_CUSTOM) {
            return "§c自定义配方已满（" + TechCatalog.MAX_CUSTOM + "）";
        }
        List<TechCatalog.Cost> ins = new ArrayList<>();
        for (TechCatalog.Cost c : r.inputs()) {
            if (ins.size() >= TechCatalog.MAX_MAT_SLOTS) break;
            if (c != null && c.itemId() != null && !c.itemId().isBlank()) ins.add(c);
        }
        TechCatalog.Recipe next = new TechCatalog.Recipe(
                r.id(), clip(r.name(), 24), TechCatalog.sanitizeId(r.techId()),
                ins, out, r.outputCount(), r.seconds());
        data.recipeOverlays.put(next.id(), next);
        data.removedRecipeIds.remove(next.id());
        data.setDirty();
        pushAll(player.server);
        return "§a已保存配方 " + next.id() + "  制造 " + TechCatalog.formatSec(next.seconds());
    }

    private static String str(JsonObject o, String k) {
        if (o == null || !o.has(k) || o.get(k).isJsonNull()) return "";
        try {
            String v = o.get(k).getAsString();
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }

    private static void syncRecipeFromNode(WorldTechSavedData data, TechCatalog.Node n, JsonObject o) {
        String recId = n.unlockRecipe();
        if (recId == null || recId.isBlank()) return;
        recId = TechCatalog.sanitizeId(recId);
        if (recId.isEmpty()) return;
        String out = n.iconId() == null ? "" : n.iconId();
        if (out.isBlank()) return;
        int count = 1;
        int sec = 30;
        if (o != null) {
            if (o.has("productCount")) {
                try { count = Math.max(1, Math.min(64, o.get("productCount").getAsInt())); } catch (Exception ignored) {}
            }
            if (o.has("factorySec")) {
                try { sec = Math.max(5, Math.min(600, o.get("factorySec").getAsInt())); } catch (Exception ignored) {}
            }
        }
        List<TechCatalog.Cost> ins = n.extraMats().isEmpty()
                ? List.of(TechCatalog.cost("minecraft:iron_ingot", 4))
                : n.extraMats();
        data.recipeOverlays.put(recId, new TechCatalog.Recipe(recId, n.name(), n.id(), ins, out, count, sec));
    }

    public static void pushAll(MinecraftServer server) {
        if (server == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            TechSyncPacket.send(p);
        }
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        s = s.trim();
        return s.length() <= n ? s : s.substring(0, n);
    }

    private static int parseInt(String s, int d) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return d;
        }
    }
}
