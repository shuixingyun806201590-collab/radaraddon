package com.yourname.radaraddon.client.bombsight;

import com.yourname.radaraddon.bombsight.NordenSightState;
import com.yourname.radaraddon.bombsight.net.NordenSolutionPacket;
import com.yourname.radaraddon.firecontrol.norden.NordenSync;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * NB-1 bombsight HUD, 2D only (no world rendering). Stabilised cross with 1° marks on the vertical wire, the impact point "if
 * released now" projected into the view (it walks up the vertical wire to the cross: when it reaches the target the bomb goes),
 * ALT / airspeed / ground speed / drift / climb on the left, fall time / drop angle / sight angle / time to release / tick
 * quantisation on the right, PDI needle at the bottom, status line on top. Top-level class.
 */
@OnlyIn(Dist.CLIENT)
public final class NordenSightHud {
    private static final int GREEN = 0xFF7CFF8A, DIM = 0x9970D080, AMBER = 0xFFFFC040, RED = 0xFFFF5050, WHITE = 0xFFE8E8E8, SHADE = 0x88000000;

    private NordenSightHud() {}

    static void draw(GuiGraphics g, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        // vignette: the scope's round field
        g.fill(0, 0, w, 14, SHADE);
        g.fill(0, h - 30, w, h, SHADE);
        double vfov = Math.toRadians(mc.options.fov().get() * NordenSightClient.fovMul());
        double pxPerRad = (h / 2.0) / Math.tan(vfov / 2);
        // cross
        g.fill(cx - 120, cy, cx - 4, cy + 1, GREEN);
        g.fill(cx + 4, cy, cx + 120, cy + 1, GREEN);
        g.fill(cx, cy - 90, cx + 1, cy - 4, GREEN);
        g.fill(cx, cy + 4, cx + 1, cy + 90, GREEN);
        for (int d = -5; d <= 5; d++) {
            if (d == 0) continue;
            int y = cy + (int) Math.round(Math.tan(Math.toRadians(d)) * pxPerRad);
            if (Math.abs(y - cy) > 90) continue;
            int len = d % 5 == 0 ? 6 : 3;
            g.fill(cx - len, y, cx + len + 1, y + 1, DIM);
        }
        NordenSolutionPacket s = NordenSightClient.solution;
        boolean synced = NordenSightClient.synced;
        // impact point if released now
        if (s != null && (s.flags & NordenSolutionPacket.HAS_SOLUTION) != 0) {
            int[] p = project(new Vec3(s.ix, s.iy, s.iz), pxPerRad, cx, cy);
            if (p != null) {
                int col = s.status == NordenSightState.RELEASE ? RED : AMBER;
                g.fill(p[0] - 3, p[1], p[0] + 4, p[1] + 1, col);
                g.fill(p[0], p[1] - 3, p[0] + 1, p[1] + 4, col);
                g.drawString(font, "落点", p[0] + 5, p[1] - 4, col, false);
            }
        }
        // left block
        double hgt = synced ? NordenSightClient.height() : Double.NaN;
        double vx = s != null ? s.vx : 0, vy = s != null ? s.vy : 0, vz = s != null ? s.vz : 0;
        double air = Math.sqrt(vx * vx + vy * vy + vz * vz) * 20;
        NordenSync sync = NordenSightClient.SYNC;
        boolean useSync = sync.solved();
        double gvx = useSync ? sync.groundVx() : vx, gvz = useSync ? sync.groundVz() : vz;
        double gs = Math.hypot(gvx, gvz) * 20;
        double drift = s != null && gs > 1 ? NordenSync.driftDeg(gvx, gvz, s.headingYaw) : 0;
        int x0 = 8, y0 = 22, lh = 11;
        text(g, font, x0, y0, String.format(Locale.ROOT, "高度 %s", Double.isFinite(hgt) ? String.format(Locale.ROOT, "%.0f", hgt) : "---"), WHITE);
        text(g, font, x0, y0 + lh, String.format(Locale.ROOT, "空速 %.0f", air), WHITE);
        text(g, font, x0, y0 + 2 * lh, String.format(Locale.ROOT, "地速 %.0f %s", gs, useSync ? "同步" : "实测"), WHITE);
        text(g, font, x0, y0 + 3 * lh, String.format(Locale.ROOT, "偏流 %+.1f°", drift), WHITE);
        text(g, font, x0, y0 + 4 * lh, String.format(Locale.ROOT, "升降 %+.1f", (useSync ? sync.climb() : vy) * 20), WHITE);
        if (useSync) text(g, font, x0, y0 + 5 * lh, String.format(Locale.ROOT, "跟踪散布 %.1f", sync.residual()), sync.residual() < 2 ? DIM : AMBER);
        // right block
        int x1 = w - 128;
        if (s != null) {
            double tof = s.fallTicks / 20.0;
            double drop = Double.NaN, sightAng = NordenSightClient.framePitch;
            if ((s.flags & NordenSolutionPacket.HAS_SOLUTION) != 0) {
                Vec3 l = NordenSightClient.frameLens;
                drop = Math.toDegrees(Math.atan2(l.y - s.iy, Math.hypot(s.ix - l.x, s.iz - l.z)));
            }
            text(g, font, x1, y0, String.format(Locale.ROOT, "下落 %.1f s", tof), WHITE);
            text(g, font, x1, y0 + lh, Double.isFinite(drop) ? String.format(Locale.ROOT, "投弹角 %.1f°", drop) : "投弹角 ---", WHITE);
            text(g, font, x1, y0 + 2 * lh, String.format(Locale.ROOT, "视线角 %.1f°", sightAng), WHITE);
            boolean timed = synced && s.step > 1e-4 && s.status != NordenSightState.NO_SOLUTION;
            text(g, font, x1, y0 + 3 * lh, timed ? String.format(Locale.ROOT, "到点 %.1f s", Math.max(0, s.ttg) / 20.0) : "到点 ---",
                    timed && s.ttg < 60 ? AMBER : WHITE);
            text(g, font, x1, y0 + 4 * lh, String.format(Locale.ROOT, "量化 ±%.1f 格", s.step / 2), s.step > 6 ? AMBER : DIM);
            text(g, font, x1, y0 + 5 * lh, String.format(Locale.ROOT, "连投 %d×%dt", s.stickCount, s.stickInterval), WHITE);
            // PDI: + = target right of track -> steer right
            int by = h - 22, half = 80;
            g.fill(cx - half, by, cx + half, by + 1, DIM);
            g.fill(cx, by - 4, cx + 1, by + 5, DIM);
            if (timed) {
                int nx = cx + (int) Math.max(-half, Math.min(half, s.crossErr * 4));
                g.fill(nx - 1, by - 6, nx + 2, by + 7, Math.abs(s.crossErr) < 1.5 ? GREEN : AMBER);
                String cue = Math.abs(s.crossErr) < 1.5 ? "航向好" : (s.crossErr > 0 ? String.format(Locale.ROOT, "右 %.0f 格", s.crossErr)
                        : String.format(Locale.ROOT, "左 %.0f 格", -s.crossErr));
                g.drawCenteredString(font, cue, cx, by - 16, WHITE);
            }
            boolean armed = (s.flags & NordenSolutionPacket.ARMED) != 0;
            String top = String.format(Locale.ROOT, "%s  %s  %s  %s ×%d", NordenSightState.word(s.status), armed ? "解保" : "保险",
                    NordenSightClient.hardcore ? "硬核" : "辅助", s.bombLabel, s.bombs);
            int col = s.status == NordenSightState.RELEASE ? RED : armed ? AMBER : GREEN;
            g.drawCenteredString(font, top, cx, 3, col);
            if ((s.flags & NordenSolutionPacket.GUIDED_WARN) != 0)
                g.drawCenteredString(font, "制导弹按自由落体投：挂架设了目标会自行改道", cx, h - 10, AMBER);
        } else {
            g.drawCenteredString(font, "诺顿瞄准器：等待解算…", cx, 3, GREEN);
        }
        if (NordenSightClient.flashTicks > 0 && NordenSightClient.flash != null)
            g.drawCenteredString(font, NordenSightClient.flash, cx, cy + 100, WHITE);
        g.drawString(font, "左键同步 R解除 G待投 空格手投 []枚数 ;'间隔 M模式 滚轮变倍 右键退出", 8, h - 10 - (s != null
                && (s.flags & NordenSolutionPacket.GUIDED_WARN) != 0 ? 10 : 0), DIM, false);
        g.drawString(font, String.format(Locale.ROOT, "×%d", (int) (1 / NordenSightClient.ZOOM[NordenSightClient.zoom])), cx + 124, cy - 4, DIM, false);
    }

    private static void text(GuiGraphics g, Font f, int x, int y, String s, int col) { g.drawString(f, s, x, y, col, false); }

    /** World point to screen through this frame's camera pose; null behind the lens. */
    @Nullable
    private static int[] project(Vec3 world, double pxPerRad, int cx, int cy) {
        Vec3 d = world.subtract(NordenSightClient.frameLens);
        float yaw = NordenSightClient.frameYaw, pitch = NordenSightClient.framePitch;
        Vec3 f = NordenSightClient.dirOf(yaw, pitch);
        double yr = Math.toRadians(yaw);
        Vec3 r = new Vec3(-Math.cos(yr), 0, -Math.sin(yr));
        Vec3 u = r.cross(f);
        double z = d.dot(f);
        if (z < 0.5) return null;
        return new int[]{cx + (int) Math.round(d.dot(r) / z * pxPerRad), cy - (int) Math.round(d.dot(u) / z * pxPerRad)};
    }
}
