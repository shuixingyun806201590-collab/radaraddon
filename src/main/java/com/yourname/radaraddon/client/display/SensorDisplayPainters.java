package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.AirborneRadarBlock;
import com.yourname.radaraddon.block.SearchRadarBlock;
import com.yourname.radaraddon.block.SonarBlock;
import com.yourname.radaraddon.block.TrackingRadarBlock;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.display.ShipSensorScan;
import com.yourname.radaraddon.display.ShipSensorScanResult;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * 墙屏画面入口：共享 PPI + 右侧 MODE/SCAN 软键 + 潜望直播。
 */
public final class SensorDisplayPainters {

    private static PixelCanvas splitLeft;
    private static PixelCanvas splitRight;
    @Nullable
    public static BlockPos secondaryOverride;
    @Nullable
    public static BlockPos periscopeOverride;
    /** 当前绘制的墙屏 master（OPT 独立冻结） */
    @Nullable
    public static BlockPos displayOverride;
    public static SensorDisplayMode activeModeOverride = SensorDisplayMode.AUTO;
    /** HUD 玻璃：透明 PPI，不画 CRT 底/软键 */
    public static boolean hudGlass;

    private SensorDisplayPainters() {}

    public static void paint(PixelCanvas c, SensorDisplayMode mode, BlockPos source) {
        BlockPos secondary = secondaryOverride;
        BlockPos peri = periscopeOverride;
        BlockPos search = resolveByBlock(source, secondary, SearchRadarBlock.class);
        BlockPos sonar = resolveByBlock(source, secondary, SonarBlock.class);
        BlockPos tracking = resolveByBlock(source, secondary, TrackingRadarBlock.class);
        BlockPos airborne = resolveByBlock(source, secondary, AirborneRadarBlock.class);

        // 战术电脑 / 全屏跳转：本船扫描补齐未绑定进主副源的传感器
        // （墙屏只有 2 个绑定槽，船上声纳常在但未写入 secondary → 以前会假报 NO ONLINE）
        Level level = Minecraft.getInstance().level;
        BlockPos anchor = displayOverride != null ? displayOverride
                : (source != null ? source : peri);
        if (level != null && anchor != null) {
            ShipSensorScanResult ship = ShipSensorScan.scan(level, anchor);
            if (search == null) search = ship.search;
            if (sonar == null) sonar = ship.sonar;
            if (tracking == null) tracking = ship.tracking;
            if (airborne == null) airborne = ship.airborne;
            if (peri == null) peri = ship.periscope;
        }

        if (mode == SensorDisplayMode.SPLIT) {
            paintSplit(c, search, sonar);
        } else if (mode == SensorDisplayMode.PERISCOPE) {
            PeriscopeLivePainter.setOverlaySources(search, tracking, sonar);
            PeriscopeLivePainter.paint(c, peri != null ? peri : source, displayOverride);
        } else if (mode == SensorDisplayMode.LASER_POD) {
            BlockPos pod = peri;
            if (pod == null || !(level != null && ExistingBlockEntities.blockState(level, pod).getBlock()
                    instanceof com.yourname.radaraddon.block.LaserTargetingPodBlock)) {
                pod = source;
            }
            LaserPodLivePainter.paint(c, pod, displayOverride);
        } else if (mode == SensorDisplayMode.DESIGNATOR_SAT) {
            BlockPos des = null;
            if (level != null && anchor != null) {
                des = ShipSensorScan.scan(level, anchor).designator;
            }
            if (des == null) des = source;
            DesignatorMissileWallPainters.paintDesignatorSat(c, des);
        } else if (mode == SensorDisplayMode.MISSILE_CHASE) {
            DesignatorMissileWallPainters.paintMissileChase(c);
        } else if (mode == SensorDisplayMode.THREAT) {
            ThreatBoardPainter.paint(c, displayOverride, search, sonar, tracking, peri, airborne);
        } else if (mode == SensorDisplayMode.HELM) {
            BlockPos helmAnchor = displayOverride != null ? displayOverride
                    : (source != null ? source : peri);
            HelmWallPainter.paint(c, helmAnchor);
        } else if (hudGlass) {
            BlockPos air = airborne != null ? airborne : source;
            HudGlassPainter.paint(c, SensorFeedCache.getAirborne(air), air);
        } else {
            switch (mode) {
                case SONAR -> SonarPpiPainter.paint(c, SensorFeedCache.getSonar(sonar), sonar);
                case TRACKING -> EchoOccupancyPainter.paintDual(c,
                        SensorFeedCache.getTracking(tracking != null ? tracking : source));
                case AIRBORNE -> AirbornePpiPainter.paint(c,
                        SensorFeedCache.getAirborne(airborne != null ? airborne : source), false);
                case SEARCH, AUTO -> {
                    BlockPos use = search != null ? search : source;
                    if (use == null) {
                        SearchPpiPainter.paint(c, null, null);
                    } else {
                        var air = SensorFeedCache.getAirborne(use);
                        if (air != null && SensorFeedCache.getSearch(use) == null) {
                            AirbornePpiPainter.paint(c, air);
                        } else {
                            SearchPpiPainter.paint(c, SensorFeedCache.getSearch(use), use);
                            overlayPeriscope(c, use, search, sonar, secondary);
                        }
                    }
                }
                default -> {
                    SearchPpiPainter.paint(c, SensorFeedCache.getSearch(search != null ? search : source),
                            search != null ? search : source);
                    overlayPeriscope(c, search != null ? search : source, search, sonar, secondary);
                }
            }
            if (PpiReplayBuffer.isReplaying() && source != null) {
                drawReplayBadge(c);
            }
        }

        PpiModeButtons.Caps caps = new PpiModeButtons.Caps();
        caps.search = matches(level, search, SearchRadarBlock.class)
                || matches(level, source, SearchRadarBlock.class)
                || matches(level, secondary, SearchRadarBlock.class);
        caps.sonar = matches(level, sonar, SonarBlock.class)
                || matches(level, source, SonarBlock.class)
                || matches(level, secondary, SonarBlock.class);
        caps.tracking = matches(level, tracking, TrackingRadarBlock.class)
                || matches(level, source, TrackingRadarBlock.class)
                || matches(level, secondary, TrackingRadarBlock.class);
        caps.airborne = matches(level, airborne, AirborneRadarBlock.class)
                || matches(level, source, AirborneRadarBlock.class)
                || matches(level, secondary, AirborneRadarBlock.class);
        caps.split = caps.search && caps.sonar && (secondary != null || (search != null && sonar != null));
        caps.periscope = peri != null
                || matches(level, source, com.yourname.radaraddon.block.PeriscopeBlock.class);
        caps.threat = caps.search || caps.sonar || caps.tracking || caps.airborne || caps.periscope;
        var sf = SensorFeedCache.getSearch(search != null ? search : source);
        if (sf != null) caps.radarMode = sf.mode;
        var snf = SensorFeedCache.getSonar(sonar != null ? sonar : source);
        if (snf != null) caps.sonarMode = snf.mode;
        BlockPos airKey = airborne != null ? airborne : source;
        var af = SensorFeedCache.getAirborne(airKey);
        if (af != null) caps.airborneMode = af.mode;
        BlockPos trKey = tracking != null ? tracking : source;
        var tf = SensorFeedCache.getTracking(trKey);
        if (tf != null) caps.trackMode = tf.trackMode;

        SensorDisplayMode highlight = activeModeOverride != null ? activeModeOverride : mode;
        if (!hudGlass) {
            PpiModeButtons.paint(c, highlight, caps, displayOverride);
        }
    }

