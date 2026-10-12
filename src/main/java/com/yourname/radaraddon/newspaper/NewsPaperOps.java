package com.yourname.radaraddon.newspaper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.GalOpenPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** OP 编 TAOV 日报 / 玩家打开原版《大冒险日报》。 */
public final class NewsPaperOps {

    private NewsPaperOps() {}

    public static String open(ServerPlayer player, String id, String extra) {
        if (player == null) return "§c无玩家";
        String ex = extra == null ? "" : extra.trim();
        if ("export".equals(ex)) {
            if (!player.hasPermissions(2)) return "§c需要 OP";
            return NewsPaperPackIO.exportPack(player.server, id);
        }
        if ("import".equals(ex)) {
            if (!player.hasPermissions(2)) return "§c需要 OP";
            return NewsPaperPackIO.importPack(player.server, id);
        }
        if ("packs".equals(ex)) {
            if (!player.hasPermissions(2)) return "§c需要 OP";
            return NewsPaperPackIO.listPacks();
        }
        if ("give".equals(ex)) {
            if (!player.hasPermissions(2)) return "§c需要 OP";
            return give(player, id);
        }
        if ("add".equals(ex) || "new".equals(ex)) {
            if (!player.hasPermissions(2)) return "§c需要 OP";
            return addLine(player);
        }
        if ("pop".equals(ex)) {
            if (!player.hasPermissions(2)) return "§c需要 OP";
            return popLine(player, id);
        }
        if ("read".equals(ex) || "item".equals(ex) || "daily".equals(ex) || "taov".equals(ex)) {
            return TaovNewsBridge.openVanillaDaily(player);
        }
        if ("editor".equals(ex)) {
            return openEditor(player, id);
        }
        if ("auto".equals(ex)) {
            if (player.hasPermissions(2)) return openEditor(player, id);
            return TaovNewsBridge.openVanillaDaily(player);
        }
        if (!player.hasPermissions(2)) return TaovNewsBridge.openVanillaDaily(player);
        return openEditor(player, id);
    }

