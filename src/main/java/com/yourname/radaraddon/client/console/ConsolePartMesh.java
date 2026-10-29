package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.console.ConsolePartPortSpec;
import com.yourname.radaraddon.console.ConsolePartType;
import com.yourname.radaraddon.console.ConsolePortGeometry;
import com.yourname.radaraddon.console.ConsoleSignal;
import net.minecraft.nbt.CompoundTag;

/**
 * 部件 3D 模型（PL-008 A3：A+ 方案，尺寸按 A1 界面卡 §3.2，单位 px = 1/16 方块 = {@link ConsoleMesh#PX} 格）。
 * 纯 Java：只读部件类型 / 尺寸 / 同步状态，写进 {@link ConsoleMesh}；面板 BER、物品图标、测试、离线预览共用这一份几何。
 * <ul>
 *   <li>坐标：部件左下角为原点，x 右、y 上、z = 面法线朝外；单位 = 1 格（1/4 方块）。所有件都有厚度（z 方向实体），贴图走 UV。</li>
 *   <li>状态动画全部用几何：旋钮 / 手轮绕法线转、拨杆绕 X 扳、按钮帽下沉、表针转、灯亮 = 发光顶点。</li>
 *   <li>LOD：{@code detail} 2 近（&lt; 24 格）全细节 + 端子；1 中（&lt; 48）圆柱 8 边、表头/数码并成一块；0 远：6 边、只留主体与状态件。</li>
 *   <li>端子（端口座）在部件下沿，位置与 {@link ConsolePortGeometry#slotFace} 同一公式（线缆插头对得上）。</li>
 * </ul>
 */
public final class ConsolePartMesh {

    /** CRT 屏面（玻璃顶）在部件局部坐标的高度；{@link ConsoleCrtRenderer} 在其上 0.002 贴画面 */
    public static final float CRT_GLASS_Z = 1f * ConsoleMesh.PX * 0.5f;
    public static final float CRT_SCREEN_Z = CRT_GLASS_Z + 0.002f;
    /** CRT 外框高度（凸出 1.5 px） */
    public static final float CRT_FRAME_Z = 1.5f * ConsoleMesh.PX;
    /** 屏边距（格），= {@code ConsoleCrtGate.SCREEN_INSET}（测试核对） */
    public static final float SCREEN_INSET = 0.2f;
    /** 端子座 */
    public static final float SOCKET_HALF = 0.1f;
    public static final float SOCKET_Z = 0.1f;

    static final int WHITE = 0xFFFFFFFF;
    static final int C_NEEDLE = 0xFFB0281E;
    static final int C_POINTER = 0xFFF6F1E2;
    static final int C_DIGIT = 0xFFFFA826;
    static final int C_GLYPH = 0xFF1B1E1B;
    private static final float[] SIDE_STRIP = {0, 6, 16, 10};

    private ConsolePartMesh() {}

    /** A3 r3（用户："尽量圆形少一点 或者改成多边形"）：近 / 中八角、远四方，平面朝轴向（方块风） */
    public static int segments(int detail) {
        return detail >= 1 ? 8 : 4;
    }

    /** 让多边形的一条边朝 +X（八角 22.5°、四方 45°、六角 30°）：平面朝轴向，不像"圆" */
    static float ph(int seg) {
        return 180f / seg;
    }

    // ------------------------------------------------------------------ 状态 → 几何角度（测试直接查）

    /** 旋钮帽转角（度，绕 +Z 逆时针）：值 0 → +135°（左下），1 → −135°（右下），A1 §3.2 */
    public static float knobAngle(float val) {
        return 135f - 270f * clamp01(val);
    }

    /** 拨杆绕 X 的角度：负 = 杆尖朝上（开 / 上拨）。 */
    public static float toggleTilt(String typeId, int pos) {
        return "toggle2".equals(typeId) ? (pos != 0 ? -30f : 30f) : -30f * Math.max(-1, Math.min(1, pos));
    }

    /** 手轮转角：状态 Ang（顺时针度）→ 绕 +Z 的角。 */
    public static float wheelAngle(float ang) {
        return -ang;
    }

    /** 表针转角：0 → +50°（左），1 → −50°（右）。 */
    public static float needleAngle(float val, float min, float max) {
        float f = max > min ? (val - min) / (max - min) : 0f;
        return 50f - 100f * clamp01(f);
    }

