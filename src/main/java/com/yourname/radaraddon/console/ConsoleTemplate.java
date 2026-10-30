package com.yourname.radaraddon.console;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/**
 * 创造模板（PL-008 D6，TK-007 §4.4 / §17）：{@code data/<ns>/console_templates/<id>.json} → 校验 → {@link ConsoleBlueprint}。
 * 纯函数（只用 Gson），坏模板抛 {@link IllegalArgumentException}（消息带出错位置），由 {@link ConsoleTemplates} 记日志后跳过。
 * <p>格式 1（第二期火控席复用同一格式，只换方块/部件/线缆清单）：
 * <pre>
 * { "format": 1, "core_facing": "north",
 *   "blocks": [ {"id":"d1","kind":"desk|wall|slant|frame","at":[dx,dy,dz],"facing":"south"} ],
 *   "seats":  [ {"at":[dx,dy,dz],"facing":"south"} ],
 *   "parts":  [ {"id":"pwr","on":"d1","type":"toggle2","cell":[cx,cy],"size":[w,h]?,"label":"PWR"?,"state":{"Pos":1}?} ],
 *   "cables": [ {"from":"pwr.on","to":"core.set.pwr"} ] }
 * </pre>
 * 坐标相对核心、按 {@code core_facing} 作图（摆放时随核心朝向旋转）；{@code facing}：竖板/斜台 = 面法线（朝操作员），
 * 台面 = 画面"上"（操作员看出去的方向），椅子 = 坐下看的方向。线缆 {@code from} 必须是 OUT、{@code to} 必须是 IN；
 * 端点写 {@code 部件id.端口id} 或 {@code core.<核心端口 ID>}（TK-007 §4.2）。{@code state} 只能写该部件的同步字段（§2 状态列）。
 * 校验：全部方块经面相邻连到核心（框架桥接）、面板/框架 ≤ 32、深度 ≤ 64、部件 ≤ 128 / CRT ≤ 6、格子不越界不重叠、
 * 线缆 ≤ 192 且按接线规则（类型/方向/扇入 1/扇出 8/无环）逐条能接上、椅子 ≤ 4 且正对模板里的某块面板。
 */
public final class ConsoleTemplate {

    public static final int FORMAT = 1;
    public final String id;
    public final ConsoleBlueprint blueprint;

    private ConsoleTemplate(String id, ConsoleBlueprint blueprint) {
        this.id = id;
        this.blueprint = blueprint;
    }

    // ------------------------------------------------------------------ 解析

