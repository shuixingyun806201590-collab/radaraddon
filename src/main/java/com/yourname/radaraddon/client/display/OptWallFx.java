package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.client.PeriscopeClientController;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 墙屏 OPT 视效与数据链叠标（画在 HUD 画布上）。
 */
public final class OptWallFx {

    private static final float OPT_HALF_FOV = 38f;

    private OptWallFx() {}

    public static void paintAll(PixelCanvas c, int contentW,
                                @Nullable PeriscopeViewPose pose,
                                @Nullable BlockPos periPos,
                                @Nullable BlockPos searchSrc,
                                @Nullable BlockPos trackingSrc) {
        paintAll(c, contentW, pose, periPos, searchSrc, trackingSrc, null, null);
    }

    public static void paintAll(PixelCanvas c, int contentW,
                                @Nullable PeriscopeViewPose pose,
                                @Nullable BlockPos periPos,
                                @Nullable BlockPos searchSrc,
                                @Nullable BlockPos trackingSrc,
                                @Nullable BlockPos display) {
        paintAll(c, contentW, pose, periPos, searchSrc, trackingSrc, display, null);
    }

    public static void paintAll(PixelCanvas c, int contentW,
                                @Nullable PeriscopeViewPose pose,
                                @Nullable BlockPos periPos,
                                @Nullable BlockPos searchSrc,
                                @Nullable BlockPos trackingSrc,
                                @Nullable BlockPos display,
                                @Nullable BlockPos sonarSrc) {
        if (c == null || contentW <= 0) return;

        paintWaterWash(c, contentW, periPos);
        paintCrt(c, contentW);
        paintDepthInterlock(c, contentW, pose);
        paintHydroFan(c, contentW, pose, sonarSrc);
        if (OptClientSettings.radarOverlay() && pose != null) {
            paintRadarBlips(c, contentW, pose, searchSrc, trackingSrc);
            paintMarkCue(c, contentW, pose);
        }
        paintMarkFlash(c, contentW);
        if (OptClientSettings.frozen(display)) {
            c.fill(contentW / 2 - 22, 14, contentW / 2 + 22, 24, 0xCC220800);
            PpiText.drawTiny(c, "HOLD", contentW / 2 - 8, 16, 0xFFFFAA44);
        }
    }

    /** 声纳水听器方位扇（相对潜望朝向） */
    private static void paintHydroFan(PixelCanvas c, int contentW,
                                      @Nullable PeriscopeViewPose pose,
                                      @Nullable BlockPos sonarSrc) {
        if (pose == null || sonarSrc == null) return;
        var sn = SensorFeedCache.getSonar(sonarSrc);
        if (sn == null || !sn.powered) return;
        float look = wrap360(pose.yaw);
        float hydro = wrap360(sn.hydroYaw);
        float d = wrapDelta(hydro - look);
        float halfBeam = (float) SonarBlockEntity.HYDROPHONE_HALF_ANGLE;
        float u0 = 0.5f + (d - halfBeam) / (OPT_HALF_FOV * 2f);
        float u1 = 0.5f + (d + halfBeam) / (OPT_HALF_FOV * 2f);
        int x0 = Mth.clamp((int) (u0 * contentW), 0, contentW - 1);
        int x1 = Mth.clamp((int) (u1 * contentW), 0, contentW - 1);
        if (x1 < x0) {
            int t = x0;
            x0 = x1;
            x1 = t;
        }
        if (x1 - x0 < 2) return;
        for (int x = x0; x <= x1; x++) {
            c.vLine(x, 0, c.size - 1, 0x18FFE066);
        }
        c.vLine(x0, 0, c.size - 1, 0x66FFE066);
        c.vLine(x1, 0, c.size - 1, 0x66FFE066);
        int mid = (x0 + x1) / 2;
        PpiText.drawTiny(c, "HYDRO", Math.max(2, mid - 10), c.size - 10, 0xAAFFE066);

        if (sn.contacts != null) {
            for (var ct : sn.contacts) {
                if (!ct.inHydroBeam()) continue;
                if (ct.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID) continue;
                float brg = wrap360(ct.bearingDeg());
                float db = wrapDelta(brg - look);
                if (Math.abs(db) > OPT_HALF_FOV) continue;
                int px = Mth.clamp((int) ((0.5f + db / (OPT_HALF_FOV * 2f)) * contentW), 2, contentW - 3);
                c.vLine(px, c.size / 2 - 14, c.size / 2 + 14, 0xFFFFE066);
            }
        }
    }

