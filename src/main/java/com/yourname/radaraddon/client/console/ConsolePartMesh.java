package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.console.ConsolePartPortSpec;
import com.yourname.radaraddon.console.ConsolePartType;
import com.yourname.radaraddon.console.ConsoleSignal;
import net.minecraft.nbt.CompoundTag;

/**
 * 部件 3D 模型（PL-008 A3：A+ 方案，尺寸按 A1 界面卡 §3.2，单位 px = 1/16 方块 = {@link ConsoleMesh#PX} 格）。
 * 纯 Java：只读部件类型 / 尺寸 / 同步状态，写进 {@link ConsoleMesh}；面板 BER、物品图标、测试、离线预览共用这一份几何。
 * <ul>
 *   <li>坐标：部件左下角为原点，x 右、y 上、z = 面法线朝外；单位 = 1 格（1/4 方块）。所有件都有厚度（z 方向实体），贴图走 UV。</li>
 *   <li>状态动画全部用几何：旋钮 / 手轮绕法线转、拨杆绕 X 扳、按钮帽下沉、表针转、灯亮 = 发光顶点。</li>
 *   <li>LOD：{@code detail} 2 近（&lt; 24 格）全细节；1 中（&lt; 48）八角；0 远：四方、只留主体与状态件。</li>
 *   <li>A3 r5/r6（用户"小部件和台的体素大小不一样"、"焊点不该在台上"、"贴图脏，改成 16x16"）：尺寸落在 1/32 方块网格上，
 *       贴图按面实际大小 1:1 取像素，密度与面板 / 原版方块同为 16 texel/方块，材质纯色；正面不再有端子座 / 插头——接线点在面板背面线缆穿出处（{@link ConsoleCableMesh#backPlug}）。</li>
 * </ul>
 */
public final class ConsolePartMesh {

    /** CRT 屏面（玻璃顶）在部件局部坐标的高度；{@link ConsoleCrtRenderer} 在其上 0.002 贴画面 */
    public static final float CRT_GLASS_Z = 1f / 8f;
    public static final float CRT_SCREEN_Z = CRT_GLASS_Z + 0.002f;
    /** CRT 外框高度（凸出 1.5 px） */
    public static final float CRT_FRAME_Z = 3f / 8f;
    /** 屏边距（格），= {@code ConsoleCrtGate.SCREEN_INSET}（测试核对） */
    public static final float SCREEN_INSET = 0.2f;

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

    /** 按钮帽顶面高度（格）：弹起 4 texel，按下 2 texel（行程 1 px）。 */
    public static float buttonCapTop(boolean down) {
        return (down ? 2f : 4f) / 8f;
    }

    /** 罩盖角（绕上沿铰链的 X 角）：合上 0°，掀开 −110° = 向后上翻。 */
    public static float guardAngle(boolean open) {
        return open ? -110f : 0f;
    }

    /** 多档开关柄角（度，+ = 逆时针，0 = 朝上）：档位 30° 一格，以 0 号在左对称排开。 */
    public static float selectorAngle(int pos, int count) {
        int n = Math.max(2, count);
        int p = Math.max(0, Math.min(n - 1, pos));
        return (n - 1) * 15f - 30f * p;
    }

    /** 钥匙角：0 竖直，1 顺时针 90°。 */
    public static float keyAngle(int pos) {
        return pos != 0 ? -90f : 0f;
    }

    /** 操纵杆倾角 {绕 Y, 绕 X}：满偏 20°，x 右倾、y 上倾。 */
    public static float[] stickTilt(float x, float y) {
        float cx = Math.max(-1f, Math.min(1f, Float.isFinite(x) ? x : 0f)), cy = Math.max(-1f, Math.min(1f, Float.isFinite(y) ? y : 0f));
        return new float[]{20f * cx, -20f * cy};
    }

    /** 推子钮中心 y（格）：0 在下端（3 texel）、1 在上端（顶 − 3 texel）。 */
    public static float sliderY(float val, int h) {
        float y0 = 3f / 8f, y1 = h - 3f / 8f;
        return y0 + (y1 - y0) * clamp01(val);
    }

    static final int C_BRASS = 0xFFC9A227;
    private static final int[] LIT = {0xFFFFAA30, 0xFF3FCF5A, 0xFFF0503E, 0xFFE8E4D0};

