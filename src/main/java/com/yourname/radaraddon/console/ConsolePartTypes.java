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
 * TK-007 §2 第一期 13 种 + A4 追加 10 种部件的定义与按 ID 查找（纯静态表；Forge 注册表 {@code radaraddon:console_part}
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

    // ---------------------------------------------------------------- A4（10-29，对标 SAM Simulator 火控舱 + 现有搜索 / 火控雷达窗口补齐；只追加）

    /** 罩盖按钮：先掀盖（Cover）才能按；发射 / 自毁 / 解除保险 */
    public static final ConsolePartType GUARDED_BUTTON = reg(new ConsolePartType("guarded_button", 1, 1, sz(1, 1),
            List.of(bool("Cover"), bool("Down")), List.of(out("press", SIG_E), out("held", SIG_B), out("armed", SIG_B)),
            false, mask(ConsoleAct.PRESS, ConsoleAct.RELEASE, ConsoleAct.TOGGLE_TO), 0));
    /** 带灯按钮：按下出脉冲，灯由 IN 端口点亮（模式键 SCAN/TWS/STT、锁定、解锁）；配置档 = 灯色 0 琥珀 / 1 绿 / 2 红 / 3 白 */
    public static final ConsolePartType LIT_BUTTON = reg(new ConsolePartType("lit_button", 1, 1, sz(1, 1),
            List.of(bool("Down"), bool("On"), b("Color")), List.of(out("press", SIG_E), out("held", SIG_B), in("lamp", SIG_B)),
            false, mask(ConsoleAct.PRESS, ConsoleAct.RELEASE, ConsoleAct.CONFIG_TO), 4));
    /** 多档旋转开关（蝙蝠柄）：Pos 0..Count-1；配置档 i = Count i+2（2..8）。制导方式、发射架选择、量程 */
    public static final ConsolePartType SELECTOR = reg(new ConsolePartType("selector", 1, 1, sz(1, 1),
            List.of(b("Pos"), b("Count")), List.of(out("val", SIG_N)),
            false, mask(ConsoleAct.KNOB_TO, ConsoleAct.CONFIG_TO), 7));
    /** 钥匙开关：0 / 1（总保险、发射许可） */
    public static final ConsolePartType KEY_SWITCH = reg(new ConsolePartType("key_switch", 1, 1, sz(1, 1),
            List.of(b("Pos")), List.of(out("on", SIG_B)),
            false, mask(ConsoleAct.TOGGLE_TO), 0));
    /** 告警字牌（发光字块）：on 亮、blink 闪；文字取物品自定义名；配置档 = 颜色 0 琥珀 / 1 红 / 2 绿 / 3 白 */
    public static final ConsolePartType ANNUNCIATOR = reg(new ConsolePartType("annunciator", 2, 1, sz(2, 1),
            List.of(bool("On"), bool("Blink"), b("Color"), text("Text")), List.of(in("on", SIG_B), in("blink", SIG_B)),
            false, mask(ConsoleAct.CONFIG_TO), 4));
    /** 告警蜂鸣器：on 时客户端响；配置档 = 音色 0 嘀 / 1 急促 / 2 低鸣 */
    public static final ConsolePartType BUZZER = reg(new ConsolePartType("buzzer", 1, 1, sz(1, 1),
            List.of(bool("On"), b("Tone")), List.of(in("on", SIG_B)),
            false, mask(ConsoleAct.CONFIG_TO), 3));
    /** 双轴操纵杆（2K12/9K33 式跟踪杆）：x,y ∈ [-1,1]，松手回中 */
    public static final ConsolePartType JOYSTICK = reg(new ConsolePartType("joystick", 2, 2, sz(2, 2),
            List.of(f("X"), f("Y")), List.of(out("x", SIG_N), out("y", SIG_N)),
            true, mask(ConsoleAct.STICK_TO), 0));
    /** 竖推子：0..1（增益、亮度、风补偿） */
    public static final ConsolePartType SLIDER = reg(new ConsolePartType("slider", 1, 2, sz(1, 2),
            List.of(unit("Val")), List.of(out("val", SIG_N)),
            true, mask(ConsoleAct.WHEEL_DELTA), 0));
    /** 四灯条（发射架 1–4 就绪 / 弹位）：Bits 低 4 位；配置档 = 颜色 0 绿 / 1 琥珀 / 2 红 */
    public static final ConsolePartType LAMP_ROW = reg(new ConsolePartType("lamp_row", 2, 1, sz(2, 1),
            List.of(b("Bits"), b("Color")), List.of(in("on1", SIG_B), in("on2", SIG_B), in("on3", SIG_B), in("on4", SIG_B)),
            false, mask(ConsoleAct.CONFIG_TO), 3));
    /** E 显（仰角–距离），画面由接上的视频端口决定（核心 {@code out.video_e}） */
    public static final ConsolePartType CRT_E = reg(new ConsolePartType("crt_e", 2, 2, sz(2, 2),
            CRT_FIELDS, CRT_PORTS, true, CRT_ACTIONS, 3));

    /**
     * FC-3 敌我识别器（2×1）：4 位拨轮码（应答机码 0..9999，0 = 不改）+ 询问按钮 + 友方（绿）/ 无应答（琥珀）两灯。
     * 点拨轮那一位 +1、滚轮 ±1（KNOB_TO 发新码）；点按钮 = 询问（按下 / 松开同按钮）。
     */
    public static final ConsolePartType IFF_PANEL = reg(new ConsolePartType("iff_panel", 2, 1, sz(2, 1),
            List.of(f("Code"), bool("Down"), bool("Friend"), bool("Unknown")),
            List.of(out("code", SIG_N), out("interrogate", SIG_E), in("friend", SIG_B), in("unknown", SIG_B)),
            false, mask(ConsoleAct.PRESS, ConsoleAct.RELEASE, ConsoleAct.KNOB_TO), 0));

    /**
     * FC-4 天线部件（2×1）：选择钮（候选碟序号）+ 名牌窗（所选碟呼号 / 结果）+ SHR / EXC / CLR 三钮 + BOUND / REMOTE 两灯。
     * 操作的是火控席绑定那台火控的天线页（{@code ConsoleAntPanel}）；名牌、灯由服务端写，绑定仍存在火控雷达上。
     */
    public static final ConsolePartType ANT_PANEL = reg(new ConsolePartType("ant_panel", 2, 1, sz(2, 1),
            List.of(b("Pos"), b("Count"), b("Btn"), b("Msg"), text("Name"), text("Bound"), bool("Remote"), bool("Ctl")),
            List.of(out("bound", SIG_B), out("remote", SIG_B), in("ctl", SIG_B)),
            false, mask(ConsoleAct.PRESS, ConsoleAct.RELEASE, ConsoleAct.KNOB_TO), 0));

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
