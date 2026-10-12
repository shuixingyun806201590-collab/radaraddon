package com.yourname.radaraddon.gal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class GalScript {

    public static final int MAX_CHOICES = 8;
    public static final int MAX_NODES = 48;

    public String id = "untitled";
    public String title = "未命名";
    public boolean published;
    public boolean builtin;
    public final List<GalNode> nodes = new ArrayList<>();
    /** 仅播放包注入，不写回存档。 */
    public final Set<String> playerFlags = new LinkedHashSet<>();

    public GalNode find(String nodeId) {
        GalNode hit = findOrNull(nodeId);
        if (hit != null) return hit;
        return nodes.isEmpty() ? null : nodes.get(0);
    }

    public GalNode findOrNull(String nodeId) {
        if (nodeId == null || nodeId.isBlank()) return null;
        for (GalNode n : nodes) {
            if (nodeId.equals(n.id)) return n;
        }
        return null;
    }

    public JsonObject toJsonObject() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id == null ? "" : id);
        o.addProperty("title", title == null ? "" : title);
        o.addProperty("published", published);
        o.addProperty("builtin", builtin);
        JsonArray arr = new JsonArray();
        for (GalNode n : nodes) arr.add(n.toJson());
        o.add("nodes", arr);
        return o;
    }

    public String toJson() {
        return toJsonObject().toString();
    }

    public static GalScript fromJson(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            JsonObject o = JsonParser.parseString(raw).getAsJsonObject();
            GalScript s = new GalScript();
            s.id = str(o, "id", "untitled");
            s.title = str(o, "title", s.id);
            s.published = o.has("published") && o.get("published").getAsBoolean();
            s.builtin = o.has("builtin") && o.get("builtin").getAsBoolean();
            if (o.has("nodes") && o.get("nodes").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("nodes")) {
                    if (!e.isJsonObject()) continue;
                    GalNode n = GalNode.fromJson(e.getAsJsonObject());
                    if (n != null) s.nodes.add(n);
                }
            }
            if (s.nodes.size() > MAX_NODES) {
                s.nodes.subList(MAX_NODES, s.nodes.size()).clear();
            }
            if (o.has("playerFlags") && o.get("playerFlags").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("playerFlags")) {
                    try {
                        String f = GalRuntime.sanitizeFlag(e.getAsString());
                        if (!f.isEmpty()) s.playerFlags.add(f);
                    } catch (Exception ignored) {
                    }
                }
            }
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    public static String str(JsonObject o, String k, String d) {
        if (o == null || !o.has(k) || o.get(k).isJsonNull()) return d;
        try {
            String v = o.get(k).getAsString();
            return v == null ? d : v;
        } catch (Exception e) {
            return d;
        }
    }

    public static int num(JsonObject o, String k, int d) {
        if (o == null || !o.has(k) || o.get(k).isJsonNull()) return d;
        try {
            return o.get(k).getAsInt();
        } catch (Exception e) {
            try {
                return Integer.parseInt(o.get(k).getAsString().trim());
            } catch (Exception e2) {
                return d;
            }
        }
    }

    public static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    public static boolean isScriptJump(String next) {
        return next != null && next.startsWith("@") && next.length() > 1;
    }

    public static String scriptJumpId(String next) {
        if (!isScriptJump(next)) return "";
        return next.substring(1).trim().toLowerCase();
    }

    public static final class GalNode {
        public String id = "n0";
        public String speaker = "米露";
        public String portrait = "idle";
        public String text = "";
        public String next = "";
        public String media = "";
        public String cmd = "";
        public String clickCmd = "";
        public String sound = "";
        public String fx = "";
        public int wait;
        public int x = -1;
        public int y = -1;
        public final List<GalChoice> choices = new ArrayList<>();

        public JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("id", id);
            o.addProperty("speaker", speaker);
            o.addProperty("portrait", portrait);
            o.addProperty("text", text);
            o.addProperty("next", next);
            o.addProperty("media", media);
            o.addProperty("cmd", cmd);
            o.addProperty("clickCmd", clickCmd);
            o.addProperty("sound", sound);
            o.addProperty("fx", fx);
            o.addProperty("wait", wait);
            o.addProperty("x", x);
            o.addProperty("y", y);
            JsonArray arr = new JsonArray();
            for (GalChoice c : choices) arr.add(c.toJson());
            o.add("choices", arr);
            return o;
        }

        public static GalNode fromJson(JsonObject o) {
            if (o == null) return null;
            GalNode n = new GalNode();
            n.id = clip(str(o, "id", "n0"), 24);
            n.speaker = str(o, "speaker", "米露");
            n.portrait = str(o, "portrait", "idle");
            n.text = clip(str(o, "text", ""), 800);
            n.next = str(o, "next", "");
            n.media = clip(str(o, "media", ""), 40);
            n.cmd = clip(str(o, "cmd", ""), 400);
            n.clickCmd = clip(str(o, "clickCmd", ""), 400);
            n.sound = clip(str(o, "sound", ""), 64);
            n.fx = clip(str(o, "fx", ""), 24);
            n.wait = Math.max(0, Math.min(1200, num(o, "wait", 0)));
            n.x = num(o, "x", -1);
            n.y = num(o, "y", -1);
            if (o.has("choices") && o.get("choices").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("choices")) {
                    if (!e.isJsonObject()) continue;
                    GalChoice c = GalChoice.fromJson(e.getAsJsonObject());
                    if (c != null) n.choices.add(c);
                    if (n.choices.size() >= MAX_CHOICES) break;
                }
            }
            return n;
        }

        public List<GalChoice> visibleChoices(net.minecraft.world.entity.player.Player player, Set<String> flags) {
            List<GalChoice> out = new ArrayList<>();
            for (GalChoice c : choices) {
                if (GalRuntime.matches(player, flags, c.cond, c.label)) out.add(c);
            }
            return out;
        }
    }

    /** 旧剧本没有坐标时，在编辑器里自动摆成网格。 */
    public static void ensureLayout(GalScript s) {
        if (s == null) return;
        int i = 0;
        for (GalNode n : s.nodes) {
            if (n.x < 0 || n.y < 0) {
                n.x = 24 + (i % 4) * 148;
                n.y = 24 + (i / 4) * 88;
            }
            i++;
        }
    }

    public static final class GalChoice {
        public String label = "";
        public String next = "";
        public String cond = "";
        public String cmd = "";

        public JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("label", label);
            o.addProperty("next", next);
            o.addProperty("cond", cond);
            o.addProperty("cmd", cmd);
            return o;
        }

        public static GalChoice fromJson(JsonObject o) {
            if (o == null) return null;
            GalChoice c = new GalChoice();
            c.label = str(o, "label", "");
            c.next = str(o, "next", "");
            c.cond = clip(str(o, "cond", ""), 64);
            c.cmd = clip(str(o, "cmd", ""), 200);
            if (c.label.isBlank()) return null;
            return c;
        }
    }
}