    public static ConsoleTemplate parse(String id, JsonObject root) {
        if (!ConsoleTemplatePacket.validId(id)) throw new IllegalArgumentException("bad template id " + id);
        if (root == null) throw new IllegalArgumentException("empty template");
        if (intOf(root, "format", "format") != FORMAT) throw new IllegalArgumentException("format must be " + FORMAT);
        Direction facing = dir(root, "core_facing", "core_facing");

        // ---- 方块
        Map<String, ConsoleBlueprint.Piece> named = new HashMap<>();
        List<ConsoleBlueprint.Piece> blocks = new ArrayList<>();
        Set<BlockPos> taken = new HashSet<>();
        taken.add(BlockPos.ZERO);
        JsonArray ba = array(root, "blocks", "blocks");
        for (int i = 0; i < ba.size(); i++) {
            String at = "blocks[" + i + "]";
            JsonObject o = object(ba.get(i), at);
            ConsoleBlueprint.Kind kind = kind(str(o, "kind", at));
            if (kind == ConsoleBlueprint.Kind.SEAT) throw new IllegalArgumentException(at + ": seats go in \"seats\"");
            int[] p = vec(o, "at", 3, at);
            Direction d = kind == ConsoleBlueprint.Kind.FRAME ? null : dir(o, "facing", at);
            if (!taken.add(new BlockPos(p[0], p[1], p[2]))) throw new IllegalArgumentException(at + ": position taken");
            ConsoleBlueprint.Piece piece = new ConsoleBlueprint.Piece(p[0], p[1], p[2], kind, d, new ListTag());
            blocks.add(piece);
            if (o.has("id")) {
                String bid = str(o, "id", at);
                if (named.put(bid, piece) != null) throw new IllegalArgumentException(at + ": duplicate id " + bid);
            }
        }
        checkMembers(blocks);

        // ---- 部件（按面板分组，用真的放置规则查越界/重叠）
        Map<ConsoleBlueprint.Piece, ConsolePanelParts> panels = new LinkedHashMap<>();
        Map<String, PartRef> parts = new HashMap<>();
        int crts = 0, total = 0;
        JsonArray pa = optArray(root, "parts");
        for (int i = 0; i < pa.size(); i++) {
            String at = "parts[" + i + "]";
            JsonObject o = object(pa.get(i), at);
            String pid = str(o, "id", at);
            if (!ConsoleCableEnd.validPortId(pid) || pid.contains(".") || "core".equals(pid)) {
                throw new IllegalArgumentException(at + ": bad part id " + pid);
            }
            ConsoleBlueprint.Piece on = named.get(str(o, "on", at));
            if (on == null || !on.kind().panel()) throw new IllegalArgumentException(at + ": \"on\" must name a panel");
            ConsolePartType type = ConsolePartTypes.byId(str(o, "type", at));
            if (type == null) throw new IllegalArgumentException(at + ": unknown part type");
            int[] cell = vec(o, "cell", 2, at);
            int[] size = o.has("size") ? vec(o, "size", 2, at) : new int[]{type.w, type.h};
            String label = o.has("label") ? str(o, "label", at) : null;
            if (label != null && label.length() > ConsolePart.LABEL_MAX) throw new IllegalArgumentException(at + ": label > 12");
            ConsolePanelParts pp = panels.computeIfAbsent(on, k -> new ConsolePanelParts());
            ConsolePart part = pp.place(type, cell[0], cell[1], size[0], size[1], label);
            if (part == null) throw new IllegalArgumentException(at + ": cell out of bounds / overlaps / size not allowed");
            if (o.has("state")) applyState(type, part.state, object(o.get("state"), at + ".state"), at);
            if (parts.put(pid, new PartRef(on, part)) != null) throw new IllegalArgumentException(at + ": duplicate id " + pid);
            total++;
            if (type.isCrt()) crts++;
        }
        if (total > ConsolePartTypes.MAX_PER_CONSOLE) throw new IllegalArgumentException("parts > " + ConsolePartTypes.MAX_PER_CONSOLE);
        if (crts > ConsolePartTypes.MAX_CRT_PER_CONSOLE) throw new IllegalArgumentException("crt parts > " + ConsolePartTypes.MAX_CRT_PER_CONSOLE);
        List<ConsoleBlueprint.Piece> withParts = new ArrayList<>();
        for (ConsoleBlueprint.Piece b : blocks) {
            ConsolePanelParts pp = panels.get(b);
            withParts.add(pp == null ? b : new ConsoleBlueprint.Piece(b.dx(), b.dy(), b.dz(), b.kind(), b.dir(), pp.toNbt()));
        }

        // ---- 线缆（逐条按真的接线规则接进一张临时图）
        ConsoleGraph graph = new ConsoleGraph();
        JsonArray ca = optArray(root, "cables");
        for (int i = 0; i < ca.size(); i++) {
            String at = "cables[" + i + "]";
            JsonObject o = object(ca.get(i), at);
            ConsolePort from = port(parts, str(o, "from", at), at + ".from");
            ConsolePort to = port(parts, str(o, "to", at), at + ".to");
            if (!from.output()) throw new IllegalArgumentException(at + ": \"from\" must be an OUT port");
            if (to.output()) throw new IllegalArgumentException(at + ": \"to\" must be an IN port");
            int code = graph.connect(from, to);
            if (code != ConsoleFeedbackPacket.CONNECTED) {
                throw new IllegalArgumentException(at + ": " + ConsoleFeedbackPacket.langKey(code));
            }
        }

        // ---- 椅子
        List<ConsoleBlueprint.Piece> seats = new ArrayList<>();
        JsonArray sa = optArray(root, "seats");
        if (sa.size() > ConsoleSeatRules.MAX_SEATS) throw new IllegalArgumentException("seats > " + ConsoleSeatRules.MAX_SEATS);
        for (int i = 0; i < sa.size(); i++) {
            String at = "seats[" + i + "]";
            JsonObject o = object(sa.get(i), at);
            int[] p = vec(o, "at", 3, at);
            Direction d = dir(o, "facing", at);
            if (!taken.add(new BlockPos(p[0], p[1], p[2]))) throw new IllegalArgumentException(at + ": position taken");
            ConsoleBlueprint.Piece seat = new ConsoleBlueprint.Piece(p[0], p[1], p[2], ConsoleBlueprint.Kind.SEAT, d, null);
            if (seatPanel(blocks, seat) == null) throw new IllegalArgumentException(at + ": no template panel faces this seat");
            seats.add(seat);
        }
        return new ConsoleTemplate(id, new ConsoleBlueprint(facing, withParts, seats, graph.cables()));
    }

