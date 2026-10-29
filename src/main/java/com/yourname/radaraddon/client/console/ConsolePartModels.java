package com.yourname.radaraddon.client.console;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.console.ConsolePartType;
import net.minecraft.nbt.CompoundTag;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 部件<b>占位小模型</b>（美术 A1 分支 {@code art/pl008-console-a1} 合入后替换为 JSON 模型）。
 * 坐标系：部件左下角为原点，x 向右、y 向上、z 为面法线朝外；单位 = 1 格（1/4 方块）。全部用纯色方体拼，
 * 一次 {@code VertexConsumer} 批画，无 draw call 切换。{@code detail}：0 远（只画底座），1 中，2 近（含指针/文字块）。
 * 未通电（面板无核心）→ 整体压暗 55%。
 */
public final class ConsolePartModels {

    private static final int C_BASE = 0xFF2A2C28;     // 黑胶木
    private static final int C_CHROME = 0xFFAEB4B5;
    private static final int C_WHITE = 0xFFE8E4D0;
    private static final int C_RED = 0xFFC4392C;
    private static final int C_GREEN = 0xFF3FCF5A;
    private static final int C_AMBER = 0xFFFFAA30;
    private static final int C_DARK_RED = 0xFF4A120E;
    private static final int C_DARK_GREEN = 0xFF1E3420;
    private static final int C_DARK_AMBER = 0xFF3A2A10;
    private static final int C_DIAL = 0xFFE6DFC8;
    private static final int C_NEEDLE = 0xFFB0281E;
    private static final int C_CRT_OFF = 0xFF0E0B07;
    private static final int C_CRT_FRAME = 0xFF1C1D1B;
    private static final int C_LABEL = 0xFF1B1E1B;
    private static final int C_LABEL_TXT = 0xFFA9B0A3;
    private static final int C_TERMINAL = 0xFF0A0A0A;
    /** 端子座圈 = 信号色（{@link com.yourname.radaraddon.console.ConsoleSignal}，A1 方案 A+；V 用琥珀环色） */
    private static int signalColour(int code) {
        com.yourname.radaraddon.console.ConsoleSignal s = com.yourname.radaraddon.console.ConsoleSignal.byCode(code);
        if (s == null) return C_CHROME;
        return s.ring != 0 ? s.ring : s.body;
    }

    private ConsolePartModels() {}

