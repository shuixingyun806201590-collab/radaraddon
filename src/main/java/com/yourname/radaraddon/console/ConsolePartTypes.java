package com.yourname.radaraddon.console;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

import static com.yourname.radaraddon.console.ConsolePartField.angle;
import static com.yourname.radaraddon.console.ConsolePartField.b;
import static com.yourname.radaraddon.console.ConsolePartField.bool;
import static com.yourname.radaraddon.console.ConsolePartField.f;
import static com.yourname.radaraddon.console.ConsolePartField.text;
import static com.yourname.radaraddon.console.ConsolePartField.unit;
import static com.yourname.radaraddon.console.ConsolePartPortSpec.SIG_B;
import static com.yourname.radaraddon.console.ConsolePartPortSpec.SIG_E;
import static com.yourname.radaraddon.console.ConsolePartPortSpec.SIG_N;
import static com.yourname.radaraddon.console.ConsolePartPortSpec.SIG_V;
import static com.yourname.radaraddon.console.ConsolePartPortSpec.in;
import static com.yourname.radaraddon.console.ConsolePartPortSpec.out;

/**
 * TK-007 §2 第一期全部 13 种部件的定义与按 ID 查找（纯静态表；Forge 注册表 {@code radaraddon:console_part}
 * 由 {@code ConsolePartsContent} 从这张表填充，两边同源）。顺序即物品/创造栏顺序。
 */
public final class ConsolePartTypes {

    private static final Map<String, ConsolePartType> BY_ID = new LinkedHashMap<>();