    /** 按钮帽顶面高度（格）：弹起 1.5 px，按下沉 0.75 px。 */
    public static float buttonCapTop(boolean down) {
        return (0.5f + (down ? 0.25f : 1.0f)) * ConsoleMesh.PX;
    }

    private static float clamp01(float v) {
        return Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : 0f;
    }

    // ------------------------------------------------------------------ 入口

    public static void build(ConsolePart part, int detail, boolean powered, ConsoleMesh m) {
        build(part.type, part.w, part.h, part.state, detail, powered, m);
    }

    public static void build(ConsolePartType t, int w, int h, CompoundTag s, int detail, boolean powered, ConsoleMesh m) {
        float dimWas = m.dim;
        m.dim = dimWas * (powered ? 1f : 0.45f);
        int seg = segments(detail);
        float px = ConsoleMesh.PX;
        // 1×1 件的本体中心略上移，给下沿端子留 1 px
        float cx = w * 0.5f, cy = h == 1 ? 0.58f : h * 0.5f + 0.06f;
        switch (t.id) {
            case "button": {
                boolean down = s.getBoolean("Down");
                float r = 1.1f * px, c = 0.75f * px; // A3 r2：用户要小一点（胶圈 2.2 px、帽 1.5 px）
                m.box(cx - r, cy - r, 0, cx + r, cy + r, 0.5f * px, ConsolePartSprite.RUBBER, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                m.box(cx - c, cy - c, 0.5f * px, cx + c, cy + c, buttonCapTop(down),
                        down ? ConsolePartSprite.BUTTON_RED_PRESSED : ConsolePartSprite.BUTTON_RED, ConsoleMesh.FULL, ConsoleMesh.uv(0, 13, 16, 15), WHITE, false, false);
                break;
            }
            case "toggle2": case "toggle3": {
                int p = s.getByte("Pos");
                m.cyl(cx, cy, 0, 0.5f * px, 0.85f * px, 6, ph(6), ConsolePartSprite.CHROME, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                if (detail >= 2) m.cyl(cx, cy, 0.5f * px, 0.8f * px, 0.55f * px, 6, ph(6), ConsolePartSprite.CHROME, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                m.push();
                m.translate(cx, cy, 0.6f * px);
                m.rotX(toggleTilt(t.id, p));
                float a = 0.5f * px;
                m.box(-a * 0.6f, -a * 0.6f, 0, a * 0.6f, a * 0.6f, 2.0f * px, ConsolePartSprite.CHROME, ConsoleMesh.FULL, ConsoleMesh.uv(4, 0, 8, 16), WHITE, false, false);
                if (detail >= 2) {
                    m.cyl(0, 0, 2.0f * px, 2.5f * px, 0.5f * px, 6, ph(6), ConsolePartSprite.CHROME, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                }
                m.pop();
                break;
            }
            case "knob": {
                float val = s.getFloat("Val");
                if (detail >= 2) m.cyl(cx, cy, 0, 0.5f * px, 1.55f * px, seg, ph(seg), ConsolePartSprite.KNOB_SKIRT, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                m.push();
                m.translate(cx, cy, 0.5f * px);
                m.rotZ(knobAngle(val));
                // 帽：上 = 12 点钟方向的白指示线（贴图）随几何转
                m.cyl(0, 0, 0, 1.5f * px, 1.15f * px, seg, ph(seg), ConsolePartSprite.KNOB_TOP, ConsoleMesh.FULL, ConsoleMesh.uv(0, 0, 16, 2), WHITE, false, false);
                if (detail >= 2) {
                    m.box(-0.12f * px, 0.1f * px, 1.5f * px, 0.12f * px, 1.05f * px, 1.65f * px, ConsolePartSprite.PAINT, ConsoleMesh.FULL, ConsoleMesh.FULL, C_POINTER, false, false);
                }
                m.pop();
                break;
            }
            case "wheel": {
                float ang = s.getFloat("Ang");
                float rOut = Math.min(w, h) * 0.5f - 0.06f, rIn = rOut - 1.0f * px;
                int rimSeg = 8;
                m.cyl(cx, cy, 0, 1.4f * px, 0.6f * px, seg == 6 ? 6 : 8, ph(seg == 6 ? 6 : 8), ConsolePartSprite.CHROME, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                m.push();
                m.translate(cx, cy, 0);
                m.rotZ(wheelAngle(ang));
                m.ring(0, 0, 1.4f * px, 2.5f * px, rIn, rOut, rimSeg, ConsolePartSprite.WHEEL, ConsoleMesh.FULL, ConsoleMesh.uv(0, 6, 16, 10), WHITE, false);
                m.cyl(0, 0, 1.2f * px, 2.4f * px, 1.0f * px, seg, ph(seg), ConsolePartSprite.CHROME, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                if (detail >= 1) {
                    for (int i = 0; i < 3; i++) {
                        m.push();
                        m.rotZ(90f + 120f * i);
                        m.box(0.8f * px, -0.3f * px, 1.6f * px, rIn + 0.02f, 0.3f * px, 2.2f * px, ConsolePartSprite.CHROME, ConsoleMesh.uv(0, 6, 16, 10), ConsoleMesh.uv(0, 6, 16, 10), WHITE, false, false);
                        m.pop();
                    }
                    // 摇柄：轮圈上竖起的小柱
                    float hr = (rIn + rOut) * 0.5f;
                    m.cyl(hr, 0, 2.5f * px, 4.0f * px, 0.4f * px, seg == 12 ? 8 : 6, ph(seg == 12 ? 8 : 6), ConsolePartSprite.BAKELITE, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                }
                m.pop();
                break;
            }
            case "lamp": {
                boolean on = s.getBoolean("On");
                int colour = s.getByte("Color");
                if (detail >= 2) m.ring(cx, cy, 0, 0.5f * px, 1.0f * px, 1.6f * px, seg, ConsolePartSprite.CHROME, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                boolean lit = on && powered;
                ConsolePartSprite lens = lampSprite(colour, lit);
                m.cyl(cx, cy, detail >= 2 ? 0.5f * px : 0f, 1.0f * px, 1.0f * px, Math.min(seg, 8), ph(Math.min(seg, 8)), lens, ConsoleMesh.FULL, ConsoleMesh.uv(2, 7, 14, 9), WHITE, lit, false);
                if (detail >= 2) m.cyl(cx, cy, 1.0f * px, 1.35f * px, 0.6f * px, 6, ph(6), lens, ConsoleMesh.uv(3, 3, 13, 13), ConsoleMesh.uv(4, 4, 12, 6), WHITE, lit, false);
                break;
            }
            case "meter": {
                // 胶框四条 + 内凹表盘
                float x0 = 0.05f, x1 = w - 0.05f, y0 = cy - 0.4f, y1 = cy + 0.38f, b = 0.5f * px, fz = 0.5f * px;
                if (detail >= 2) {
                    frame(m, x0, y0, x1, y1, b, fz, ConsolePartSprite.HOUSING);
                    m.quad(ConsolePartSprite.GAUGE_FACE, WHITE, false, x0 + b, y0 + b, fz - 0.25f * px, 0, 16, x1 - b, y0 + b, fz - 0.25f * px, 16, 16,
                            x1 - b, y1 - b, fz - 0.25f * px, 16, 0, x0 + b, y1 - b, fz - 0.25f * px, 0, 0);
                } else {
                    m.box(x0, y0, 0, x1, y1, fz - 0.25f * px, ConsolePartSprite.GAUGE_FACE, ConsoleMesh.FULL, ConsoleMesh.uv(0, 14, 16, 16), WHITE, false, false);
                }
                if (detail >= 1) {
                    float val = s.getFloat("Val"), mn = s.getFloat("Min"), mx = s.getFloat("Max");
                    m.push();
                    m.translate(cx, y0 + b + 0.06f, fz - 0.25f * px);
                    m.rotZ(needleAngle(val, mn, mx));
                    m.box(-0.12f * px, 0, 0, 0.12f * px, (y1 - y0) - 2 * b - 0.12f, 0.25f * px, ConsolePartSprite.PAINT, ConsoleMesh.FULL, ConsoleMesh.FULL, C_NEEDLE, false, false);
                    if (detail >= 2) m.cyl(0, 0, 0, 0.35f * px, 0.3f * px, 6, ph(6), ConsolePartSprite.BAKELITE, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                    m.pop();
                }
                break;
            }
            case "digits": {
                float x0 = 0.05f, x1 = w - 0.05f, y0 = cy - 0.36f, y1 = cy + 0.36f, b = 0.6f * px, fz = 0.75f * px;
                if (detail >= 2) {
                    frame(m, x0, y0, x1, y1, b, fz, ConsolePartSprite.HOUSING);
                    m.quad(ConsolePartSprite.DIGITS_WINDOW, WHITE, false, x0 + b, y0 + b, 0.25f * px, 0, 16, x1 - b, y0 + b, 0.25f * px, 16, 16,
                            x1 - b, y1 - b, 0.25f * px, 16, 0, x0 + b, y1 - b, 0.25f * px, 0, 0);
                    if (powered) digits(m, s, x0 + b, y0 + b, x1 - b, y1 - b, 0.25f * px + 0.004f, detail);
                } else {
                    m.box(x0, y0, 0, x1, y1, 0.25f * px, ConsolePartSprite.DIGITS_WINDOW, ConsoleMesh.FULL, ConsoleMesh.uv(0, 0, 16, 1), WHITE, false, false);
                    if (detail >= 1 && powered) digits(m, s, x0 + b, y0 + b, x1 - b, y1 - b, 0.25f * px + 0.004f, detail);
                }
                break;
            }
            case "terminal": {
                int ring = signalColour(s.getByte("Type"));
                m.cyl(cx, cy, 0, 0.75f * px, 1.4f * px, seg, ph(seg), ConsolePartSprite.PAINT, ConsoleMesh.FULL, SIDE_STRIP, ring, false, false);
                if (detail >= 1) m.cyl(cx, cy, 0.75f * px, 1.25f * px, 0.8f * px, Math.min(seg, 8), ph(Math.min(seg, 8)), ConsolePartSprite.TERMINAL, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                break;
            }
            case "crt_ppi": case "crt_a": case "crt_b": {
                float in = SCREEN_INSET;
                if (detail == 0) {
                    m.box(0.04f, 0.04f, 0, w - 0.04f, h - 0.04f, CRT_GLASS_Z, ConsolePartSprite.CRT_BEZEL, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                    m.quad(ConsolePartSprite.CRT_GLASS, WHITE, false, in, in, CRT_GLASS_Z + 0.002f, 0, 16, w - in, in, CRT_GLASS_Z + 0.002f, 16, 16,
                            w - in, h - in, CRT_GLASS_Z + 0.002f, 16, 0, in, h - in, CRT_GLASS_Z + 0.002f, 0, 0);
                    break;
                }
                frame(m, 0.04f, 0.04f, w - 0.04f, h - 0.04f, in - 0.04f, CRT_FRAME_Z, ConsolePartSprite.CRT_BEZEL);
                // 屏玻璃（内凹 1 px 于框顶），画面由 ConsoleCrtRenderer 在 CRT_SCREEN_Z 叠加
                m.quad(ConsolePartSprite.CRT_GLASS, WHITE, false, in, in, CRT_GLASS_Z, 0, 16, w - in, in, CRT_GLASS_Z, 16, 16,
                        w - in, h - in, CRT_GLASS_Z, 16, 0, in, h - in, CRT_GLASS_Z, 0, 0);
                if ("crt_ppi".equals(t.id) && detail >= 1) {
                    // PPI 屏切角成八边形（A3 r3 不用圆；A 显 / B 显 画布是矩形，不遮）
                    float rs = Math.min(w, h) * 0.5f - in;
                    float ccy = h * 0.5f;
                    roundMask(m, w * 0.5f, ccy, rs, (w - 2 * in) * 0.5f, (h - 2 * in) * 0.5f, CRT_GLASS_Z, CRT_SCREEN_Z + 0.02f, detail >= 2 ? 4 : 2, detail >= 2);
                }
                break;
            }
            case "label": {
                m.box(0.05f, cy - 0.2f, 0, 0.95f * w, cy + 0.2f, 0.5f * px, ConsolePartSprite.LABEL_PLATE, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
                if (detail >= 2) {
                    String txt = s.getString("Text");
                    int n = Math.min(txt.length(), 6);
                    float gw = (0.95f * w - 0.2f) / 6f;
                    for (int i = 0; i < n; i++) {
                        if (txt.charAt(i) == ' ') continue;
                        float gx = 0.15f + i * gw, gz = 0.5f * px + 0.003f;
                        m.quad(ConsolePartSprite.PAINT, C_GLYPH, false,
                                gx, cy - 0.08f, gz, 0, 16, gx + gw * 0.65f, cy - 0.08f, gz, 16, 16,
                                gx + gw * 0.65f, cy + 0.08f, gz, 16, 0, gx, cy + 0.08f, gz, 0, 0);
                    }
                }
                break;
            }
            default:
                m.box(0.1f, 0.1f, 0, w - 0.1f, h - 0.1f, 0.1f, ConsolePartSprite.BAKELITE, ConsoleMesh.FULL, SIDE_STRIP, WHITE, false, false);
        }
        if (detail >= 2) sockets(t, w, s, detail, m);
        m.dim = dimWas;
    }

    /** 方框（四条方体围成，内孔 = [x0+b, x1−b]×[y0+b, y1−b]），高 z。 */
    static void frame(ConsoleMesh m, float x0, float y0, float x1, float y1, float b, float z, ConsolePartSprite sp) {
        float[] side = SIDE_STRIP;
        m.box(x0, y0, 0, x1, y0 + b, z, sp, ConsoleMesh.uv(0, 14, 16, 16), side, WHITE, false, false);
        m.box(x0, y1 - b, 0, x1, y1, z, sp, ConsoleMesh.uv(0, 0, 16, 2), side, WHITE, false, false);
        m.box(x0, y0 + b, 0, x0 + b, y1 - b, z, sp, ConsoleMesh.uv(0, 2, 2, 14), side, WHITE, false, false);
        m.box(x1 - b, y0 + b, 0, x1, y1 - b, z, sp, ConsoleMesh.uv(14, 2, 16, 14), side, WHITE, false, false);
    }

    /**
     * 圆屏遮罩：方屏（半宽 hx、半高 hy）里圆外的四角用黑胶木填平，带一圈朝内的侧壁（有厚度）。每角 {@code k} 段弧。
     */
    static void roundMask(ConsoleMesh m, float cx, float cy, float r, float hx, float hy, float z0, float z1, int k, boolean wall) {
        // A3 r3：不用圆，方屏切四角成正八边形（切角 = 0.586 × 半边）
        float c = 0.586f * Math.min(hx, hy);
        for (int q = 0; q < 4; q++) {
            float sx = q == 0 || q == 3 ? 1 : -1, sy = q < 2 ? 1 : -1;
            float kx = cx + sx * hx, ky = cy + sy * hy;
            float ax = kx, ay = ky - sy * c, bx = kx - sx * c, by = ky;
            boolean ccw = sx * sy > 0;
            float x0 = ccw ? ax : bx, y0 = ccw ? ay : by, x1 = ccw ? bx : ax, y1 = ccw ? by : ay;
            m.quad(ConsolePartSprite.CRT_BEZEL, WHITE, false, x0, y0, z1, 4, 4, kx, ky, z1, 8, 8, kx, ky, z1, 8, 8, x1, y1, z1, 6, 2);
            if (wall) m.quad(ConsolePartSprite.CRT_BEZEL, WHITE, false, x1, y1, z0, 0, 10, x0, y0, z0, 4, 10, x0, y0, z1, 4, 6, x1, y1, z1, 0, 6);
        }
    }

    /** 端子座：每个端口一个信号色方座 + 黑芯，位置 = 端口槽（{@link ConsolePortGeometry#SLOT_T}）。 */
    static void sockets(ConsolePartType t, int w, CompoundTag s, int detail, ConsoleMesh m) {
        int n = t.ports.size();
        if (n == 0) return;
        float y = (float) ConsolePortGeometry.SLOT_T, a = SOCKET_HALF;
        for (int i = 0; i < n; i++) {
            ConsolePartPortSpec spec = t.ports.get(i);
            float x = (i + 0.5f) / n * w;
            int col = signalColour(t.portSignal(s, spec));
            // 顶面：灰度圈乘信号色 + 黑芯（贴图）；近处再加朝下的一条侧壁（凸起 0.4 px 的座）
            m.quad(ConsolePartSprite.SOCKET, col, false,
                    x - a, y - a, SOCKET_Z, 0, 16, x + a, y - a, SOCKET_Z, 16, 16,
                    x + a, y + a, SOCKET_Z, 16, 0, x - a, y + a, SOCKET_Z, 0, 0);
            if (detail >= 2) {
                m.quad(ConsolePartSprite.SOCKET, col, false,
                        x - a, y - a, 0, 0, 16, x + a, y - a, 0, 16, 16, x + a, y - a, SOCKET_Z, 16, 15, x - a, y - a, SOCKET_Z, 0, 15);
            }
        }
    }

    /** 七段数码（发光扁片，在内凹窗口里）；中档每位只画一条亮带。 */
    static void digits(ConsoleMesh m, CompoundTag s, float x0, float y0, float x1, float y1, float z, int detail) {
        String txt = formatDigits(s.getFloat("Val"), s.getByte("Fmt"));
        int n = Math.min(txt.length(), 6);
        float cw = (x1 - x0) / 6f, ch = (y1 - y0) * 0.8f, by = y0 + (y1 - y0) * 0.1f;
        // 右对齐
        int off = 6 - n;
        for (int i = 0; i < n; i++) {
            char c = txt.charAt(i);
            float gx = x0 + (i + off) * cw + cw * 0.18f, gw = cw * 0.64f;
            if (detail < 2) {
                if (c != ' ') flat(m, gx, by + ch * 0.45f, gx + gw, by + ch * 0.55f, z);
                continue;
            }
            int segs = SEGMENTS[segIndex(c)];
            float t = Math.max(0.02f, ch * 0.12f);
            if ((segs & 1) != 0) flat(m, gx, by + ch - t, gx + gw, by + ch, z);           // a 上
            if ((segs & 2) != 0) flat(m, gx + gw - t, by + ch * 0.5f, gx + gw, by + ch, z); // b 右上
            if ((segs & 4) != 0) flat(m, gx + gw - t, by, gx + gw, by + ch * 0.5f, z);     // c 右下
            if ((segs & 8) != 0) flat(m, gx, by, gx + gw, by + t, z);                       // d 下
            if ((segs & 16) != 0) flat(m, gx, by, gx + t, by + ch * 0.5f, z);              // e 左下
            if ((segs & 32) != 0) flat(m, gx, by + ch * 0.5f, gx + t, by + ch, z);         // f 左上
            if ((segs & 64) != 0) flat(m, gx, by + ch * 0.5f - t * 0.5f, gx + gw, by + ch * 0.5f + t * 0.5f, z); // g 中
            if ((segs & 128) != 0) flat(m, gx + gw + t * 0.3f, by, gx + gw + t * 1.3f, by + t, z);              // 小数点
        }
    }

    static String formatDigits(float val, int fmt) {
        if (!Float.isFinite(val)) return "----";
        String s = fmt <= 0 ? String.valueOf(Math.round(val)) : String.format(java.util.Locale.ROOT, fmt == 1 ? "%.1f" : "%.2f", val);
        return s.length() > 6 ? s.substring(0, 6) : s;
    }

    private static void flat(ConsoleMesh m, float x0, float y0, float x1, float y1, float z) {
        m.quad(ConsolePartSprite.PAINT, C_DIGIT, true, x0, y0, z, 0, 16, x1, y0, z, 16, 16, x1, y1, z, 16, 0, x0, y1, z, 0, 0);
    }

    /** 0-9、'-'、'.'、空格以外 = 全段 */
    static final int[] SEGMENTS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F, 0x40, 0x80, 0x00, 0x7F};

    static int segIndex(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c == '-') return 10;
        if (c == '.') return 11;
        if (c == ' ') return 12;
        return 13;
    }

    static ConsolePartSprite lampSprite(int colour, boolean on) {
        switch (colour) {
            case 0: return on ? ConsolePartSprite.LAMP_RED_ON : ConsolePartSprite.LAMP_RED_OFF;
            case 1: return on ? ConsolePartSprite.LAMP_GREEN_ON : ConsolePartSprite.LAMP_GREEN_OFF;
            default: return on ? ConsolePartSprite.LAMP_AMBER_ON : ConsolePartSprite.LAMP_AMBER_OFF;
        }
    }

    /** 端子座圈 = 信号色（A+；V 用琥珀环色）。 */
    public static int signalColour(int code) {
        ConsoleSignal sig = ConsoleSignal.byCode(code);
        if (sig == null) return 0xFFAEB4B5;
        return sig.ring != 0 ? sig.ring : sig.body;
    }
}