    public static String openEditor(ServerPlayer player, String selectedId) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        if (!TaovNewsBridge.present()) return "§c未安装 taov_core，没有大冒险日报可编";
        JsonObject o = TaovNewsBridge.editorPayload(player.server);
        int sel = parseIndex(selectedId);
        if (sel < 0) sel = 0;
        o.addProperty("selected", sel);
        RadarAddonNetwork.sendToClient(player, new GalOpenPacket(true, o.toString(), String.valueOf(sel)));
        return "§a大冒险日报编辑器";
    }

    public static String openFromItem(ServerPlayer player, ItemStack stack) {
        return TaovNewsBridge.openVanillaDaily(player);
    }

    public static String saveJson(ServerPlayer player, String raw) {
        return saveJson(player, raw, "");
    }

    public static String saveJson(ServerPlayer player, String raw, String extra) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        if (raw == null || raw.length() > NewsPaperCatalog.MAX_JSON) {
            return "§cJSON 过长（上限 " + NewsPaperCatalog.MAX_JSON + "）";
        }
        JsonObject o;
        try {
            JsonElement el = JsonParser.parseString(raw);
            if (!el.isJsonObject()) return "§c解析失败";
            o = el.getAsJsonObject();
        } catch (Exception e) {
            return "§c解析失败";
        }
        if (o.has("taov_daily") || (o.has("taov") && o.get("taov").getAsBoolean()) || o.has("lines")) {
            return saveDaily(player, o, extra);
        }
        NewsPaperIssue issue = NewsPaperIssue.fromJson(o.has("issue") && o.get("issue").isJsonObject()
                ? o.getAsJsonObject("issue") : o);
        if (issue.id.isEmpty()) return "§c请用日报编辑器保存（11 条新闻）";
        NewsPaperSavedData data = NewsPaperSavedData.get(player.server);
        if (data.issues.size() >= NewsPaperCatalog.MAX_ISSUES && data.get(issue.id) == null) {
            return "§c期号已满 " + NewsPaperCatalog.MAX_ISSUES;
        }
        data.put(issue);
        return "§a已保存旧稿 " + issue.id + "（阅读请打开大冒险日报物品）";
    }

    private static String saveDaily(ServerPlayer player, JsonObject o, String extra) {
        List<TaovDailyLine> lines = new ArrayList<>();
        if (o.has("lines") && o.get("lines").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("lines")) {
                if (!e.isJsonObject()) continue;
                lines.add(TaovDailyLine.fromJson(e.getAsJsonObject()));
                if (lines.size() >= NewsPaperCatalog.MAX_DAILY_NEWS) break;
            }
        }
        String msg = TaovNewsBridge.writeLines(player.server, lines);
        NewsPaperSavedData data = NewsPaperSavedData.get(player.server);
        if (o.has("figure")) {
            data.figure = NewsPaperCatalog.sanitizeFigure(o.get("figure").getAsString());
            data.setDirty();
        }
        NewsDailySync.broadcast(player.server);
        if ("daily".equals(extra == null ? "" : extra.trim())) {
            String open = TaovNewsBridge.openVanillaDaily(player);
            return open.isEmpty() ? msg : open;
        }
        int sel = o.has("selected") ? o.get("selected").getAsInt() : 0;
        openEditor(player, String.valueOf(sel));
        return msg;
    }

    public static String delete(ServerPlayer player, String id) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        return popLine(player, id);
    }

    public static String addLine(ServerPlayer player) {
        List<TaovDailyLine> lines = TaovNewsBridge.readLines(player.server);
        if (lines.size() >= NewsPaperCatalog.MAX_DAILY_NEWS) return "§c日报最多 11 条";
        TaovDailyLine n = new TaovDailyLine();
        n.custom = true;
        n.text = "新稿";
        n.key = TaovNewsBridge.ONE_SLOT;
        lines.add(n);
        String msg = TaovNewsBridge.writeLines(player.server, lines);
        openEditor(player, String.valueOf(lines.size() - 1));
        return msg;
    }

    public static String popLine(ServerPlayer player, String id) {
        List<TaovDailyLine> lines = TaovNewsBridge.readLines(player.server);
        if (lines.isEmpty()) return "§c没有新闻";
        int idx = parseIndex(id);
        if (idx < 0 || idx >= lines.size()) idx = lines.size() - 1;
        lines.remove(idx);
        String msg = TaovNewsBridge.writeLines(player.server, lines);
        openEditor(player, String.valueOf(Math.max(0, idx - 1)));
        return msg;
    }

    public static String give(ServerPlayer player, String id) {
        ItemStack stack = taovDailyStack();
        if (stack.isEmpty()) {
            stack = new ItemStack(RadarAddonMod.ADVENTURE_DAILY.get());
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        return "§a已发给你《大冒险日报》";
    }

    public static ItemStack taovDailyStack() {
        try {
            Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(TaovNewsBridge.ITEM_ID));
            if (item == null || item == net.minecraft.world.item.Items.AIR) return ItemStack.EMPTY;
            return new ItemStack(item);
        } catch (Throwable t) {
            return ItemStack.EMPTY;
        }
    }

    public static ItemStack printed(NewsPaperIssue issue) {
        ItemStack stack = taovDailyStack();
        if (!stack.isEmpty()) return stack;
        stack = new ItemStack(RadarAddonMod.ADVENTURE_DAILY.get());
        writeStack(stack, issue);
        return stack;
    }

    public static void writeStack(ItemStack stack, NewsPaperIssue issue) {
        if (stack == null || issue == null) return;
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString("IssueId", issue.id == null ? "" : issue.id);
        tag.put("Paper", issue.toNbt());
        stack.setHoverName(net.minecraft.network.chat.Component.literal(
                (issue.title == null || issue.title.isBlank() ? "报纸" : issue.title)
                        + (issue.volume == null || issue.volume.isBlank() ? "" : " · " + issue.volume)));
    }

    public static NewsPaperIssue readStack(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()) return null;
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains("Paper", 10)) {
            return NewsPaperIssue.fromNbt(tag.getCompound("Paper"));
        }
        return null;
    }

    public static String listText(MinecraftServer server) {
        List<TaovDailyLine> lines = TaovNewsBridge.readLines(server);
        if (lines.isEmpty()) return "§7大冒险日报目前没有新闻条目";
        StringBuilder sb = new StringBuilder("§a大冒险日报 ").append(lines.size()).append("/11");
        int i = 0;
        for (TaovDailyLine line : lines) {
            String t = line.text == null ? "" : line.text;
            if (t.length() > 40) t = t.substring(0, 40) + "…";
            sb.append("\n§e").append(i++)
                    .append(line.custom ? " §6稿 " : " §7原 ")
                    .append("§f").append(t);
        }
        return sb.toString();
    }

    private static int parseIndex(String id) {
        if (id == null || id.isBlank()) return -1;
        try {
            return Integer.parseInt(id.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