    private static void overlayPeriscope(PixelCanvas c, @Nullable BlockPos radarKey,
                                         @Nullable BlockPos search, @Nullable BlockPos sonar,
                                         @Nullable BlockPos secondary) {
        PeriscopeCueOverlay.Cue cue = PeriscopeCueOverlay.find(
                sonar != null ? sonar : secondary, search);
        if (cue == null) return;
        SensorFeedCache.SearchFeed f = SensorFeedCache.getSearch(radarKey);
        if (f == null || f.radarWorldPos == null) return;

        int size = c.size;
        int pad = Math.max(4, size / 40);
        int scope = size - pad * 2;
        int cx = pad + scope / 2;
        int cy = pad + scope / 2;
        int R = scope / 2 - 4;
        PeriscopeCueOverlay.drawOnPpi(c, cx, cy, R,
                f.radarWorldPos.x, f.radarWorldPos.z, Math.max(1, f.radius),
                cue, 0xFFFFCC66);
    }

    private static void paintSplit(PixelCanvas c, BlockPos search, BlockPos sonar) {
        int content = Math.max(128, (int) (c.size * PpiModeButtons.STRIP_U0));
        int half = Math.max(64, content / 2);
        ensureSplitScratch(half);
        SearchPpiPainter.paint(splitLeft, SensorFeedCache.getSearch(search), search);
        // OPT on split left too
        if (search != null) {
            PeriscopeCueOverlay.Cue cue = PeriscopeCueOverlay.find(sonar, search);
            SensorFeedCache.SearchFeed f = SensorFeedCache.getSearch(search);
            if (cue != null && f != null && f.radarWorldPos != null) {
                int pad = Math.max(4, half / 40);
                int scope = half - pad * 2;
                int cx = pad + scope / 2;
                int cy = pad + scope / 2;
                int R = scope / 2 - 4;
                PeriscopeCueOverlay.drawOnPpi(splitLeft, cx, cy, R,
                        f.radarWorldPos.x, f.radarWorldPos.z, Math.max(1, f.radius),
                        cue, 0xFFFFCC66);
            }
        }
        SonarPpiPainter.paint(splitRight, SensorFeedCache.getSonar(sonar), sonar);

        c.clear(0xFF020808);
        int oy = Math.max(0, (c.size - half) / 2);
        c.blitFrom(splitLeft, 0, oy);
        c.blitFrom(splitRight, half, oy);
        c.vLine(half, 0, c.size - 1, 0xFF3CFF9A);
        drawTiny(c, "SEARCH", 4, 4, 0xFF3CFF9A);
        drawTiny(c, "SONAR", half + 4, 4, 0xFF2AFFAA);
        if (PpiReplayBuffer.isReplaying()) drawReplayBadge(c);
    }