    static int litColour(int c, boolean lit) {
        int base = LIT[Math.max(0, Math.min(3, c))];
        return lit ? base : dimmed(base, 0.38f);
    }

    static int annunColour(int c, boolean lit) {
        int[] tbl = {0xFFFFAA30, 0xFFF0503E, 0xFF3FCF5A, 0xFFE8E4D0};
        int base = tbl[Math.max(0, Math.min(3, c))];
        return lit ? base : dimmed(base, 0.32f);
    }

    static int rowColour(int c, boolean lit) {
        int[] tbl = {0xFF3FCF5A, 0xFFFFAA30, 0xFFF0503E};
        int base = tbl[Math.max(0, Math.min(2, c))];
        return lit ? base : dimmed(base, 0.35f);
    }

    static int dimmed(int argb, float k) {
        int r = (int) (((argb >> 16) & 255) * k), g = (int) (((argb >> 8) & 255) * k), b = (int) ((argb & 255) * k);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static float clamp01(float v) {
        return Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : 0f;
    }

    // ------------------------------------------------------------------ 入口

    public static void build(ConsolePart part, int detail, boolean powered, ConsoleMesh m) {
        build(part.type, part.w, part.h, part.state, detail, powered, m);
    }

    // ------------------------------------------------------------------ texel 网格（A3 r5：与面板同为 32 texel/方块）

    /** 1 texel = 1/32 方块 = 1/8 格（部件单位） */
    public static final float TEXEL = 1f / 8f;

    static float t(double texels) {
        return (float) (texels * TEXEL);
    }

    /** 方体，坐标单位 texel。 */
    static void bx(ConsoleMesh m, double x0, double y0, double z0, double x1, double y1, double z1, ConsolePartSprite sp, int argb, boolean glow, boolean bottom) {
        m.box(t(x0), t(y0), t(z0), t(x1), t(y1), t(z1), sp, ConsoleMesh.FULL, ConsoleMesh.FULL, argb, glow, bottom);
    }

    /** 正多边形柱，{@code half} = 中心到平面的距离（texel），平面朝轴向（八角 / 四方 / 六角）。 */
    static void prism(ConsoleMesh m, double cx, double cy, double z0, double z1, double half, int seg, ConsolePartSprite sp, int argb, boolean glow) {
        float r = (float) (half / Math.cos(Math.PI / seg));
        m.cyl(t(cx), t(cy), t(z0), t(z1), t(r), seg, ph(seg), sp, ConsoleMesh.FULL, ConsoleMesh.FULL, argb, glow, false);
    }

    static void flatT(ConsoleMesh m, double x0, double y0, double x1, double y1, double z, ConsolePartSprite sp, int argb, boolean glow) {
        m.quad(sp, argb, glow, t(x0), t(y0), t(z), 0, 16, t(x1), t(y0), t(z), 16, 16, t(x1), t(y1), t(z), 16, 0, t(x0), t(y1), t(z), 0, 0);
    }

    /** 像素字：左下角 (x,y)（texel），每像素边长 {@code p} texel，行高 5p。 */
    static void text(ConsoleMesh m, String s, double x, double y, double z, double p, double pitch, int argb, boolean glow) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            for (int row = 0; row < ConsolePixelFont.H; row++) {
                for (int col = 0; col < ConsolePixelFont.W; col++) {
                    if (!ConsolePixelFont.pixel(c, col, row)) continue;
                    double px0 = x + i * pitch + col * p, py0 = y + (ConsolePixelFont.H - 1 - row) * p;
                    flatT(m, px0, py0, px0 + p, py0 + p, z, ConsolePartSprite.PAINT, argb, glow);
                }
            }
        }
    }

    /** 居中的一行 / 两行字（字区 x0..x1，y0..y1，texel）。 */
    static void label(ConsoleMesh m, String raw, double x0, double y0, double x1, double y1, double z, double p, int lines, int argb, boolean glow) {
        double pitch = p * 4;
        int per = Math.max(1, (int) Math.floor((x1 - x0 + p) / pitch));
        String[] ls = ConsolePixelFont.wrap(raw, per, lines);
        int used = 0;
        for (String l : ls) if (!l.isEmpty()) used++;
        if (used == 0) return;
        double lineH = p * 6, total = used * lineH - p;
        double ys = (y0 + y1) * 0.5 + total * 0.5 - p * 5;
        int k = 0;
        for (String l : ls) {
            if (l.isEmpty()) continue;
            double w = l.length() * pitch - p;
            text(m, l, (x0 + x1) * 0.5 - w * 0.5, ys - k * lineH, z, p, pitch, argb, glow);
            k++;
        }
    }

    public static void build(ConsolePartType t, int w, int h, CompoundTag s, int detail, boolean powered, ConsoleMesh m) {
        float dimWas = m.dim;
        m.dim = dimWas * (powered ? 1f : 0.45f);
        int seg = segments(detail);
        double W = w * 8, H = h * 8, cx = W / 2, cy = H / 2; // texel
        switch (t.id) {
            case "button": {
                boolean down = s.getBoolean("Down");
                bx(m, cx - 3, cy - 3, 0, cx + 3, cy + 3, 1, ConsolePartSprite.RUBBER, WHITE, false, false);
                if (detail >= 2) bx(m, cx - 2.5, cy - 2.5, 1, cx + 2.5, cy + 2.5, 1.5, ConsolePartSprite.RUBBER, 0xFFD0D0D0, false, false);
                bx(m, cx - 2, cy - 2, 1, cx + 2, cy + 2, buttonCapTop(down) / TEXEL,
                        down ? ConsolePartSprite.BUTTON_RED_PRESSED : ConsolePartSprite.BUTTON_RED, WHITE, false, false);
                break;
            }
            case "toggle2": case "toggle3": {
                int p = s.getByte("Pos");
                // A3 r7（用户"拨杆长了点"、"细一点"）：方座 4×4 + 半像素台阶的六角螺母 + 细杆 1 texel，总长约旧版 2/3
                bx(m, cx - 2, cy - 2, 0, cx + 2, cy + 2, 0.5, ConsolePartSprite.CHROME, WHITE, false, false);
                if (detail >= 2) prism(m, cx, cy, 0.5, 1.5, 1.5, 6, ConsolePartSprite.CHROME, 0xFFC8CCCC, false);
                m.push();
                m.translate(t(cx), t(cy), t(1.5));
                m.rotX(toggleTilt(t.id, p));
                // A3 r8（用户"拨杆不需要顶部的那个头"）：只留一根细杆
                bx(m, -0.5, -0.5, 0, 0.5, 0.5, 3.5, ConsolePartSprite.CHROME, WHITE, false, false);
                m.pop();
                break;
            }
            case "knob": {
                float val = s.getFloat("Val");
                // A3 r7（用户"旋钮高了点"）：薄裙座 0.5 + 帽 1.5 + 半像素收顶，总高 2.5 texel（旧 4.5）
                if (detail >= 2) prism(m, cx, cy, 0, 0.5, 3, seg, ConsolePartSprite.CHROME, WHITE, false);
                m.push();
                m.translate(t(cx), t(cy), t(0.5));
                m.rotZ(knobAngle(val));
                prism(m, 0, 0, 0, 1.5, 2, seg, ConsolePartSprite.KNOB_TOP, WHITE, false);
                if (detail >= 2) prism(m, 0, 0, 1.5, 2, 1.5, seg, ConsolePartSprite.KNOB_TOP, WHITE, false);
                if (detail >= 1) bx(m, -0.5, 0, detail >= 2 ? 2 : 1.5, 0.5, 2, detail >= 2 ? 2.25 : 1.75, ConsolePartSprite.PAINT, C_POINTER, false, false);
                m.pop();
                break;
            }
            case "wheel": {
                float ang = s.getFloat("Ang");
                prism(m, cx, cy, 0, 2, 1, seg == 4 ? 4 : 8, ConsolePartSprite.CHROME, WHITE, false);
                m.push();
                m.translate(t(cx), t(cy), 0);
                m.rotZ(wheelAngle(ang));
                float rOut = (float) (7 / Math.cos(Math.PI / 8)), rIn = (float) (6 / Math.cos(Math.PI / 8));
                m.ring(0, 0, t(2), t(4), t(rIn), t(rOut), 8, ConsolePartSprite.WHEEL, ConsoleMesh.FULL, ConsoleMesh.FULL, WHITE, false);
                prism(m, 0, 0, 2, 4, 2, seg == 4 ? 4 : 8, ConsolePartSprite.CHROME, WHITE, false);
                if (detail >= 1) {
                    for (int i = 0; i < 3; i++) {
                        m.push();
                        m.rotZ(90f + 120f * i);
                        bx(m, 2, -0.5, 2.5, 6.1, 0.5, 3.5, ConsolePartSprite.CHROME, WHITE, false, false);
                        m.pop();
                    }
                    // 摇柄：轮圈上竖起的方柱
                    bx(m, 6, -0.5, 4, 7, 0.5, 7, ConsolePartSprite.BAKELITE, WHITE, false, false);
                }
                m.pop();
                break;
            }
            case "lamp": {
                boolean lit = s.getBoolean("On") && powered;
                ConsolePartSprite lens = lampSprite(s.getByte("Color"), lit);
                if (detail >= 2) m.ring(t(cx), t(cy), 0, t(1), t(2 / Math.cos(Math.PI / 8)), t(3 / Math.cos(Math.PI / 8)), 8,
                        ConsolePartSprite.CHROME, ConsoleMesh.FULL, ConsoleMesh.FULL, WHITE, false, false);
                prism(m, cx, cy, detail >= 2 ? 1 : 0, 2, 2, Math.max(4, seg), lens, WHITE, lit);
                if (detail >= 2) prism(m, cx, cy, 2, 3, 1, 8, lens, WHITE, lit);
                break;
            }
            case "meter": {
                // 灰绿外壳 8×8（边 1 texel）+ 内凹 6×6 表盘
                if (detail >= 2) frameT(m, 0, 0, W, H, 1, 2, ConsolePartSprite.HOUSING);
                else bx(m, 0, 0, 0, W, H, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                flatT(m, 1, 1, W - 1, H - 1, 1.01, ConsolePartSprite.GAUGE_FACE, WHITE, false);
                if (detail >= 1) {
                    float val = s.getFloat("Val"), mn = s.getFloat("Min"), mx = s.getFloat("Max");
                    m.push();
                    m.translate(t(cx), t(2), t(1.05));
                    m.rotZ(needleAngle(val, mn, mx));
                    bx(m, -0.25, 0, 0, 0.25, H - 3.5, 0.25, ConsolePartSprite.PAINT, C_NEEDLE, false, false);
                    if (detail >= 2) bx(m, -0.5, -0.5, 0, 0.5, 0.5, 0.5, ConsolePartSprite.BAKELITE, WHITE, false, false);
                    m.pop();
                }
                break;
            }
            case "digits": {
                if (detail >= 2) frameT(m, 0, 0, W, H, 1, 2, ConsolePartSprite.HOUSING);
                else bx(m, 0, 0, 0, W, H, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                flatT(m, 1, 1, W - 1, H - 1, 1.01, ConsolePartSprite.DIGITS_WINDOW, WHITE, false);
                if (detail >= 1 && powered) {
                    String txt = formatDigits(s.getFloat("Val"), s.getByte("Fmt"));
                    // 字高受窗口限制（6 texel → 像素 ≤ 1 texel = 与面板同一像素尺寸）；位数多时等比缩小
                    double pitch = Math.min(4, (W - 2.5) / Math.max(1, txt.length())), p = Math.min(1.0, pitch * 0.75);
                    // 右对齐，竖直居中
                    double x = W - 1.5 - txt.length() * pitch + (pitch - 3 * p), y = (H - 5 * p) / 2;
                    text(m, txt, x, y, 1.03, p, pitch, C_DIGIT, true);
                }
                break;
            }
            case "terminal": {
                prism(m, cx, cy, 0, 1, 3, Math.max(4, seg), ConsolePartSprite.PAINT, signalColour(s.getByte("Type")), false);
                if (detail >= 1) prism(m, cx, cy, 1, 2, 2, 4, ConsolePartSprite.TERMINAL, WHITE, false);
                break;
            }
            case "crt_ppi": case "crt_a": case "crt_b": case "crt_e": {
                float in = SCREEN_INSET;
                if (detail == 0) {
                    bx(m, 0, 0, 0, W, H, 1, ConsolePartSprite.CRT_BEZEL, WHITE, false, false);
                    m.quad(ConsolePartSprite.CRT_GLASS, WHITE, false, in, in, CRT_GLASS_Z + 0.002f, 0, 16, w - in, in, CRT_GLASS_Z + 0.002f, 16, 16,
                            w - in, h - in, CRT_GLASS_Z + 0.002f, 16, 0, in, h - in, CRT_GLASS_Z + 0.002f, 0, 0);
                    break;
                }
                frame(m, 0, 0, w, h, in, CRT_FRAME_Z, ConsolePartSprite.CRT_BEZEL);
                // 屏玻璃（内凹于框顶），画面由 ConsoleCrtRenderer 在 CRT_SCREEN_Z 叠加
                m.quad(ConsolePartSprite.CRT_GLASS, WHITE, false, in, in, CRT_GLASS_Z, 0, 16, w - in, in, CRT_GLASS_Z, 16, 16,
                        w - in, h - in, CRT_GLASS_Z, 16, 0, in, h - in, CRT_GLASS_Z, 0, 0);
                if ("crt_ppi".equals(t.id) && detail >= 1) {
                    // PPI 屏切角成八边形（A 显 / B 显 / E 显画布是矩形，不遮）
                    float rs = Math.min(w, h) * 0.5f - in;
                    roundMask(m, w * 0.5f, h * 0.5f, rs, (w - 2 * in) * 0.5f, (h - 2 * in) * 0.5f, CRT_GLASS_Z, CRT_SCREEN_Z + 0.02f, detail >= 2 ? 4 : 2, detail >= 2);
                }
                break;
            }
            case "label": {
                // 铝铭牌 8×7（不贴边到上沿），两行像素字（字比面板细一档，同原版告示牌）
                bx(m, 0, 0, 0, W, H - 1, 1, ConsolePartSprite.LABEL_PLATE, WHITE, false, false);
                if (detail >= 2) label(m, s.getString("Text"), 0.5, 0.5, W - 0.5, H - 1.5, 1.01, 0.5, 2, C_GLYPH, false);
                break;
            }
            // ---------------------------------------------------------------- A4 新部件
            case "guarded_button": {
                boolean cover = s.getBoolean("Cover"), down = s.getBoolean("Down");
                bx(m, cx - 3, cy - 3, 0, cx + 3, cy + 3, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                bx(m, cx - 2, cy - 2, 1, cx + 2, cy + 2, buttonCapTop(down) / TEXEL,
                        down ? ConsolePartSprite.BUTTON_RED_PRESSED : ConsolePartSprite.BUTTON_RED, WHITE, false, false);
                // 罩盖：铰链在上沿（y = cy+3），合上平盖在按钮上方，掀开向后上翻 110°
                m.push();
                m.translate(t(cx), t(cy + 3), t(5));
                m.rotX(guardAngle(cover));
                bx(m, -3, -6, 0, 3, 0, 1, ConsolePartSprite.GUARD, WHITE, false, true);
                if (detail >= 1) {
                    bx(m, -3, -6, -3, -2, 0, 0, ConsolePartSprite.GUARD, WHITE, false, true);
                    bx(m, 2, -6, -3, 3, 0, 0, ConsolePartSprite.GUARD, WHITE, false, true);
                }
                m.pop();
                break;
            }
            case "lit_button": {
                boolean down = s.getBoolean("Down"), lit = s.getBoolean("On") && powered;
                bx(m, cx - 3, cy - 3, 0, cx + 3, cy + 3, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                bx(m, cx - 2, cy - 2, 1, cx + 2, cy + 2, down ? 2 : 3, ConsolePartSprite.LENS, litColour(s.getByte("Color"), lit), lit, false);
                break;
            }
            case "selector": {
                int n = Math.max(2, s.getByte("Count")), pos = s.getByte("Pos");
                prism(m, cx, cy, 0, 1, 3, 8, ConsolePartSprite.CHROME, WHITE, false);
                if (detail >= 2) {
                    for (int i = 0; i < n; i++) {
                        double a = Math.toRadians(90 + selectorAngle(i, n));
                        double tx = Math.round(cx + Math.cos(a) * 3.5 - 0.5), ty = Math.round(cy + Math.sin(a) * 3.5 - 0.5);
                        bx(m, tx, ty, 0, tx + 1, ty + 1, 0.5, ConsolePartSprite.PAINT, i == pos ? 0xFFFFE2A8 : C_POINTER, false, false);
                    }
                }
                m.push();
                m.translate(t(cx), t(cy), t(1));
                m.rotZ(selectorAngle(pos, n));
                bx(m, -1, -3, 0, 1, 3, 2, ConsolePartSprite.BAKELITE, 0xFF8E8A80, false, false);
                if (detail >= 1) bx(m, -0.5, 0.5, 2, 0.5, 2.5, 2.25, ConsolePartSprite.PAINT, C_POINTER, false, false);
                m.pop();
                break;
            }
            case "key_switch": {
                prism(m, cx, cy, 0, 2, 2, 8, ConsolePartSprite.CHROME, WHITE, false);
                m.push();
                m.translate(t(cx), t(cy), t(2));
                m.rotZ(keyAngle(s.getByte("Pos")));
                if (detail >= 1) bx(m, -0.5, -1, 0, 0.5, 1, 1, ConsolePartSprite.PAINT, C_BRASS, false, false);
                bx(m, -0.5, -2, detail >= 1 ? 1 : 0, 0.5, 2, 4, ConsolePartSprite.PAINT, C_BRASS, false, false);
                m.pop();
                break;
            }
            case "annunciator": {
                boolean lit = s.getBoolean("On") && powered;
                int tint = annunColour(s.getByte("Color"), lit);
                if (detail >= 1) frameT(m, 0, 0, W, H, 1, 2, ConsolePartSprite.HOUSING);
                else bx(m, 0, 0, 0, W, H, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                flatT(m, 1, 1, W - 1, H - 1, 1.01, ConsolePartSprite.ANNUN, tint, lit);
                if (detail >= 2) label(m, s.getString("Text"), 1.25, 1.25, W - 1.25, H - 1.25, 1.03, 0.5, 2, lit ? 0xFF2A1A08 : 0xFF6A6A60, false);
                break;
            }
            case "buzzer": {
                bx(m, cx - 3, cy - 3, 0, cx + 3, cy + 3, 2, ConsolePartSprite.HOUSING, WHITE, false, false);
                if (detail >= 1) {
                    for (int i = 0; i < 2; i++) flatT(m, cx - 2, cy - 2 + i * 2, cx + 2, cy - 1 + i * 2, 2.01, ConsolePartSprite.PAINT, 0xFF141414, false);
                }
                if (detail >= 2 && s.getBoolean("On") && powered) bx(m, cx + 1, cy + 1, 2, cx + 2, cy + 2, 2.5, ConsolePartSprite.PAINT, 0xFFF0503E, true, false);
                break;
            }
            case "joystick": {
                bx(m, 2, 2, 0, W - 2, H - 2, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                prism(m, cx, cy, 1, 3, 3, seg, ConsolePartSprite.RUBBER, WHITE, false);
                m.push();
                m.translate(t(cx), t(cy), t(3));
                float[] tilt = stickTilt(s.getFloat("X"), s.getFloat("Y"));
                m.rotY(tilt[0]);
                m.rotX(tilt[1]);
                bx(m, -0.5, -0.5, 0, 0.5, 0.5, 7, ConsolePartSprite.CHROME, WHITE, false, false);
                bx(m, -1, -1, 7, 1, 1, 11, ConsolePartSprite.BAKELITE, 0xFF8E8A80, false, false);
                if (detail >= 1) bx(m, -0.5, 0, 11, 0.5, 1, 11.5, ConsolePartSprite.PAINT, 0xFFC4392C, false, false);
                m.pop();
                break;
            }
            case "slider": {
                float val = s.getFloat("Val");
                bx(m, cx - 2, 1, 0, cx + 2, H - 1, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                flatT(m, cx - 0.5, 2, cx + 0.5, H - 2, 1.01, ConsolePartSprite.PAINT, 0xFF141414, false);
                if (detail >= 2) {
                    for (int i = 0; i <= 4; i++) {
                        double ty = Math.round(sliderY(i / 4f, h) / TEXEL - 0.5);
                        bx(m, cx + 2, ty, 0, cx + 3, ty + 1, 0.5, ConsolePartSprite.PAINT, C_POINTER, false, false);
                    }
                }
                double ky = sliderY(val, h) / TEXEL;
                bx(m, cx - 3, ky - 1, 1, cx + 3, ky + 1, 4, ConsolePartSprite.BAKELITE, 0xFF8E8A80, false, false);
                if (detail >= 1) bx(m, cx - 3, ky - 0.25, 4, cx + 3, ky + 0.25, 4.25, ConsolePartSprite.PAINT, C_POINTER, false, false);
                break;
            }
            case "lamp_row": {
                int bits = s.getByte("Bits") & 0x0F, colour = s.getByte("Color");
                bx(m, 0, cy - 3, 0, W, cy + 3, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                for (int i = 0; i < 4; i++) {
                    boolean lit = (bits & (1 << i)) != 0 && powered;
                    double lx = 1 + i * 4;
                    if (detail >= 1) bx(m, lx, cy - 1, 1, lx + 2, cy + 1, 2, ConsolePartSprite.LENS, rowColour(colour, lit), lit, false);
                    else flatT(m, lx, cy - 1, lx + 2, cy + 1, 1.01, ConsolePartSprite.LENS, rowColour(colour, lit), lit);
                }
                break;
            }
            case "iff_panel": {
                // FC-3 敌我识别器：灰绿框 + 4 个拨轮（码）+ 黑询问钮 + 友方绿 / 无应答琥珀两灯
                if (detail >= 1) frameT(m, 0, 0, W, H, 1, 2, ConsolePartSprite.HOUSING);
                else bx(m, 0, 0, 0, W, H, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                flatT(m, 1, 1, W - 1, H - 1, 1.01, ConsolePartSprite.BAKELITE, WHITE, false);
                int code = Math.max(0, Math.min(9999, Math.round(s.getFloat("Code"))));
                String digits = String.format(java.util.Locale.ROOT, "%04d", code);
                for (int i = 0; i < 4; i++) {
                    double x = iffWheelX(i);
                    bx(m, x, 2, 1, x + 2, 6, 1.75, ConsolePartSprite.WHEEL, 0xFFBDB8AA, false, false);
                    if (detail >= 2) text(m, digits.substring(i, i + 1), x + 0.4, 2.9, 1.76, 0.4, 1.6, 0xFF1A1A18, false);
                }
                boolean down = s.getBoolean("Down");
                bx(m, 11.5, 2, 1, 13.5, 4.5, down ? 1.5 : 2.5, ConsolePartSprite.BUTTON_BLACK, WHITE, false, false);
                boolean fr = s.getBoolean("Friend") && powered, un = s.getBoolean("Unknown") && powered;
                bx(m, 14, 4.5, 1, 15, 6, 2, ConsolePartSprite.LENS, fr ? 0xFF3FCF5A : dimmed(0xFF3FCF5A, 0.35f), fr, false);
                bx(m, 14, 2, 1, 15, 3.5, 2, ConsolePartSprite.LENS, un ? 0xFFFFAA30 : dimmed(0xFFFFAA30, 0.35f), un, false);
                break;
            }
            case "ant_panel": {
                // FC-4 天线部件：选择钮（候选碟）+ 名牌窗（呼号 / 结果）+ SHR 白 / EXC 红 / CLR 黑三钮 + BOUND 绿 / REMOTE 琥珀两灯
                if (detail >= 1) frameT(m, 0, 0, W, H, 1, 2, ConsolePartSprite.HOUSING);
                else bx(m, 0, 0, 0, W, H, 1, ConsolePartSprite.HOUSING, WHITE, false, false);
                flatT(m, 1, 1, W - 1, H - 1, 1.01, ConsolePartSprite.BAKELITE, WHITE, false);
                int n = Math.max(1, s.getByte("Count")), pos = s.getByte("Pos");
                prism(m, 2, 4, 1, 1.5, 1.5, 8, ConsolePartSprite.CHROME, WHITE, false);
                m.push();
                m.translate(t(2), t(4), t(1.5));
                m.rotZ(selectorAngle(Math.min(pos, Math.max(1, n) - 1), Math.max(2, n)));
                bx(m, -0.5, -1.5, 0, 0.5, 1.5, 1, ConsolePartSprite.BAKELITE, 0xFF8E8A80, false, false);
                if (detail >= 1) bx(m, -0.5, 0.5, 1, 0.5, 1.5, 1.5, ConsolePartSprite.PAINT, C_POINTER, false, false);
                m.pop();
                // 名牌窗：结果码优先，否则所选碟呼号；没有候选显示 ----
                bx(m, ANT_WIN_X0, 4.5, 1, ANT_WIN_X1, 7, 1.5, ConsolePartSprite.DIGITS_WINDOW, WHITE, false, false);
                if (detail >= 2) {
                    String msg = com.yourname.radaraddon.console.ConsoleAntMsg.text(s.getByte("Msg"));
                    String name = s.getString("Name");
                    String shown = !msg.isEmpty() ? msg : name.isEmpty() ? "----" : name;
                    if (shown.length() > 6) shown = shown.substring(0, 6);
                    text(m, shown.toUpperCase(java.util.Locale.ROOT), ANT_WIN_X0 + 0.5, 5, 1.51, 0.25, 1.15,
                            powered ? 0xFFFFA826 : 0xFF4A3A1C, powered);
                }
                int btn = s.getByte("Btn");
                ConsolePartSprite[] caps = {ConsolePartSprite.PAINT, ConsolePartSprite.BUTTON_RED, ConsolePartSprite.BUTTON_BLACK};
                int[] tint = {0xFFE8E4D8, WHITE, WHITE};
                for (int i = 0; i < 3; i++) {
                    double x = antButtonX(i);
                    boolean down = btn == i + 1;
                    bx(m, x, 1.5, 1, x + 2, 3.5, down ? 1.5 : 2.25, caps[i], tint[i], false, false);
                }
                boolean bound = !s.getString("Bound").isEmpty() && powered, remote = s.getBoolean("Remote") && powered;
                bx(m, 13, 4.5, 1, 15, 6.5, 2, ConsolePartSprite.LENS, bound ? 0xFF3FCF5A : dimmed(0xFF3FCF5A, 0.35f), bound, false);
                bx(m, 13, 1.5, 1, 15, 3.5, 2, ConsolePartSprite.LENS, remote ? 0xFFFFAA30 : dimmed(0xFFFFAA30, 0.35f), remote, false);
                break;
            }
            default:
                bx(m, 1, 1, 0, W - 1, H - 1, 1, ConsolePartSprite.BAKELITE, WHITE, false, false);
        }
        m.dim = dimWas;
    }

    /** 天线部件名牌窗横向范围（texel） */
    static final double ANT_WIN_X0 = 4.5, ANT_WIN_X1 = 12;

    /** 天线部件第 i 个按钮（0 SHR / 1 EXC / 2 CLR）左沿（texel）；点击换算与网格共用。 */
    public static double antButtonX(int i) {
        return 4.5 + i * 2.5;
    }

    /**
     * 点在天线部件上的 texel（x 向右、y 向上，16×8）→ 0 = 选择钮，1..3 = SHR / EXC / CLR，−1 = 其他。
     */
    public static int antHit(double tx, double ty) {
        if (tx < 4.0) return 0;
        if (ty < 4.0) for (int i = 0; i < 3; i++) if (tx >= antButtonX(i) - 0.25 && tx < antButtonX(i) + 2.25) return i + 1;
        return -1;
    }

    /** 敌我识别器第 i 个拨轮（0 = 千位）的左沿（texel）；点击换算与网格共用。 */
    public static double iffWheelX(int i) {
        return 1.5 + i * 2.5;
    }

    /** 点在敌我识别器上的横向 texel → 拨轮序号 0..3；按钮区 → 4；其余 → −1。 */
    public static int iffHit(double tx) {
        for (int i = 0; i < 4; i++) if (tx >= iffWheelX(i) - 0.25 && tx < iffWheelX(i) + 2.25) return i;
        if (tx >= 11.25 && tx < 13.75) return 4;
        return -1;
    }

    /** 码 {@code code} 的第 i 位（千位起）加 d（环绕 0..9）。 */
    public static int iffBump(int code, int i, int d) {
        int c = Math.max(0, Math.min(9999, code));
        int pow = (int) Math.pow(10, 3 - i);
        int digit = (c / pow) % 10;
        int nd = Math.floorMod(digit + d, 10);
        return c + (nd - digit) * pow;
    }

    /** 方框（texel 坐标）：四条方体围成，内孔 = 外框缩进 b。 */
    static void frameT(ConsoleMesh m, double x0, double y0, double x1, double y1, double b, double z, ConsolePartSprite sp) {
        bx(m, x0, y0, 0, x1, y0 + b, z, sp, WHITE, false, false);
        bx(m, x0, y1 - b, 0, x1, y1, z, sp, WHITE, false, false);
        bx(m, x0, y0 + b, 0, x0 + b, y1 - b, z, sp, WHITE, false, false);
        bx(m, x1 - b, y0 + b, 0, x1, y1 - b, z, sp, WHITE, false, false);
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

    static String formatDigits(float val, int fmt) {
        if (!Float.isFinite(val)) return "----";
        String s = fmt <= 0 ? String.valueOf(Math.round(val)) : String.format(java.util.Locale.ROOT, fmt == 1 ? "%.1f" : "%.2f", val);
        return s.length() > 6 ? s.substring(0, 6) : s;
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