    /** 深度 / 雷达掩蔽联锁条 */
    private static void paintDepthInterlock(PixelCanvas c, int contentW,
                                            @Nullable PeriscopeViewPose pose) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || pose == null || pose.tip == null) return;
        double tipY = pose.tip.y;
        if (mc.player != null) RadarSeaMask.seaLevelAt(mc.level, mc.player.getX(), mc.player.getZ());
        int sea = RadarSeaMask.seaLevel(mc.level);
        double depth = sea - tipY;
        boolean mask = RadarSeaMask.isSearchRadarFlooded(mc.level, tipY);
        if (depth < 1 && !mask) return;
        int by = c.size - 11;
        c.fill(contentW / 4, by, contentW * 3 / 4, by + 9, 0xCC081018);
        String t = mask ? "RADAR MASK" : String.format("DEPTH %.0f", depth);
        int col = mask ? 0xFFFF6644 : 0xFFFFAA44;
        PpiText.drawTiny(c, t, contentW / 4 + 4, by + 2, col);
    }

    private static void paintWaterWash(PixelCanvas c, int contentW, @Nullable BlockPos peri) {
        float wash = PeriscopeClientController.getWaterTransition();
        if (wash < 0.08f && PeriscopeClientController.isTipInWater()) wash = 0.22f;
        if (wash < 0.08f && PeriscopeFeedCapture.isCaptureTipInWater(peri)) wash = 0.2f;
        if (wash < 0.01f) return;
        int a = Math.min(160, (int) (wash * 140));
        int col = (a << 24) | 0x184868;
        for (int y = 0; y < c.size; y++) {
            float band = 0.55f + 0.45f * Mth.sin(y * 0.08f + wash * 6f);
            int aa = Math.min(200, (int) (a * band));
            c.fill(0, y, contentW, y + 1, (aa << 24) | 0x0C3850);
        }
        // 水面亮线扫过
        int hy = (int) (c.size * (0.35f + 0.3f * (1f - wash)));
        c.hLine(0, contentW - 1, hy, (Math.min(220, a + 60) << 24) | 0xA8E8FF);
    }

    private static void paintCrt(PixelCanvas c, int contentW) {
        OptClientSettings.Crt crt = OptClientSettings.crt();
        if (crt == OptClientSettings.Crt.OFF) return;
        long now = System.currentTimeMillis();
        int scanA = Math.min(80, (int) (crt.scan * 180));
        for (int y = 0; y < c.size; y += 2) {
            c.fill(0, y, contentW, y + 1, (scanA << 24));
        }
        // 滚动扫描带
        int bandY = (int) ((now / 28) % Math.max(1, c.size));
        int ba = Math.min(90, (int) (crt.scan * 200));
        c.fill(0, bandY, contentW, Math.min(c.size, bandY + 3), (ba << 24) | 0x40FFCC);

        if (crt.vignette > 0.01f) {
            int va = Math.min(200, (int) (crt.vignette * 220));
            int edge = Math.max(6, c.size / 14);
            for (int i = 0; i < edge; i++) {
                int a = va * (edge - i) / edge / 3;
                c.hLine(0, contentW - 1, i, (a << 24));
                c.hLine(0, contentW - 1, c.size - 1 - i, (a << 24));
                c.vLine(i, 0, c.size - 1, (a << 24));
                c.vLine(contentW - 1 - i, 0, c.size - 1, (a << 24));
            }
        }
        if (crt.noise > 0.01f) {
            int n = (int) (contentW * c.size * crt.noise * 0.004f);
            int seed = (int) (now / 50);
            for (int i = 0; i < n; i++) {
                seed = seed * 1103515245 + 12345;
                int x = Math.floorMod(seed >> 8, contentW);
                int y = Math.floorMod(seed >> 16, c.size);
                int a = 30 + Math.floorMod(seed, 50);
                c.blend(x, y, (a << 24) | 0xE0FFE8);
            }
            // 偶发雪花
            if ((now / 800) % 7 == 0 && crt.noise > 0.12f) {
                for (int i = 0; i < 40; i++) {
                    seed = seed * 1664525 + 1013904223;
                    int x = Math.floorMod(seed, contentW);
                    int y = Math.floorMod(seed >> 12, c.size);
                    c.set(x, y, 0x88FFFFFF);
                }
            }
        }
    }

    private static void paintMarkFlash(PixelCanvas c, int contentW) {
        float flash = PeriscopeClientController.getMarkFlash();
        if (flash < 0.01f) return;
        int cx = contentW / 2;
        int cy = c.size / 2;
        int r = (int) (18 + (1f - flash) * 40);
        int a = Math.min(220, (int) (flash * 200));
        int col = (a << 24) | 0xFFE080;
        c.circle(cx, cy, r, col);
        c.circle(cx, cy, r + 3, (a / 2 << 24) | 0xFFE080);
        c.hLine(cx - 16, cx + 16, cy, 0xFF000000 | (col & 0xFFFFFF));
        c.vLine(cx, cy - 12, cy + 12, 0xFF000000 | (col & 0xFFFFFF));
    }

    private static void paintMarkCue(PixelCanvas c, int contentW, PeriscopeViewPose pose) {
        PeriscopeCueOverlay.Cue cue = PeriscopeCueOverlay.find(null, null);
        if (cue == null || pose == null || pose.tip == null) return;
        // 与雷达叠标同一套方位：从 tip 指向 MARK 世界坐标，不用声纳 bearing 约定
        double dx = cue.x - pose.tip.x;
        double dz = cue.z - pose.tip.z;
        float markBrg = wrap360((float) Math.toDegrees(Math.atan2(-dx, dz)));
        float lookBrg = wrap360(pose.yaw);
        float dBrg = wrapDelta(markBrg - lookBrg);
        float halfFov = 35f;
        if (Math.abs(dBrg) > halfFov * 1.2f) return;
        float nx = 0.5f + dBrg / (halfFov * 2f);
        int px = Mth.clamp((int) (nx * contentW), 4, contentW - 5);
        int py = c.size / 2 - 8;
        int col = 0xFFFFCC66;
        c.line(px, py - 5, px + 5, py, col);
        c.line(px + 5, py, px, py + 5, col);
        c.line(px, py + 5, px - 5, py, col);
        c.line(px - 5, py, px, py - 5, col);
        PpiText.drawTiny(c, "MARK", px + 7, py - 3, col);
        PpiText.drawTiny(c, String.format("%.0fm", cue.dist), px + 7, py + 5, 0xFFB8F0D0);
    }

    private static void paintRadarBlips(PixelCanvas c, int contentW, PeriscopeViewPose pose,
                                        @Nullable BlockPos searchSrc, @Nullable BlockPos trackingSrc) {
        Vec3 tip = pose.tip;
        float lookBrg = wrap360(pose.yaw);
        float halfFov = OPT_HALF_FOV;

        var search = searchSrc != null ? SensorFeedCache.getSearch(searchSrc) : null;
        if (search != null && search.results != null) {
            for (ShipScanResult r : search.results) {
                if (r == null || r.center == null) continue;
                drawWorldBlip(c, contentW, tip, lookBrg, halfFov, r.center.x, r.center.y, r.center.z,
                        0xFF3CFF9A, null);
            }
        }
        var track = trackingSrc != null ? SensorFeedCache.getTracking(trackingSrc) : null;
        if (track != null && track.targetPos != null && track.lockedShipId != 0) {
            drawWorldBlip(c, contentW, tip, lookBrg, halfFov,
                    track.targetPos.x, track.targetPos.y, track.targetPos.z,
                    0xFFFF6644, "LOCK");
        }
    }

    private static void drawWorldBlip(PixelCanvas c, int contentW, Vec3 tip, float lookBrg, float halfFov,
                                      double x, double y, double z, int color, @Nullable String tag) {
        double dx = x - tip.x;
        double dy = y - tip.y;
        double dz = z - tip.z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 2 || dist > 4000) return;
        float brg = wrap360((float) Math.toDegrees(Math.atan2(-dx, dz)));
        float dBrg = wrapDelta(brg - lookBrg);
        if (Math.abs(dBrg) > halfFov) return;
        float elev = (float) Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        float nx = 0.5f + dBrg / (halfFov * 2f);
        float ny = 0.5f - elev / 50f;
        int px = Mth.clamp((int) (nx * contentW), 3, contentW - 4);
        int py = Mth.clamp((int) (ny * c.size), 3, c.size - 4);
        c.softDisk(px, py, 4, (0x66 << 24) | (color & 0xFFFFFF));
        c.fill(px - 1, py - 1, px + 2, py + 2, color);
        if (tag != null) {
            PpiText.drawTiny(c, tag, px + 4, py - 4, color);
        } else {
            PpiText.drawTiny(c, String.format("%.0f", dist), px + 4, py - 2, 0xAAB8FFE0);
        }
    }

    private static float wrap360(float y) {
        y %= 360f;
        if (y < 0) y += 360f;
        return y;
    }

    private static float wrapDelta(float d) {
        while (d > 180f) d -= 360f;
        while (d < -180f) d += 360f;
        return d;
    }
}