    @Nullable
    private static BlockPos resolveByBlock(@Nullable BlockPos primary, @Nullable BlockPos secondary,
                                           Class<? extends Block> type) {
        Level level = Minecraft.getInstance().level;
        if (matches(level, primary, type)) return primary;
        if (matches(level, secondary, type)) return secondary;
        return null;
    }

    private static boolean matches(@Nullable Level level, @Nullable BlockPos pos,
                                   Class<? extends Block> type) {
        if (level == null || pos == null) return false;
        return type.isInstance(ExistingBlockEntities.blockState(level, pos).getBlock());
    }

    private static void ensureSplitScratch(int half) {
        if (splitLeft == null || splitLeft.size != half) {
            if (splitLeft != null) splitLeft.close();
            if (splitRight != null) splitRight.close();
            splitLeft = new PixelCanvas(half);
            splitRight = new PixelCanvas(half);
        }
    }

    private static void drawReplayBadge(PixelCanvas c) {
        int y = c.size - 12;
        c.fill(4, y, 52, y + 9, 0xCC220800);
        drawTiny(c, "REPLAY", 6, y + 2, 0xFFFFAA44);
        float t = PpiReplayBuffer.getScrubPos();
        int barW = Math.max(8, c.size / 4);
        c.fill(56, y + 3, 56 + barW, y + 6, 0xFF333333);
        c.fill(56, y + 3, 56 + (int) (barW * t), y + 6, 0xFFFFAA44);
    }

    private static void drawTiny(PixelCanvas c, String text, int x, int y, int color) {
        PpiText.drawTiny(c, text, x, y, color);
    }
}
