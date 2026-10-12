package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.client.PeriscopeClientController;
import com.yourname.radaraddon.client.PeriscopeRangeHelper;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 墙屏 OPT HUD。实景由 GPU feed；本类画叠层读数 + 视效 + 数据链标。
 */
public final class PeriscopeLivePainter {

    @Nullable private static BlockPos lastSearchSrc;
    @Nullable private static BlockPos lastTrackingSrc;
    @Nullable private static BlockPos lastSonarSrc;

    private PeriscopeLivePainter() {}

    public static void setOverlaySources(@Nullable BlockPos search, @Nullable BlockPos tracking) {
        setOverlaySources(search, tracking, null);
    }

    public static void setOverlaySources(@Nullable BlockPos search, @Nullable BlockPos tracking,
                                         @Nullable BlockPos sonar) {
        lastSearchSrc = search;
        lastTrackingSrc = tracking;
        lastSonarSrc = sonar;
    }

    public static void paint(PixelCanvas c, @Nullable BlockPos periPos) {
        paint(c, periPos, null);
    }

    public static void paint(PixelCanvas c, @Nullable BlockPos periPos, @Nullable BlockPos display) {
        PpiText.begin(c);
        if (c == null) return;
        if (periPos == null) {
            c.clear(0xFF040810);
            PpiText.draw(c, "NO PERISCOPE", 8, c.size / 2 - 4, 0xFFFF6644);
            return;
        }

        if (!OptClientSettings.frozen(display)) {
            PeriscopeFeedCapture.request(periPos);
        }

        int contentW = Math.max(8, (int) (c.size * PpiModeButtons.STRIP_U0));
        PeriscopeViewPose pose = PeriscopePoseHelper.resolve(Minecraft.getInstance().level, periPos);
        boolean live = PeriscopeFeedCapture.hasGpuFeed(periPos)
                && OptClientSettings.quality() != OptClientSettings.Quality.OFF;

        if (live) {
            c.fill(0, 0, contentW, c.size, 0x1006080C);
        } else {
            paintInstrument(c, contentW, pose);
        }

        OptWallFx.paintAll(c, contentW, pose, periPos, lastSearchSrc, lastTrackingSrc, display, lastSonarSrc);

        paintCompass(c, contentW, pose);
        paintRangeHud(c, contentW, periPos, pose);
        paintOperator(c, contentW, periPos, pose);

        int border = live ? 0xFF88FFCC : 0xFF66AA88;
        if (OptClientSettings.frozen(display)) border = 0xFFFFAA44;
        c.hLine(0, contentW - 1, 0, border);
        c.hLine(0, contentW - 1, c.size - 1, border);
        c.vLine(0, 0, c.size - 1, border);
        c.vLine(contentW - 1, 0, c.size - 1, border);

        int cx = contentW / 2;
        int cy = c.size / 2;
        c.hLine(cx - 10, cx + 10, cy, 0xCCFFFFFF);
        c.vLine(cx, cy - 7, cy + 7, 0xCCFFFFFF);

        PpiText.drawTiny(c, PeriscopeFeedCapture.statusLabel(periPos, display), 4, 4,
                live ? 0xFFB8FFE0 : 0xFFFFEE88);
        if (pose != null) {
            float brg = pose.yaw % 360f;
            if (brg < 0) brg += 360f;
            PpiText.drawTiny(c, String.format("BRG %03.0f", brg), 4, 12, 0xFF88CCAA);
            PpiText.drawTiny(c, String.format("PIT %+.0f", pose.pitch), 4, 20, 0xFF88CCAA);
            PpiText.drawTiny(c, String.format("MAST %.0f", pose.mast), 4, 28, 0xFF88CCAA);
            if (pose.fromOperator || PeriscopeFeedCapture.isMirroringPeri(periPos)) {
                PpiText.drawTiny(c, "OP ON", 4, 36, 0xFFFFAA44);
            } else {
                PpiText.drawTiny(c, "RMB·LCK", 4, 36, 0xFF6A8878);
            }
        }
        PpiText.drawTiny(c, PeriscopeFeedCapture.statusDetail(periPos, display), 4, c.size - 12,
                live ? 0xFF6A8878 : 0xFFFFAA66);
    }