    /** 模板里椅子正对的面板（{@link ConsoleSeatRules#panelCandidates} 优先级）；没有 → null。 */
    public static ConsoleBlueprint.Piece seatPanel(List<ConsoleBlueprint.Piece> blocks, ConsoleBlueprint.Piece seat) {
        Direction f = seat.dir();
        if (f == null) return null;
        for (int[] c : ConsoleSeatRules.panelCandidates(f.getStepX(), f.getStepZ())) {
            for (ConsoleBlueprint.Piece b : blocks) {
                if (!b.kind().panel() || !b.at(seat.dx() + c[0], seat.dy() + c[1], seat.dz() + c[2])) continue;
                Direction n = b.normal();
                if (ConsoleSeatRules.faces(b.kind().panelKind(), n.getStepX(), n.getStepY(), n.getStepZ(),
                        f.getStepX(), f.getStepZ(), c[1])) return b;
            }
        }
        return null;
    }

    /** 全部方块经面相邻（框架桥接）连到核心，且面板/框架/深度不超 TK-007 1.4（用真的成员 BFS）。 */
    static void checkMembers(List<ConsoleBlueprint.Piece> blocks) {
        Map<BlockPos, ConsoleNodeKind> map = new HashMap<>();
        map.put(BlockPos.ZERO, ConsoleNodeKind.CORE);
        for (ConsoleBlueprint.Piece b : blocks) map.put(new BlockPos(b.dx(), b.dy(), b.dz()), b.kind().node());
        Function<BlockPos, ConsoleNodeKind> probe = p -> map.getOrDefault(p, ConsoleNodeKind.NONE);
        ConsoleScan scan = ConsoleMembers.collect(BlockPos.ZERO, probe);
        if (scan.overflow()) throw new IllegalArgumentException("over panel/frame/depth limit (32/32/64)");
        for (ConsoleBlueprint.Piece b : blocks) {
            if (!scan.members().contains(new BlockPos(b.dx(), b.dy(), b.dz()))) {
                throw new IllegalArgumentException("block at " + b.dx() + "," + b.dy() + "," + b.dz() + " not connected to the core");
            }
        }
    }

    private record PartRef(ConsoleBlueprint.Piece panel, ConsolePart part) {}

    private static ConsolePort port(Map<String, PartRef> parts, String ref, String at) {
        int dot = ref.indexOf('.');
        if (dot <= 0 || dot == ref.length() - 1) throw new IllegalArgumentException(at + ": expected owner.port, got " + ref);
        String owner = ref.substring(0, dot), pid = ref.substring(dot + 1);
        if ("core".equals(owner)) {
            ConsoleCorePorts.Spec s = ConsoleCorePorts.byId(pid);
            if (s == null) throw new IllegalArgumentException(at + ": unknown core port " + pid);
            return s.port();
        }
        PartRef r = parts.get(owner);
        if (r == null) throw new IllegalArgumentException(at + ": unknown part " + owner);
        ConsoleBlueprint.Piece b = r.panel;
        ConsolePort p = ConsolePartPorts.portOf(BlockPos.ZERO, new BlockPos(b.dx(), b.dy(), b.dz()), r.part, pid);
        if (p == null) throw new IllegalArgumentException(at + ": part " + owner + " has no port " + pid);
        return p;
    }