    public static final ConsolePartType BUTTON = reg(new ConsolePartType("button", 1, 1, sz(1, 1),
            List.of(bool("Down")), List.of(out("press", SIG_E), out("held", SIG_B)),
            false, mask(ConsoleAct.PRESS, ConsoleAct.RELEASE), 0));
    public static final ConsolePartType TOGGLE2 = reg(new ConsolePartType("toggle2", 1, 1, sz(1, 1),
            List.of(b("Pos")), List.of(out("on", SIG_B)),
            false, mask(ConsoleAct.TOGGLE_TO), 0));
    public static final ConsolePartType TOGGLE3 = reg(new ConsolePartType("toggle3", 1, 1, sz(1, 1),
            List.of(b("Pos")), List.of(out("val", SIG_N)),
            false, mask(ConsoleAct.TOGGLE_TO), 0));
    /** 配置档 0 = 连续，i = i+1 档（2..12） */
    public static final ConsolePartType KNOB = reg(new ConsolePartType("knob", 1, 1, sz(1, 1),
            List.of(unit("Val"), b("Detents")), List.of(out("val", SIG_N)),
            true, mask(ConsoleAct.KNOB_TO, ConsoleAct.WHEEL_DELTA, ConsoleAct.CONFIG_TO), 12));
    public static final ConsolePartType WHEEL = reg(new ConsolePartType("wheel", 2, 2, sz(2, 2),
            List.of(angle("Ang")), List.of(out("ang", SIG_N), out("rate", SIG_N)),
            true, mask(ConsoleAct.WHEEL_DELTA), 0));
    /** 配置档 = Color 0 红 / 1 绿 / 2 琥珀 */
    public static final ConsolePartType LAMP = reg(new ConsolePartType("lamp", 1, 1, sz(1, 1),
            List.of(bool("On"), b("Color")), List.of(in("on", SIG_B), in("dim", SIG_N)),
            false, mask(ConsoleAct.CONFIG_TO), 3));
    public static final ConsolePartType METER = reg(new ConsolePartType("meter", 1, 1, sz(1, 1),
            List.of(f("Val"), f("Min"), f("Max")), List.of(in("val", SIG_N)),
            false, 0, 0));
    /** 配置档 = Fmt 0 整数 / 1 一位小数 / 2 两位小数 */
    public static final ConsolePartType DIGITS = reg(new ConsolePartType("digits", 2, 1, sz(2, 1),
            List.of(f("Val"), b("Fmt")), List.of(in("val", SIG_N)),
            false, mask(ConsoleAct.CONFIG_TO), 3));
    /** 配置档 = Type（信号类型 B/N/E/V/T） */
    public static final ConsolePartType TERMINAL = reg(new ConsolePartType("terminal", 1, 1, sz(1, 1),
            List.of(b("Type")), List.of(in("in", ConsolePartType.SIG_DYNAMIC), out("out", ConsolePartType.SIG_DYNAMIC)),
            false, mask(ConsoleAct.CONFIG_TO), 5));
    private static final List<ConsolePartPortSpec> CRT_PORTS = List.of(
            in("video", SIG_V), in("az_mark", SIG_N), in("rng_mark", SIG_N), in("bright", SIG_N), in("mti", SIG_B), in("iff", SIG_B));
    private static final int CRT_ACTIONS = mask(ConsoleAct.CRT_CLICK, ConsoleAct.CRT_SCROLL, ConsoleAct.CONFIG_TO);
    /**
     * 同步字段：{@code Video} = 接到的视频 kind（0 无 / 1 PPI / 2 A / 3 B，D2b 图写入；D4 据此 + 面板核心坐标取画面）；
     * {@code AzMark/RngMark/Mti/Iff} = 显示参数端口的接线值（D3b 追加，图写入；客户端 CRT 接了线就用它，没接回退核心状态）。
     */
    private static final List<ConsolePartField> CRT_FIELDS = List.of(unit("Bright"), b("Zoom"), b("Video"),
            angle("AzMark"), unit("RngMark"), bool("Mti"), bool("Iff"));
    /** 2×2 或 3×3（放置时按手持物品变体） */
    public static final ConsolePartType CRT_PPI = reg(new ConsolePartType("crt_ppi", 2, 2, new int[][]{{2, 2}, {3, 3}},
            CRT_FIELDS, CRT_PORTS, true, CRT_ACTIONS, 3));
    public static final ConsolePartType CRT_A = reg(new ConsolePartType("crt_a", 2, 1, sz(2, 1),
            CRT_FIELDS, CRT_PORTS, true, CRT_ACTIONS, 3));
    public static final ConsolePartType CRT_B = reg(new ConsolePartType("crt_b", 2, 2, sz(2, 2),
            CRT_FIELDS, CRT_PORTS, true, CRT_ACTIONS, 3));
    /** 文字来自放置物品的自定义名称（创造铁砧改名），≤ 12 字符 */
    public static final ConsolePartType LABEL = reg(new ConsolePartType("label", 1, 1, sz(1, 1),
            List.of(text("Text")), Collections.emptyList(),
            false, 0, 0));

    /** TK-007 §1.4：部件 / 台 */
    public static final int MAX_PER_CONSOLE = 128;
    /** TK-007 §1.4：CRT 部件 / 台 */
    public static final int MAX_CRT_PER_CONSOLE = 6;

    private ConsolePartTypes() {}

    @Nullable
    public static ConsolePartType byId(@Nullable String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static Collection<ConsolePartType> all() {
        return Collections.unmodifiableCollection(BY_ID.values());
    }

    public static int count() {
        return BY_ID.size();
    }

    /** 物品 ID：{@code console_part_<type>}，3×3 PPI 变体加 {@code _3}。 */
    public static String itemId(ConsolePartType type, int w, int h) {
        String base = "console_part_" + type.id;
        return (w == type.w && h == type.h) ? base : base + "_" + w;
    }

    private static ConsolePartType reg(ConsolePartType t) {
        if (BY_ID.put(t.id, t) != null) throw new IllegalStateException("duplicate console part " + t.id);
        return t;
    }

    private static int[][] sz(int w, int h) {
        return new int[][]{{w, h}};
    }

    private static int mask(int... actions) {
        int m = 0;
        for (int a : actions) m |= 1 << a;
        return m;
    }
}