    /**
     * @param pose    已变换到部件左下角、单位 = 1 格的 PoseStack
     * @param powered 面板是否有核心
     */
    public static void draw(ConsolePart part, PoseStack pose, VertexConsumer vc, float u, float v,
                            int light, int overlay, int detail, boolean powered, float partialTick) {
        ConsolePartType t = part.type;
        CompoundTag s = part.state;
        float w = part.w, h = part.h;
        float dim = powered ? 1f : 0.45f;
        switch (t.id) {
            case "button": {
                boolean down = s.getBoolean("Down");
                box(pose, vc, u, v, light, overlay, 0.12f, 0.12f, 0, 0.76f, 0.76f, 0.08f, C_BASE, dim);
                box(pose, vc, u, v, light, overlay, 0.3f, 0.3f, 0.08f, 0.4f, 0.4f, down ? 0.1f : 0.2f, C_RED, down ? dim * 0.8f : dim);
                break;
            }
            case "toggle2": case "toggle3": {
                int p = s.getByte("Pos");
                box(pose, vc, u, v, light, overlay, 0.25f, 0.25f, 0, 0.5f, 0.5f, 0.1f, C_BASE, dim);
                if (detail >= 1) {
                    pose.pushPose();
                    pose.translate(0.5, 0.5, 0.1);
                    float tilt = "toggle2".equals(t.id) ? (p != 0 ? -30f : 30f) : -30f * p;
                    pose.mulPose(Axis.XP.rotationDegrees(tilt));
                    box(pose, vc, u, v, light, overlay, -0.08f, -0.08f, 0, 0.16f, 0.16f, 0.5f, C_CHROME, dim);
                    box(pose, vc, u, v, light, overlay, -0.12f, -0.12f, 0.5f, 0.24f, 0.24f, 0.12f, C_CHROME, dim);
                    pose.popPose();
                }
                break;
            }
            case "knob": {
                float val = s.getFloat("Val");
                box(pose, vc, u, v, light, overlay, 0.1f, 0.1f, 0, 0.8f, 0.8f, 0.08f, C_CHROME, dim);
                pose.pushPose();
                pose.translate(0.5, 0.5, 0.08);
                pose.mulPose(Axis.ZP.rotationDegrees(135f - 270f * val));
                box(pose, vc, u, v, light, overlay, -0.3f, -0.3f, 0, 0.6f, 0.6f, 0.3f, C_BASE, dim);
                if (detail >= 1) box(pose, vc, u, v, light, overlay, -0.04f, 0.05f, 0.3f, 0.08f, 0.25f, 0.03f, C_WHITE, dim);
                pose.popPose();
                break;
            }
            case "wheel": {
                float ang = s.getFloat("Ang");
                box(pose, vc, u, v, light, overlay, w * 0.5f - 0.2f, h * 0.5f - 0.2f, 0, 0.4f, 0.4f, 0.3f, C_CHROME, dim);
                pose.pushPose();
                pose.translate(w * 0.5, h * 0.5, 0.3);
                pose.mulPose(Axis.ZP.rotationDegrees(-ang));
                float r = Math.min(w, h) * 0.5f - 0.1f;
                // 轮圈：8 段方体近似
                for (int i = 0; i < 8; i++) {
                    pose.pushPose();
                    pose.mulPose(Axis.ZP.rotationDegrees(45f * i));
                    box(pose, vc, u, v, light, overlay, -0.4f, r - 0.12f, 0, 0.8f, 0.14f, 0.3f, C_BASE, dim);
                    pose.popPose();
                }
                if (detail >= 1) {
                    for (int i = 0; i < 3; i++) {
                        pose.pushPose();
                        pose.mulPose(Axis.ZP.rotationDegrees(120f * i));
                        box(pose, vc, u, v, light, overlay, -0.05f, 0, 0.05f, 0.1f, r - 0.1f, 0.14f, C_CHROME, dim);
                        pose.popPose();
                    }
                    box(pose, vc, u, v, light, overlay, -0.1f, r - 0.35f, 0.3f, 0.2f, 0.2f, 0.35f, C_BASE, dim); // 摇柄
                }
                pose.popPose();
                break;
            }
            case "lamp": {
                boolean on = s.getBoolean("On");
                int color = s.getByte("Color");
                int lit = color == 0 ? C_RED : color == 1 ? C_GREEN : C_AMBER;
                int off = color == 0 ? C_DARK_RED : color == 1 ? C_DARK_GREEN : C_DARK_AMBER;
                box(pose, vc, u, v, light, overlay, 0.15f, 0.15f, 0, 0.7f, 0.7f, 0.1f, C_CHROME, dim);
                box(pose, vc, u, v, light, overlay, 0.28f, 0.28f, 0.1f, 0.44f, 0.44f, 0.22f, on ? lit : off,
                        on && powered ? 1f : dim);
                break;
            }
            case "meter": {
                box(pose, vc, u, v, light, overlay, 0.05f, 0.05f, 0, 0.9f, 0.9f, 0.08f, C_BASE, dim);
                box(pose, vc, u, v, light, overlay, 0.12f, 0.12f, 0.08f, 0.76f, 0.76f, 0.03f, C_DIAL, dim);
                if (detail >= 1) {
                    float mn = s.getFloat("Min"), mx = s.getFloat("Max");
                    float f = mx > mn ? (s.getFloat("Val") - mn) / (mx - mn) : 0f;
                    f = Math.max(0f, Math.min(1f, f));
                    pose.pushPose();
                    pose.translate(0.5, 0.25, 0.11);
                    pose.mulPose(Axis.ZP.rotationDegrees(50f - 100f * f));
                    box(pose, vc, u, v, light, overlay, -0.025f, 0, 0, 0.05f, 0.5f, 0.03f, C_NEEDLE, dim);
                    pose.popPose();
                }
                break;
            }
            case "digits": {
                box(pose, vc, u, v, light, overlay, 0.05f, 0.1f, 0, w - 0.1f, 0.8f, 0.08f, C_BASE, dim);
                box(pose, vc, u, v, light, overlay, 0.15f, 0.25f, 0.08f, w - 0.3f, 0.5f, 0.02f, C_CRT_OFF, dim);
                if (detail >= 2) {
                    int fmt = s.getByte("Fmt");
                    String txt = formatDigits(s.getFloat("Val"), fmt);
                    int n = Math.min(txt.length(), 6);
                    float cw = (w - 0.4f) / 6f;
                    for (int i = 0; i < n; i++) {
                        if (txt.charAt(i) == ' ') continue;
                        box(pose, vc, u, v, light, overlay, 0.2f + i * cw, 0.35f, 0.1f, cw * 0.6f, 0.3f, 0.02f, C_AMBER, powered ? 1f : dim);
                    }
                }
                break;
            }
            case "terminal": {
                int sig = s.getByte("Type");
                int ring = signalColour(sig);
                box(pose, vc, u, v, light, overlay, 0.2f, 0.2f, 0, 0.6f, 0.6f, 0.12f, ring, dim);
                box(pose, vc, u, v, light, overlay, 0.35f, 0.35f, 0.12f, 0.3f, 0.3f, 0.1f, C_TERMINAL, dim);
                break;
            }
            case "crt_ppi": case "crt_a": case "crt_b": {
                float bright = s.getFloat("Bright");
                box(pose, vc, u, v, light, overlay, 0.05f, 0.05f, 0, w - 0.1f, h - 0.1f, 0.15f, C_CRT_FRAME, dim);
                // 屏面：D4 的 ConsoleCrtRenderer 接管后这里只画框；现在画暗屏 + 亮度示意
                int screen = blend(C_CRT_OFF, C_AMBER, powered ? bright * 0.25f : 0f);
                box(pose, vc, u, v, light, overlay, 0.2f, 0.2f, 0.15f, w - 0.4f, h - 0.4f, 0.02f, screen, 1f);
                break;
            }
            case "label": {
                box(pose, vc, u, v, light, overlay, 0.05f, 0.3f, 0, 0.9f, 0.4f, 0.04f, C_LABEL, dim);
                if (detail >= 2) {
                    String txt = s.getString("Text");
                    int n = Math.min(txt.length(), 6);
                    for (int i = 0; i < n; i++) {
                        if (txt.charAt(i) == ' ') continue;
                        box(pose, vc, u, v, light, overlay, 0.12f + i * 0.13f, 0.42f, 0.04f, 0.08f, 0.16f, 0.01f, C_LABEL_TXT, dim);
                    }
                }
                break;
            }
            default:
                box(pose, vc, u, v, light, overlay, 0.1f, 0.1f, 0, w - 0.2f, h - 0.2f, 0.1f, C_BASE, dim);
        }
    }

