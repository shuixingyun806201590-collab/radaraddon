package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.EoOptics;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 墙屏 LASER_POD：复用潜望 GPU feed + 与进舱 HUD 统一的锁定/照射符号。
 */
public final class LaserPodLivePainter {

    private LaserPodLivePainter() {}

    public static void paint(PixelCanvas c, @Nullable BlockPos podPos, @Nullable BlockPos display) {
        PpiText.begin(c);
        if (c == null) return;
        if (podPos == null) {
            c.clear(0xFF080A10);
            PpiText.draw(c, "NO LASER POD", 8, c.size / 2 - 4, 0xFFFF6644);
            return;
        }

        if (!OptClientSettings.frozen(display)) {
            PeriscopeFeedCapture.request(podPos);
        }

        int contentW = Math.max(8, (int) (c.size * PpiModeButtons.STRIP_U0));
        PeriscopeViewPose pose = PeriscopePoseHelper.resolve(Minecraft.getInstance().level, podPos);
        boolean live = PeriscopeFeedCapture.hasGpuFeed(podPos)
                && OptClientSettings.quality() != OptClientSettings.Quality.OFF;

        if (live) {
            c.fill(0, 0, contentW, c.size, 0x1006080C);
        } else {
            c.fill(0, 0, contentW, c.size, 0xFF061018);
        }

        int cx = contentW / 2;
        int cy = c.size / 2;

        long lock = 0L;
        boolean lase = false;
        double range = 0;
        if (LaserPodClientController.isActive() && podPos.equals(LaserPodClientController.getActivePos())) {
            lock = LaserPodClientController.getLockedShipId();
            lase = LaserPodClientController.isLasing();
            range = LaserPodClientController.getAimRange();
        } else if (Minecraft.getInstance().level != null
                && ExistingBlockEntities.get(Minecraft.getInstance().level, podPos)
                instanceof LaserTargetingPodBlockEntity be) {
            lock = be.getLockedShipId();
            lase = be.isLasing();
            range = be.getAimRange();
        }
        boolean locked = lock != 0L;
        String mode = EoOptics.modeName(lase, lock);

        int reticle = lase ? 0xFFFF3A3A : (locked ? 0xFF44EE88 : 0xCCE8E8E8);
        int dim = lase ? 0x90FF3A3A : (locked ? 0x9044EE88 : 0x88AAAAAA);
        int outerR = Math.min(cx, cy) - 10;
        if (outerR > 8) {
            c.circle(cx, cy, outerR, reticle);
            c.circle(cx, cy, 6, dim);
            c.hLine(cx - outerR + 2, cx - 8, cy, reticle);
            c.hLine(cx + 8, cx + outerR - 2, cy, reticle);
            c.vLine(cx, cy - outerR + 2, cy - 8, reticle);
            c.vLine(cx, cy + 8, cy + outerR - 2, reticle);
            if (locked) {
                int box = Math.min(18, outerR / 2);
                int gc = 0xD044EE88;
                c.hLine(cx - box, cx - 5, cy - box, gc);
                c.hLine(cx + 5, cx + box, cy - box, gc);
                c.hLine(cx - box, cx - 5, cy + box, gc);
                c.hLine(cx + 5, cx + box, cy + box, gc);
                c.vLine(cx - box, cy - box, cy - 5, gc);
                c.vLine(cx - box, cy + 5, cy + box, gc);
                c.vLine(cx + box, cy - box, cy - 5, gc);
                c.vLine(cx + box, cy + 5, cy + box, gc);
            }
            if (lase) {
                c.softDisk(cx, cy, 3, 0xE0FF3333);
                c.hLine(cx - outerR - 6, cx - outerR - 2, cy, 0xFFFF3A3A);
                c.hLine(cx + outerR + 2, cx + outerR + 6, cy, 0xFFFF3A3A);
            }
        } else if (!live) {
            c.hLine(cx - 18, cx + 18, cy, 0x8866AA88);
            c.vLine(cx, cy - 12, cy + 12, 0x8866AA88);
        }

        int border = live ? 0xFFFF8866 : 0xFFAA6644;
        if (OptClientSettings.frozen(display)) border = 0xFFFFAA44;
        c.hLine(0, contentW - 1, 0, border);
        c.hLine(0, contentW - 1, c.size - 1, border);
        c.vLine(0, 0, c.size - 1, border);
        c.vLine(contentW - 1, 0, c.size - 1, border);

        // 状态灯风格（与进舱 HUD 一致）
        PpiText.drawTiny(c, live ? "EO LIVE" : "EO WAIT", 4, 4,
                live ? 0xFFFFCC88 : 0xFFFFEE88);
        if (pose != null) {
            float brg = pose.yaw % 360f;
            if (brg < 0) brg += 360f;
            PpiText.drawTiny(c, String.format("BRG %03.0f", brg), 4, 12, 0xFF88CCAA);
            PpiText.drawTiny(c, String.format("PIT %+.0f", pose.pitch), 4, 20, 0xFF88CCAA);
        }
        PpiText.drawTiny(c, mode, 4, 28,
                "LASE".equals(mode) ? 0xFFFF3A3A : (locked ? 0xFF44EE88 : 0xFF8899AA));
        PpiText.drawTiny(c, locked ? "LOCK" : "IDLE", 4, 36,
                locked ? 0xFF44EE88 : 0xFF556677);
        PpiText.drawTiny(c, lase ? "LASE" : "OFF", 4, 44,
                lase ? 0xFFFF3A3A : 0xFF556677);
        if (range > 0.5) {
            PpiText.drawTiny(c, String.format("RNG %.0f", range), 4, 52, 0xFF88AACC);
            if (range < LaserTargetingPodBlockEntity.MAX_LASE_RANGE + 1) {
                PpiText.drawTiny(c, String.format("TOF ~%.1f", range / 80.0), 4, 60, 0xFF667788);
            }
        }
        PpiText.drawTiny(c, PeriscopeFeedCapture.statusDetail(podPos, display), 4, c.size - 12,
                live ? 0xFF6A8878 : 0xFFFFAA66);
    }
}
