package com.yourname.radaraddon.client.display;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 威胁板入口 → 墙屏战术小电脑桌面（{@link ThreatDesktop}）。
 */
public final class ThreatBoardPainter {

    private ThreatBoardPainter() {}

    public static void paint(PixelCanvas c,
                             @Nullable BlockPos display,
                             @Nullable BlockPos search,
                             @Nullable BlockPos sonar,
                             @Nullable BlockPos tracking,
                             @Nullable BlockPos peri,
                             @Nullable BlockPos airborne) {
        ThreatDesktop.paint(c, display, search, sonar, tracking, peri, airborne);
    }
}