    private static void paintOperator(PixelCanvas c, int contentW, BlockPos periPos,
                                      @Nullable PeriscopeViewPose pose) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        String name = PeriscopeClientController.resolveOperatorName(periPos);
        if (name == null || name.isEmpty()) return;
        boolean remote = PeriscopeClientController.isRemoteOperator(periPos);
        int col = remote ? 0xFFFFAA44 : 0xFFB8FFE0;
        String label = (remote ? "OP " : "YOU ") + (name.length() > 10 ? name.substring(0, 10) : name);
        int tw = label.length() * 4;
        PpiText.drawTiny(c, label, Math.max(4, contentW - tw - 6), 12, col);
        if (remote) {
            PpiText.drawTiny(c, "NO STEAL", Math.max(4, contentW - 34), 20, 0xFFFF6644);
        }
    }

    private static void paintCompass(PixelCanvas c, int contentW, @Nullable PeriscopeViewPose pose) {
        if (pose == null) return;
        float brg = pose.yaw % 360f;
        if (brg < 0) brg += 360f;
        int y0 = 2;
        int x0 = contentW / 4;
        int x1 = contentW * 3 / 4;
        c.fill(x0, y0, x1, y0 + 9, 0xCC081018);
        int mid = (x0 + x1) / 2;
        c.vLine(mid, y0, y0 + 8, 0xFFE8FFE0);
        for (int i = -3; i <= 3; i++) {
            if (i == 0) continue;
            float a = brg + i * 15f;
            while (a < 0) a += 360f;
            while (a >= 360f) a -= 360f;
            int x = mid + i * ((x1 - x0) / 8);
            if (x <= x0 + 2 || x >= x1 - 2) continue;
            c.vLine(x, y0 + 3, y0 + 7, 0xA0AACC88);
            if (i == -2 || i == 2) {
                PpiText.drawTiny(c, String.format("%03.0f", a), x - 6, y0 + 1, 0xFF88AA88);
            }
        }
        PpiText.drawTiny(c, String.format("%03.0f", brg), mid - 6, y0 + 1, 0xFFE8FFE0);
    }

    private static void paintRangeHud(PixelCanvas c, int contentW, BlockPos periPos,
                                     @Nullable PeriscopeViewPose pose) {
        if (pose == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        String rng;
        String tgt = null;
        if (PeriscopeClientController.isActive
                && periPos.equals(PeriscopeClientController.activePeriscopePos)) {
            rng = PeriscopeClientController.getRangeLabel();
        } else {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, periPos);
            Vec3 look = PeriscopeRangeHelper.lookVector(pose.yaw, pose.pitch);
            PeriscopeRangeHelper.Result r = PeriscopeRangeHelper.measure(
                    mc.level, mc.player, pose.tip, look, ship);
            rng = r.label;
            tgt = r.targetName;
        }

        int bx = 4;
        int by = c.size - 22;
        c.fill(bx, by, Math.min(contentW - 4, bx + 90), by + 9, 0xCC081018);
        PpiText.drawTiny(c, "RNG " + rng, bx + 2, by + 2, 0xFFB8FFE0);
        if (tgt != null && !tgt.isEmpty()) {
            String shortName = tgt.length() > 10 ? tgt.substring(0, 10) : tgt;
            PpiText.drawTiny(c, shortName, bx + 2, by - 8, 0xFFFFCC66);
        }
    }

    private static void paintInstrument(PixelCanvas c, int contentW, @Nullable PeriscopeViewPose pose) {
        float pitch = pose != null ? pose.pitch : 0f;
        float yaw = pose != null ? pose.yaw : 0f;
        int horizon = Mth.clamp(c.size / 2 + (int) (pitch * 1.8f), c.size / 8, c.size * 7 / 8);

        for (int y = 0; y < c.size; y++) {
            int col;
            if (y < horizon) {
                float t = (float) y / Math.max(1, horizon);
                col = lerpRgb(0xFF152840, 0xFF4A88B8, t);
            } else {
                float t = (float) (y - horizon) / Math.max(1, c.size - horizon);
                col = lerpRgb(0xFF0A2838, 0xFF051018, t);
            }
            int yawOff = (int) (yaw * 0.55f);
            for (int x = 0; x < contentW; x++) {
                int stripe = ((x + yawOff) / 16) & 1;
                c.set(x, y, stripe == 0 ? col : shade(col, 0.90f));
            }
        }

        int cx = contentW / 2;
        for (int i = -4; i <= 4; i++) {
            int x = cx + i * (contentW / 10);
            if (x < 2 || x >= contentW - 2) continue;
            c.vLine(x, horizon - (i == 0 ? 6 : 3), horizon + (i == 0 ? 6 : 3), 0x66FFFFFF);
        }
    }

    private static int lerpRgb(int a, int b, float t) {
        t = Mth.clamp(t, 0f, 1f);
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * t);
        int g = (int) (ag + (bg - ag) * t);
        int bl = (int) (ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static int shade(int rgb, float mul) {
        int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) * mul));
        int g = Math.min(255, (int) (((rgb >> 8) & 0xFF) * mul));
        int b = Math.min(255, (int) ((rgb & 0xFF) * mul));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