    static String formatDigits(float val, int fmt) {
        if (!Float.isFinite(val)) return "----";
        String s = fmt <= 0 ? String.valueOf(Math.round(val)) : String.format(java.util.Locale.ROOT, fmt == 1 ? "%.1f" : "%.2f", val);
        return s.length() > 6 ? s.substring(0, 6) : s;
    }

    static int blend(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** 轴对齐方体，六面，法线正确（让 BER 光照成立）。 */
    public static void box(PoseStack pose, VertexConsumer vc, float u, float v, int light, int overlay,
                           float x, float y, float z, float w, float h, float d, int argb, float dim) {
        int r = (int) (((argb >> 16) & 255) * dim), g = (int) (((argb >> 8) & 255) * dim), b = (int) ((argb & 255) * dim);
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float x1 = x + w, y1 = y + h, z1 = z + d;
        // +Z (front)
        quad(vc, m, n, u, v, light, overlay, r, g, b, 0, 0, 1, x, y, z1, x1, y, z1, x1, y1, z1, x, y1, z1);
        // -Z (back)
        quad(vc, m, n, u, v, light, overlay, r, g, b, 0, 0, -1, x1, y, z, x, y, z, x, y1, z, x1, y1, z);
        // +X
        quad(vc, m, n, u, v, light, overlay, r, g, b, 1, 0, 0, x1, y, z1, x1, y, z, x1, y1, z, x1, y1, z1);
        // -X
        quad(vc, m, n, u, v, light, overlay, r, g, b, -1, 0, 0, x, y, z, x, y, z1, x, y1, z1, x, y1, z);
        // +Y
        quad(vc, m, n, u, v, light, overlay, r, g, b, 0, 1, 0, x, y1, z1, x1, y1, z1, x1, y1, z, x, y1, z);
        // -Y
        quad(vc, m, n, u, v, light, overlay, r, g, b, 0, -1, 0, x, y, z, x1, y, z, x1, y, z1, x, y, z1);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, float u, float v, int light, int overlay,
                             int r, int g, int b, float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        vert(vc, m, n, u, v, light, overlay, r, g, b, nx, ny, nz, ax, ay, az);
        vert(vc, m, n, u, v, light, overlay, r, g, b, nx, ny, nz, bx, by, bz);
        vert(vc, m, n, u, v, light, overlay, r, g, b, nx, ny, nz, cx, cy, cz);
        vert(vc, m, n, u, v, light, overlay, r, g, b, nx, ny, nz, dx, dy, dz);
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f n, float u, float v, int light, int overlay,
                             int r, int g, int b, float nx, float ny, float nz, float x, float y, float z) {
        vc.vertex(m, x, y, z).color(r, g, b, 255).uv(u, v).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
    }
}