    /** {@code state} 只写同步字段，按字段类型夹限（与玩家操作同一套边界）。 */
    private static void applyState(ConsolePartType type, CompoundTag state, JsonObject o, String at) {
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            ConsolePartField field = null;
            for (ConsolePartField f : type.fields) if (f.key().equals(e.getKey())) field = f;
            if (field == null) throw new IllegalArgumentException(at + ".state: " + type.id + " has no field " + e.getKey());
            if (!(e.getValue() instanceof JsonPrimitive v)) throw new IllegalArgumentException(at + ".state." + e.getKey() + ": not a value");
            String k = field.key();
            switch (field.kind()) {
                case BOOL: state.putBoolean(k, v.isBoolean() ? v.getAsBoolean() : v.getAsDouble() != 0); break;
                case BYTE: state.putByte(k, (byte) Math.max(-128, Math.min(127, v.getAsInt()))); break;
                case UNIT: state.putFloat(k, ConsolePartType.clamp(finite(v, at), 0f, 1f)); break;
                case ANGLE: state.putFloat(k, ConsolePartType.wrap360(finite(v, at))); break;
                case FLOAT: state.putFloat(k, finite(v, at)); break;
                case TEXT12: state.putString(k, ConsolePartType.clampText(v.getAsString())); break;
            }
        }
        if ("knob".equals(type.id)) {
            int det = state.getByte("Detents");
            if (det == 1 || det < 0 || det > type.configCount) throw new IllegalArgumentException(at + ".state.Detents: 0 or 2.." + type.configCount);
            if (det > 1) state.putFloat("Val", Math.round(state.getFloat("Val") * (det - 1)) / (float) (det - 1));
        }
        if ("terminal".equals(type.id) && !ConsolePartPortSpec.validSignal(state.getByte("Type"))) {
            throw new IllegalArgumentException(at + ".state.Type: bad signal type");
        }
    }

    private static float finite(JsonPrimitive v, String at) {
        float f = v.getAsFloat();
        if (!Float.isFinite(f)) throw new IllegalArgumentException(at + ": not finite");
        return f;
    }

    // ------------------------------------------------------------------ JSON 小工具

    private static ConsoleBlueprint.Kind kind(String s) {
        switch (s) {
            case "wall": return ConsoleBlueprint.Kind.WALL;
            case "desk": return ConsoleBlueprint.Kind.DESK;
            case "slant": return ConsoleBlueprint.Kind.SLANT;
            case "frame": return ConsoleBlueprint.Kind.FRAME;
            default: throw new IllegalArgumentException("unknown block kind " + s);
        }
    }

    private static JsonObject object(JsonElement e, String at) {
        if (e == null || !e.isJsonObject()) throw new IllegalArgumentException(at + ": expected object");
        return e.getAsJsonObject();
    }

    private static JsonArray array(JsonObject o, String key, String at) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonArray()) throw new IllegalArgumentException(at + ": expected array");
        return e.getAsJsonArray();
    }

    private static JsonArray optArray(JsonObject o, String key) {
        return o.has(key) ? array(o, key, key) : new JsonArray();
    }

    private static String str(JsonObject o, String key, String at) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(at + "." + key + ": expected string");
        }
        return e.getAsString();
    }

    private static int intOf(JsonObject o, String key, String at) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(at + ": expected integer");
        }
        double d = e.getAsDouble();
        if (d != Math.rint(d) || Math.abs(d) > 1_000_000) throw new IllegalArgumentException(at + ": expected integer");
        return (int) d;
    }

    private static int[] vec(JsonObject o, String key, int n, String at) {
        JsonArray a = array(o, key, at + "." + key);
        if (a.size() != n) throw new IllegalArgumentException(at + "." + key + ": expected " + n + " integers");
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            JsonObject wrap = new JsonObject();
            wrap.add("v", a.get(i));
            out[i] = intOf(wrap, "v", at + "." + key);
        }
        return out;
    }

    private static Direction dir(JsonObject o, String key, String at) {
        Direction d = ConsoleBlueprint.horizontal(str(o, key, at));
        if (d == null) throw new IllegalArgumentException(at + "." + key + ": expected north/south/west/east");
        return d;
    }
}
