package com.yourname.radaraddon.gal;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.network.GalOpenPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class GalOps {

    public static final int MAX_CUSTOM = 8;
    public static final int MAX_JSON = 16000;
    public static final int MAX_PACKET = 30000;
    public static final Pattern ID = Pattern.compile("^[a-z][a-z0-9_]{0,23}$");
    public static final String[] BUILTIN_IDS = {"welcome", "tutorial_hub", "tutorial_radar", "tutorial_launch", "tutorial_iff", "tutorial_vls", "tutorial_missile",
            "tutorial_tracks", "tutorial_gear", "tutorial_air_radar", "tutorial_eo_pod", "tutorial_carrier",
            "tutorial_ecs", "tutorial_ship_ai", "tutorial_tel", "tutorial_misc", "tutorial_console",
            "tutorial_sonar", "tutorial_array", "tutorial_heavy"};

    private static final Map<String, GalScript> BUILTIN = new LinkedHashMap<>();

    private GalOps() {}

    public static boolean isBuiltinId(String id) {
        if (id == null || id.isBlank()) return false;
        String s = id.trim().toLowerCase(Locale.ROOT);
        for (String b : BUILTIN_IDS) {
            if (b.equals(s)) return true;
        }
        return false;
    }

    public static GalScript builtinWelcome() {
        return builtin("welcome");
    }

    public static GalScript builtin(String id) {
        String key = sanitizeId(id);
        if (key.isEmpty() || !isBuiltinId(key)) return null;
        GalScript hit = BUILTIN.get(key);
        if (hit != null) return hit;
        try (InputStream in = GalOps.class.getResourceAsStream("/data/radaraddon/gal/" + key + ".json")) {
            if (in == null) return null;
            String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            GalScript s = GalScript.fromJson(raw);
            if (s == null) return null;
            s.builtin = true;
            s.published = true;
            s.id = key;
            if (s.title == null || s.title.isBlank()) s.title = key;
            BUILTIN.put(key, s);
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    public static List<GalScript> all(MinecraftServer server) {
        List<GalScript> out = new ArrayList<>();
        for (String bid : BUILTIN_IDS) {
            GalScript b = builtin(bid);
            if (b != null) out.add(b);
        }
        GalSavedData data = GalSavedData.get(server);
        for (GalScript s : data.scripts) {
            if (s != null && !isBuiltinId(s.id)) out.add(s);
        }
        return out;
    }

    public static GalScript resolve(MinecraftServer server, String id) {
        if (id == null || id.isBlank()) return builtinWelcome();
        GalScript b = builtin(id);
        if (b != null) return b;
        return GalSavedData.get(server).byId(id);
    }

    public static String play(ServerPlayer player, String id) {
        return play(player, id, true);
    }

    public static String play(ServerPlayer player, String id, boolean announce) {
        if (player == null) return "§c无玩家";
        GalScript s = resolve(player.server, id);
        if (s == null) return "§c没有剧本 " + id;
        boolean op = player.hasPermissions(2);
        if (!op && !s.published && !s.builtin) return "§c该剧本未发布";
        GalScript.GalNode start = s.nodes.isEmpty() ? null : s.nodes.get(0);
        String startId = start == null ? "" : start.id;
        GalRuntime.begin(player, s.id, startId);
        if (start != null) {
            String jump = GalRuntime.execute(player, start.cmd);
            if (GalRuntime.CLOSE.equals(jump)) {
                GalRuntime.end(player);
                return announce ? "§7对话已关闭" : "";
            }
            if (jump != null && !jump.isEmpty() && !jump.equals(s.id)) {
                GalRuntime.Session sess = GalRuntime.sessionOf(player);
                if (sess != null && sess.jumps < 8) {
                    sess.jumps++;
                    return play(player, jump, false);
                }
            }
        }
        String json = playPayload(player, s);
        if (json.length() > MAX_PACKET) {
            GalRuntime.end(player);
            return "§c剧本文本过长";
        }
        RadarAddonNetwork.sendToClient(player, new GalOpenPacket(false, json, startId));
        return announce ? "§a播放 " + s.title : "";
    }

    public static String step(ServerPlayer player, String scriptId, String nodeId, String action) {
        if (player == null) return "";
        GalRuntime.Session sess = GalRuntime.sessionOf(player);
        if (sess == null) return "";
        if (!sess.scriptId.equals(scriptId) || !sess.nodeId.equals(nodeId)) return "";
        if (!GalRuntime.rateOk(sess, player.server.getTickCount())) return "";
        GalScript s = resolve(player.server, scriptId);
        if (s == null) {
            GalRuntime.end(player);
            return "";
        }
        boolean op = player.hasPermissions(2);
        if (!op && !s.published && !s.builtin) {
            GalRuntime.end(player);
            return "";
        }
        GalScript.GalNode node = s.findOrNull(nodeId);
        if (node == null) {
            GalRuntime.end(player);
            return "";
        }
        String leaveCmd = node.clickCmd;
        String nextId = node.next;
        boolean click = action == null || action.isBlank() || "click".equalsIgnoreCase(action);
        java.util.Set<String> flags = GalRuntime.flagsOf(player);
        java.util.List<GalScript.GalChoice> visible = new java.util.ArrayList<>();
        for (GalScript.GalChoice c : node.choices) {
            if (GalRuntime.matches(player, flags, c.cond, c.label)) visible.add(c);
        }
        if (!click) {
            int idx;
            try {
                idx = Integer.parseInt(action.trim());
            } catch (Exception e) {
                return "";
            }
            if (idx < 0 || idx >= visible.size()) return "";
            GalScript.GalChoice chosen = visible.get(idx);
            leaveCmd = chosen.cmd;
            nextId = chosen.next;
        } else if (!visible.isEmpty()) {
            return "";
        }
        String jump = GalRuntime.execute(player, leaveCmd);
        if (GalRuntime.CLOSE.equals(jump)) {
            GalRuntime.end(player);
            return "";
        }
        if (jump != null && !jump.isEmpty()) {
            return jumpPlay(player, sess, jump);
        }
        if (GalScript.isScriptJump(nextId)) {
            return jumpPlay(player, sess, GalScript.scriptJumpId(nextId));
        }
        if (nextId == null || nextId.isBlank()) {
            GalRuntime.end(player);
            return "";
        }
        GalScript.GalNode next = s.findOrNull(nextId);
        if (next == null) {
            GalRuntime.end(player);
            return "";
        }
        sess.nodeId = next.id;
        String enterJump = GalRuntime.execute(player, next.cmd);
        if (GalRuntime.CLOSE.equals(enterJump)) {
            GalRuntime.end(player);
            return "";
        }
        if (enterJump != null && !enterJump.isEmpty()) {
            return jumpPlay(player, sess, enterJump);
        }
        return "";
    }

    public static String closeSession(ServerPlayer player) {
        GalRuntime.end(player);
        return "";
    }

    private static String jumpPlay(ServerPlayer player, GalRuntime.Session sess, String id) {
        if (sess != null) {
            sess.jumps++;
            if (sess.jumps > 8) {
                GalRuntime.end(player);
                return "";
            }
        }
        return play(player, id, false);
    }

    private static String playPayload(ServerPlayer player, GalScript s) {
        JsonObject o = s.toJsonObject();
        JsonArray flags = new JsonArray();
        for (String f : GalRuntime.flagsOf(player)) flags.add(f);
        o.add("playerFlags", flags);
        return o.toString();
    }

    public static String openEditor(ServerPlayer player, String selectedId) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        String payload = editorPayload(player.server, selectedId);
        RadarAddonNetwork.sendToClient(player, new GalOpenPacket(true, payload, selectedId == null ? "" : selectedId));
        return "§a对话编辑器";
    }

    public static String save(ServerPlayer player, String raw) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        if (raw == null || raw.length() > MAX_JSON) return "§cJSON 过长（上限 " + MAX_JSON + "）";
        GalScript s = GalScript.fromJson(raw);
        if (s == null) return "§c解析失败";
        s.id = sanitizeId(s.id);
        if (s.id.isEmpty()) return "§c剧本 id 需小写字母开头，仅字母数字下划线";
        if (isBuiltinId(s.id)) return "§c不能覆盖内置剧本 " + s.id + "，请换一个 id";
        s.builtin = false;
        if (s.title == null || s.title.isBlank()) s.title = s.id;
        if (s.title.length() > 32) s.title = s.title.substring(0, 32);
        if (s.nodes.isEmpty()) {
            GalScript.GalNode n = new GalScript.GalNode();
            n.id = "n0";
            n.speaker = "米露";
            n.portrait = "idle";
            n.text = "……";
            s.nodes.add(n);
        }
        GalSavedData data = GalSavedData.get(player.server);
        GalScript existing = data.byId(s.id);
        if (existing == null && data.scripts.size() >= MAX_CUSTOM) {
            return "§c自定义剧本已满（" + MAX_CUSTOM + "）";
        }
        if (existing != null) {
            data.scripts.remove(existing);
        }
        data.scripts.add(s);
        data.setDirty();
        return "§a已保存 " + s.id;
    }

    public static String delete(ServerPlayer player, String id) {
        if (player == null) return "§c无玩家";
        if (!player.hasPermissions(2)) return "§c需要 OP";
        if (isBuiltinId(id)) return "§c不能删除内置剧本";
        GalSavedData data = GalSavedData.get(player.server);
        GalScript s = data.byId(id);
        if (s == null) return "§c没有 " + id;
        data.scripts.remove(s);
        data.setDirty();
        return "§a已删除 " + id;
    }

    public static String listText(MinecraftServer server) {
        StringBuilder sb = new StringBuilder("剧本：");
        for (GalScript s : all(server)) {
            sb.append("\n  ").append(s.id).append("  ").append(s.title)
                    .append(s.builtin ? " §7内置" : "")
                    .append(s.published ? " §a发布" : " §8草稿");
        }
        return sb.toString();
    }

    public static String editorPayload(MinecraftServer server, String selectedId) {
        List<GalScript> all = all(server);
        JsonObject o = new JsonObject();
        JsonArray index = new JsonArray();
        JsonArray full = new JsonArray();
        int budget = MAX_PACKET - 256;
        String pick = selectedId;
        if (pick == null || pick.isBlank()) {
            pick = all.isEmpty() ? "welcome" : all.get(0).id;
        }
        for (GalScript s : all) {
            JsonObject meta = new JsonObject();
            meta.addProperty("id", s.id);
            meta.addProperty("title", s.title);
            meta.addProperty("published", s.published);
            meta.addProperty("builtin", s.builtin);
            index.add(meta);
        }
        o.add("index", index);
        o.addProperty("selected", pick);
        for (GalScript s : all) {
            String js = s.toJson();
            if (js.length() > budget && !s.id.equals(pick)) continue;
            if (js.length() > budget && s.id.equals(pick)) {
                js = js.substring(0, Math.max(0, budget));
            }
            try {
                full.add(JsonParser.parseString(s.toJson()));
                budget -= s.toJson().length();
            } catch (Exception ignored) {
            }
            if (budget < 800) break;
        }
        o.add("scripts", full);
        String out = o.toString();
        if (out.length() > MAX_PACKET) {
            o.remove("scripts");
            JsonArray one = new JsonArray();
            GalScript sel = resolve(server, pick);
            if (sel != null) one.add(JsonParser.parseString(sel.toJson()));
            o.add("scripts", one);
            out = o.toString();
        }
        return out;
    }

    public static String sanitizeId(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (!ID.matcher(s).matches()) return "";
        return s;
    }
}
