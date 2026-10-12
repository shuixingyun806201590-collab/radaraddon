package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 墙屏搜索雷达 PPI：航迹常驻；切向/贴海/弱 RCS 只压亮度。
 */
public final class SearchPpiPainter {

    private static final int C_BG = 0xFF030A08;
    private static final int C_DISK_EDGE = 0xFF061610;
    private static final int C_DISK = 0xFF081C14;
    private static final int C_DISK_CORE = 0xFF0C2820;
    private static final int C_GRID = 0xFF1A4A32;
    private static final int C_ACCENT = 0xFF3CFF6A;
    private static final int C_TEXT = 0xFFC8FFE0;
    private static final int C_MUTED = 0xFF4A8870;
    private static final int C_WARN = 0xFFFF6644;
    private static final double SWEEP_HALF_SCAN = 7.0;
    private static final double SCAN_PERIOD_MS = 3000.0;
    private static final double NARROW_HALF = 30.0;

    /** GUI 窄扫：blit 前由 SearchRadarScreen 注入 */
    private static volatile boolean guiNarrow;
    private static volatile double guiNarrowAngle;

    public static void setGuiNarrow(boolean on, double angleDeg) {
        guiNarrow = on;
        guiNarrowAngle = angleDeg;
    }

    public static void clearGuiNarrow() {
        guiNarrow = false;
    }

    public static void forgetAll() {
        ANIM.clear();
        DRAWN.clear();
        guiNarrow = false;
        com.yourname.radaraddon.radar.RadarTerrainLos.forgetAll();
    }

    public static final class AnimState {
        public final Map<Long, Boolean> rcs = new HashMap<>();
        /** 磷光亮度 0..1，扫中点亮后缓慢衰减 */
        public final Map<Long, Float> glow = new HashMap<>();
        /** 首次进入覆盖时刻，用于捕获 ping */
        public final Map<Long, Long> acquireMs = new HashMap<>();
        public final Set<Long> swept = new HashSet<>();
        public int periodId = Integer.MIN_VALUE;
        public long lastMs;
        public float lastHeading = Float.NaN;
        public float lastGhz = Float.NaN;
    }

    private static final Map<BlockPos, AnimState> ANIM = new ConcurrentHashMap<>();
    /** 本帧实际画出光点的船 ID（GUI Font 标签必须与此对齐） */
    private static final Map<BlockPos, java.util.Set<Long>> DRAWN = new ConcurrentHashMap<>();

    private SearchPpiPainter() {}

    /** 当前覆盖内仍在包里的航迹（含弱回波），供点选。 */
    public static java.util.Set<Long> visibleIds(@Nullable BlockPos sourceKey) {
        if (sourceKey == null) return java.util.Set.of();
        java.util.Set<Long> d = DRAWN.get(sourceKey.immutable());
        return d != null ? java.util.Set.copyOf(d) : java.util.Set.of();
    }

    /** GUI 叠字：仅当本帧盘面真的画了该光点。 */
    public static boolean isPainted(@Nullable BlockPos sourceKey, long shipId) {
        if (sourceKey == null) return false;
        java.util.Set<Long> d = DRAWN.get(sourceKey.immutable());
        return d != null && d.contains(shipId);
    }

    /** 是否已有本机 PPI 航迹态。 */
    public static boolean hasRcsState(@Nullable BlockPos sourceKey) {
        if (sourceKey == null) return false;
        AnimState st = ANIM.get(sourceKey.immutable());
        return st != null && !st.rcs.isEmpty();
    }

    /** 本机 PPI 动画态是否已建立。 */
    public static boolean hasAnimState(@Nullable BlockPos sourceKey) {
        if (sourceKey == null) return false;
        return ANIM.containsKey(sourceKey.immutable());
    }

    public static void paint(PixelCanvas c, SensorFeedCache.SearchFeed f) {
        paint(c, f, f == null ? null : f.pos);
    }

    public static void paint(PixelCanvas c, SensorFeedCache.SearchFeed f, BlockPos sourceKey) {
        PpiText.begin(c);
        int size = c.size;
        int pad = Math.max(4, size / 40);
        int scope = size - pad * 2;
        int cx = pad + scope / 2;
        int cy = pad + scope / 2;
        int R = scope / 2 - 4;
        int hudH = PpiText.lineHeight() + 6;

        c.clear(C_BG);
        PpiFx.drawBezel(c, pad, scope, C_ACCENT);

        if (f == null) {
            paintStandby(c, cx, cy, R, pad, scope, "NO SIGNAL");
            return;
        }
        if (f.coolingDown) {
            paintStandby(c, cx, cy, R, pad, scope, "COOL");
            return;
        }
        if (f.warmingUp) {
            paintStandby(c, cx, cy, R, pad, scope, "WARM");
            return;
        }
        if (!f.powered) {
            paintStandby(c, cx, cy, R, pad, scope, "OFF");
            return;
        }
        if (!f.feedOk) {
            paintStandby(c, cx, cy, R, pad, scope, "NO FEED");
            return;
        }

        long now = System.currentTimeMillis();
        PpiFx.drawDisk(c, cx, cy, R, C_DISK_EDGE, C_DISK, C_DISK_CORE);
        PpiFx.drawRim(c, cx, cy, R, C_ACCENT);
        // GUI / 近距始终画方位刻度（军用 PPI 标配）
        if (PpiDetail.current().azimuthTicks() || PpiDetail.isGui()) {
            PpiFx.drawAzimuthTicks(c, cx, cy, R, 0xAA3CFF6A);
        }

        int radius = Math.max(1, f.radius);
        for (int pct : new int[]{25, 50, 75}) {
            int rr = Math.max(1, pct * R / 100);
            PpiFx.dashedCircle(c, cx, cy, rr, 0x553CFF9A, 6, 4);
            PpiText.drawTiny(c, Integer.toString(radius * pct / 100), cx + 4, cy - rr + 2, C_MUTED);
        }
        c.circle(cx, cy, R - 3, 0x443CFF9A);
        PpiText.drawTiny(c, Integer.toString(radius), cx + 4, cy - R + 10, C_MUTED);
        drawPrfRings(c, cx, cy, R, radius, f.band, false);

        PpiFx.drawCrosshair(c, cx, cy, R, 0x553CFF9A);
        PpiText.drawCentered(c, "N", cx, cy - R + 10, C_ACCENT);
        PpiText.draw(c, "E", cx + R - 14, cy - 3, C_MUTED);
        PpiText.draw(c, "W", cx - R + 4, cy - 3, C_MUTED);
        PpiText.draw(c, "S", cx - 2, cy + R - 14, C_MUTED);

        if (PpiDetail.current().noise() || PpiDetail.isGui()) {
            PpiFx.drawNoise(c, cx, cy, R, pad, scope, now / 55, PpiDetail.isGui() ? 48 : 90, C_ACCENT);
        }

        BlockPos key = sourceKey != null ? sourceKey.immutable() : f.pos;
        java.util.Set<Long> drawn = DRAWN.computeIfAbsent(key, k -> java.util.concurrent.ConcurrentHashMap.newKeySet());
        drawn.clear();
        // 弱海杂波：核 clutter 为空时才用假点
        if (f.clutter == null || f.clutter.isEmpty()) {
            drawSeaClutter(c, cx, cy, R, key.hashCode(), now);
        }
        drawAuthoritativeClutter(c, cx, cy, R, radius, f);
        Minecraft mc = Minecraft.getInstance();
        drawTerrainShadow(c, cx, cy, R, f.radarWorldPos, radius, mc.level);
        AnimState st = ANIM.computeIfAbsent(key, k -> new AnimState());

        float hdg = PpiFx.drawOwnHeading(c, cx, cy, key, C_ACCENT, 0xFF6688AA);

        // Replay overlay: historical blips only
        if (PpiReplayBuffer.isReplaying()) {
            paintReplayBlips(c, cx, cy, R, radius, key);
            PpiFx.drawCrt(c, pad, scope, now, C_ACCENT);
            drawHudBar(c, pad, scope, f, radius, st, true, hdg, hudH);
            PpiFx.drawReplayScrub(c, pad, scope, PpiReplayBuffer.getScrubPos(),
                    PpiReplayBuffer.scrubIndex(key), PpiReplayBuffer.frameCount(key));
            PpiHudFlash.draw(c, pad, scope);
            return;
        }

        int scanAngle = resolveScanAngle(f);
        boolean tws = f.mode == SearchRadarBlockEntity.RadarMode.TWS;
        boolean narrow = guiNarrow && !tws;
        float rate = com.yourname.radaraddon.radar.RadarAntennaMotion.liveRateDegPerTick(mc.level, f.pos);
        boolean illum = com.yourname.radaraddon.radar.RadarAntennaMotion.isStaring(mc.level, f.pos);
        double half = f.beamHalfDeg > 1f ? f.beamHalfDeg : 40f;
        double trailAbs = tws ? 36 : (narrow ? Math.min(28, NARROW_HALF * 0.7) : Math.min(Math.max(half, f.feedHpbw * 0.45), 90));
        if (!illum) {
            trailAbs = com.yourname.radaraddon.radar.RadarAntennaMotion.trailForRate((float) trailAbs, rate);
        } else {
            trailAbs = 18;
        }
        float signedTrail = Float.isNaN(st.lastHeading)
                ? (float) trailAbs
                : com.yourname.radaraddon.radar.RadarAntennaMotion.signedTrail(scanAngle, st.lastHeading, (float) trailAbs);
        int sweepCol = bandAccent(f);
        PpiFx.drawSweepFan(c, cx, cy, R - 2, scanAngle, signedTrail, sweepCol);
        if (!Float.isNaN(st.lastGhz) && Math.abs(st.lastGhz - f.freqGHz) > 0.04f) {
            PpiHudFlash.flashCode("RF " + (f.band != null ? f.band.code : "?"), sweepCol);
        }
        st.lastGhz = f.freqGHz;

        if (tws) {
            drawTwsSector(c, cx, cy, R - 2, f.scanAngle, 75f);
        }
        if (narrow) {
            drawTwsSector(c, cx, cy, R - 2, (float) guiNarrowAngle, (float) NARROW_HALF);
        }

        float dt = st.lastMs == 0 ? 0.05f : Math.min(0.12f, (now - st.lastMs) / 1000f);
        st.lastMs = now;

        long periodMs = illum ? 3000L : com.yourname.radaraddon.radar.RadarAntennaMotion.sweepPeriodMs(rate);
        int periodId = (int) (now / periodMs);
        if (periodId != st.periodId) {
            st.swept.clear();
            st.periodId = periodId;
        }

        java.util.HashSet<Long> friendIds = new java.util.HashSet<>();
        for (ShipScanResult s : f.results) {
            if (s.iffFriend) friendIds.add(s.shipId);
        }

        java.util.HashSet<Long> live = new java.util.HashSet<>();
        for (ShipScanResult s : f.results) live.add(s.shipId);
        st.rcs.keySet().removeIf(id -> !live.contains(id));
        st.glow.keySet().removeIf(id -> !live.contains(id));
        st.acquireMs.keySet().removeIf(id -> !live.contains(id));

        var radarPos = f.radarWorldPos;
        double scale = R / (double) radius;
        double sweepHalf = tws ? 10.0 : (narrow ? Math.min(SWEEP_HALF_SCAN, NARROW_HALF * 0.45)
                : Math.max(4.0, half * 0.45));
        float prevH = st.lastHeading;
        st.lastHeading = scanAngle;
        net.minecraft.world.level.Level world = mc.level;

        for (ShipScanResult ship : f.results) {
            double relX = ship.center.x - radarPos.x;
            double relZ = ship.center.z - radarPos.z;
            double range = Math.hypot(relX, relZ);
            if (range > radius) continue;

            double ang = Math.toDegrees(Math.atan2(relZ, relX));
            if (ang < 0) ang += 360;
            boolean inBeam = Float.isNaN(prevH)
                    ? Math.abs(normalize(ang - scanAngle)) <= sweepHalf
                    : com.yourname.radaraddon.radar.RadarAntennaMotion.onSweptArc(ang, prevH, scanAngle, (float) sweepHalf);

            if (tws && !ship.iffFriend) {
                if (Math.abs(normalize(ang - f.scanAngle)) > 75) continue;
            }
            if (narrow && !ship.iffFriend) {
                if (Math.abs(normalize(ang - guiNarrowAngle)) > NARROW_HALF) continue;
            }

            if (f.jammed && !ship.iffFriend) continue;
            com.yourname.radaraddon.sensor.RadarSpan span = spanOf(f, ship.shipId);
            var q = span != null
                    ? com.yourname.radaraddon.radar.SearchEchoQuality.ofSpan(span)
                    : com.yourname.radaraddon.radar.SearchEchoQuality.of(
                            radarPos, ship, world, f.band, radius, f.jammed, false);
            if (!ship.iffFriend && f.feedOk) {
                float tx = com.yourname.radaraddon.radar.RadarWaveQuality.txFromKnobs(
                        f.feedHpbw, Math.max(1, f.aperture));
                q = q.scaled(com.yourname.radaraddon.radar.RadarWaveQuality.echoMul(tx));
            }
            float snr = ship.iffFriend ? 1f
                    : com.yourname.radaraddon.radar.SearchEchoQuality.flicker(q, now, ship.shipId);

            st.rcs.put(ship.shipId, true);
            if (ship.iffFriend) {
                st.glow.put(ship.shipId, 1.0f);
            } else if (inBeam) {
                st.glow.put(ship.shipId, Math.max(st.glow.getOrDefault(ship.shipId, 0f), snr));
                if (!st.acquireMs.containsKey(ship.shipId)) st.acquireMs.put(ship.shipId, now);
                st.swept.add(ship.shipId);
            } else {
                float g = st.glow.getOrDefault(ship.shipId, snr * 0.72f);
                st.glow.put(ship.shipId, Math.max(0.18f, g * (float) Math.pow(0.88, dt)));
            }
            float glow = ship.iffFriend ? 1f : Math.max(0.16f, Math.min(1f, st.glow.getOrDefault(ship.shipId, snr)));
            glow *= ship.iffFriend ? 1f : snr;

            double plotR = range;
            if (span != null && span.minRange > 4f) {
                plotR = 0.5 * (span.minRange + span.maxRange);
            }
            double azRad = Math.atan2(relZ, relX);
            int px = (int) (cx + Math.cos(azRad) * plotR * scale);
            int py = (int) (cy + Math.sin(azRad) * plotR * scale);
            drawn.add(ship.shipId);
            if (Math.hypot(px - cx, py - cy) > R - 3) continue;

            if (span != null && Math.abs(span.maxAz - span.minAz) > 1.6f) {
                drawTargetSpan(c, cx, cy, R, radius, span, ship.iffFriend ? 0xFF00F4FF : C_ACCENT, glow);
            }

            float nx = (float) (0.5 + Math.cos(azRad) * plotR / (2.0 * radius));
            float ny = (float) (0.5 + Math.sin(azRad) * plotR / (2.0 * radius));
            PpiTrailStore.push(key, ship.shipId, nx, ny);
            if (PpiDetail.current().softGlow()) {
                PpiFx.drawTrail(c, cx, cy, R, PpiTrailStore.getTrail(key, ship.shipId),
                        ship.iffFriend ? 0xFF00F4FF : (tws ? 0xFF66FFCC : C_ACCENT));
            }

            int blip = ship.iffFriend ? 5 : Math.max(2, Math.min(6, (int) (ship.maxDim / 8)));
            int base = ship.iffFriend ? 0x00F4FF : (ship.getColor() & 0x00FFFFFF);
            int alpha = ship.iffFriend ? 0xFF : q.alpha(0x48, 0xFF);
            if (!ship.iffFriend) {
                alpha = Math.max(0x48, Math.min(0xFF, (int) (0x40 + glow * 0xBF)));
            }
            boolean selected = ship.shipId == SensorDisplayClientInteract.selectedShipId;
            int argb = (alpha << 24) | base;
            PpiFx.BlipKind kind;
            if (ship.iffFriend) kind = PpiFx.BlipKind.FRIENDLY;
            else if (selected) kind = PpiFx.BlipKind.LOCK;
            else if (ship.volume > 500.0) kind = PpiFx.BlipKind.HOSTILE;
            else kind = PpiFx.BlipKind.CONTACT;

            if (tws && !ship.iffFriend) {
                drawTwsTrack(c, px, py, blip, base, alpha, glow, selected, inBeam);
            } else {
                PpiFx.drawBlipSymbol(c, px, py, blip, argb, kind);
                if (inBeam && !ship.iffFriend) {
                    PpiFx.drawPaintFlash(c, px, py, glow, C_ACCENT);
                }
                if (selected) {
                    PpiFx.drawSelectionBox(c, px, py, blip + 4, 0xFFFFEE66);
                }
            }
            drawVelocityStub(c, px, py, ship, scale, selected ? 0xFFFFEE66 : (ship.iffFriend ? 0xFF00F4FF : 0xFFAAFFEE));
            if (ship.iffFriend || selected || (!PpiDetail.isGui() && glow > 0.18f)) {
                drawHookTag(c, px, py, blip, ship, range, ang, selected, q);
            }
            Long acq = st.acquireMs.get(ship.shipId);
            if (acq != null) {
                PpiFx.drawAcquirePing(c, px, py, now - acq, C_ACCENT);
            }
        }

        PpiTrailStore.prune(key);

        if (f.jammed) {
            PpiFx.drawJamSnow(c, cx, cy, R, now);
            drawLabelCentered(c, "JAMMED", cx, cy - 6, C_WARN);
        }

        if (tws) {
            double crad = Math.toRadians(f.scanAngle);
            int ex = cx + (int) ((R - 8) * Math.cos(crad));
            int ey = cy + (int) ((R - 8) * Math.sin(crad));
            c.blendLine(cx, cy, ex, ey, 0x883CFF9A);
            PpiText.drawTiny(c, "GATE", ex - 8, ey - 8, 0xFF66FFAA);
        }

        PpiFx.drawCrt(c, pad, scope, now, C_ACCENT);
        drawHudBar(c, pad, scope, f, radius, st, false, hdg, hudH);
        PpiHudFlash.draw(c, pad, scope);
    }

    private static void drawHudBar(PixelCanvas c, int pad, int scope,
                                   SensorFeedCache.SearchFeed f, int radius, AnimState st,
                                   boolean replay, float hdg, int hudH) {
        // 墙屏避开软键条；方块 GUI 用全宽
        int contentRight = PpiDetail.isGui()
                ? scope
                : (int) (scope * PpiModeButtons.STRIP_U0);
        c.fill(pad, pad, pad + contentRight, pad + hudH, 0xAA04100A);
        int footY = pad + scope - PpiText.lineHeight() - 3;
        c.fill(pad, footY - 2, pad + contentRight, pad + scope, 0x8804100A);
        // GUI 用原版 Font 叠字，这里只留底条避免糊字叠双层
        if (PpiDetail.isGui()) {
            return;
        }
        PpiText.draw(c, "SEARCH", pad + 4, pad + 3, bandAccent(f));
        String mid = String.format("%s %.2fGHz HPBW%.0f %s",
                f.band != null ? f.band.code : "S",
                f.freqGHz, f.feedHpbw,
                f.mode == SearchRadarBlockEntity.RadarMode.TWS ? "TWS" : "SCAN");
        PpiText.draw(c, mid, pad + 4 + PpiText.measure("SEARCH  "), pad + 3, C_TEXT);
        if (f.mode == SearchRadarBlockEntity.RadarMode.TWS) {
            PpiText.drawTiny(c, "GATE", pad + contentRight / 2 - 8, pad + 3, 0xFF66FFAA);
        }
        String rangeStr = radius + "M";
        PpiText.draw(c, rangeStr, pad + contentRight - PpiText.measure(rangeStr) - 4, pad + 3, C_MUTED);

        String status;
        if (replay) status = "REPLAY";
        else if (f.jammed) status = "JAM";
        else if (f.warmingUp) status = "WARM";
        else if (f.coolingDown) status = "COOL";
        else if (!f.powered) status = "OFF";
        else if (!f.feedOk) status = "NO FEED";
        else if (com.yourname.radaraddon.radar.RadarAntennaMotion.isStaring(
                net.minecraft.client.Minecraft.getInstance().level, f.pos)) status = "ILLUM";
        else status = "OK";
        if (f.lookDown && "OK".equals(status)) status = "LD";
        if (f.budgetExhausted && "OK".equals(status)) status = "DIM";
        if (f.thunderNoise && ("OK".equals(status) || "LD".equals(status))) status = "STORM";
        else if (f.raining && ("OK".equals(status) || "LD".equals(status))) status = "RAIN";
        else if (f.ducting && "OK".equals(status)) status = "DUCT";
        int statusCol = (f.jammed || f.warmingUp || !f.feedOk || "ILLUM".equals(status)
                || "STORM".equals(status)) ? C_WARN : C_TEXT;

        int tracks = countVisible(st);
        PpiText.draw(c, "TRK " + tracks, pad + 4, footY, C_TEXT);
        PpiText.draw(c, String.format("HDG %.0f", hdg), pad + contentRight / 2 - 24, footY, C_ACCENT);
        PpiText.draw(c, status, pad + contentRight - PpiText.measure(status) - 4, footY, statusCol);
        if (SensorDisplayClientInteract.selectedShipId != 0) {
            String sel = "SEL #" + (SensorDisplayClientInteract.selectedShipId % 10000);
            PpiText.drawTiny(c, sel, pad + 4, footY - PpiText.lineHeight() - 2, 0xFFFFEE66);
        }
    }

    // resolveHeading 已并入 PpiFx.drawOwnHeading

    private static void paintReplayBlips(PixelCanvas c, int cx, int cy, int R, int radius, BlockPos key) {
        PpiReplayBuffer.Frame frame = PpiReplayBuffer.scrub(key, PpiReplayBuffer.getScrubPos());
        if (frame == null) return;
        int rad = Math.max(1, frame.searchRadius > 0 ? frame.searchRadius : radius);
        double scale = R / (double) rad;
        for (PpiReplayBuffer.SearchBlip b : frame.searchBlips) {
            int px = (int) (cx + b.relX * scale);
            int py = (int) (cy + b.relZ * scale);
            if (Math.hypot(px - cx, py - cy) > R - 3) continue;
            int col = b.color | 0xFF000000;
            c.softDisk(px, py, 5, 0x443CFF9A);
            PpiFx.drawBlipSymbol(c, px, py, 3, b.color | 0xFF000000, PpiFx.BlipKind.CONTACT);
        }
    }

    private static int bandAccent(SensorFeedCache.SearchFeed f) {
        RadarBand b = f != null && f.band != null ? f.band : RadarBand.fromGHz(f != null ? f.freqGHz : 3f);
        return com.yourname.radaraddon.radar.RadarFeedFx.bandArgb(b);
    }

    private static int countVisible(AnimState st) {
        int n = 0;
        for (Boolean b : st.rcs.values()) if (Boolean.TRUE.equals(b)) n++;
        return n;
    }

    private static void drawTwsSector(PixelCanvas c, int cx, int cy, int R, float center, float half) {
        for (float a = center - half; a <= center + half; a += 1.8f) {
            double rad = Math.toRadians(a);
            float t = 1f - Math.abs(a - center) / half;
            int alpha = (int) (0x22 + 0x40 * t);
            c.blendLine(cx, cy,
                    cx + (int) (R * Math.cos(rad)),
                    cy + (int) (R * Math.sin(rad)),
                    (alpha << 24) | 0x3CFF9A);
        }
        for (float edge : new float[]{center - half, center + half}) {
            double rad = Math.toRadians(edge);
            int x1 = cx + (int) (R * Math.cos(rad));
            int y1 = cy + (int) (R * Math.sin(rad));
            c.line(cx, cy, x1, y1, 0xEE3CFF9A);
            c.blendLine(cx + 1, cy, x1 + 1, y1, 0x883CFF9A);
            c.softDisk(x1, y1, 3, 0x663CFF9A);
        }
        for (float a = center - half; a <= center + half + 0.1f; a += 15f) {
            double rad = Math.toRadians(a);
            int xo = cx + (int) (R * Math.cos(rad));
            int yo = cy + (int) (R * Math.sin(rad));
            int xi = cx + (int) ((R - 7) * Math.cos(rad));
            int yi = cy + (int) ((R - 7) * Math.sin(rad));
            c.line(xo, yo, xi, yi, 0xAA66FFAA);
        }
        for (int pct : new int[]{40, 70}) {
            int rr = Math.max(1, pct * R / 100);
            for (float a = center - half; a <= center + half; a += 3f) {
                double rad = Math.toRadians(a);
                c.blend(cx + (int) (rr * Math.cos(rad)), cy + (int) (rr * Math.sin(rad)), 0x443CFF9A);
            }
        }
    }

    private static void drawTwsTrack(PixelCanvas c, int px, int py, int blip, int base, int alpha,
                                     float glow, boolean selected, boolean inBeam) {
        int col = (alpha << 24) | base;
        int accent = selected ? 0xFFFFEE66 : 0xFF66FFCC;
        int d = Math.max(3, blip);
        c.line(px, py - d, px + d, py, accent);
        c.line(px + d, py, px, py + d, accent);
        c.line(px, py + d, px - d, py, accent);
        c.line(px - d, py, px, py - d, accent);
        c.fill(px - 1, py - 1, px + 2, py + 2, col);
        if (PpiDetail.current().softGlow()) {
            c.softDisk(px, py, d + 3, ((int) (0x20 + glow * 0x40) << 24) | (accent & 0x00FFFFFF));
        }
        int g = d + 5;
        int glen = Math.max(3, d);
        int gc = selected ? 0xFFFFEE66 : 0xCCAAFFEE;
        c.hLine(px - g, px - g + glen, py - g, gc);
        c.vLine(px - g, py - g, py - g + glen, gc);
        c.hLine(px + g - glen, px + g, py - g, gc);
        c.vLine(px + g, py - g, py - g + glen, gc);
        c.hLine(px - g, px - g + glen, py + g, gc);
        c.vLine(px - g, py + g - glen, py + g, gc);
        c.hLine(px + g - glen, px + g, py + g, gc);
        c.vLine(px + g, py + g - glen, py + g, gc);
        if (inBeam) {
            c.circle(px, py, d + 2, 0x663CFF9A);
            PpiFx.drawPaintFlash(c, px, py, glow, accent);
        }
    }

    private static void drawHookTag(PixelCanvas c, int px, int py, int blip,
                                    ShipScanResult ship, double range, double ang, boolean selected,
                                    com.yourname.radaraddon.radar.SearchEchoQuality.Echo q) {
        int tagScale = 1;
        int titleCol = selected ? 0xFFFFEE66 : (ship.iffFriend ? 0xFF00F4FF : 0xFFE8FFEE);
        int x = px + blip + 4;
        int y = py - 6;
        int tw = 40;
        c.fill(x - 1, y - 1, x + tw, y + 16, 0xCC020805);
        PpiText.draw(c, String.format("%03.0f/%.0f", ang, range), x, y, titleCol, tagScale);
        String line2 = ship.iffFriend ? "FND"
                : com.yourname.radaraddon.radar.SearchEchoQuality.listType(ship, q);
        PpiText.draw(c, line2, x, y + 8, ship.iffFriend ? 0xFF00F4FF : C_TEXT, tagScale);
    }

    private static void drawTerrainShadow(PixelCanvas c, int cx, int cy, int R, Vec3 origin, int radius,
                                          net.minecraft.world.level.Level world) {
        if (world == null || origin == null || radius < 32) return;
        float[] d = com.yourname.radaraddon.radar.RadarTerrainLos.horizon(world, origin, radius, 48);
        int n = d.length;
        for (int i = 0; i < n; i++) {
            float hit = d[i];
            if (hit < 40f || hit >= radius) continue;
            double a0 = i * (Math.PI * 2.0 / n);
            double a1 = (i + 1) * (Math.PI * 2.0 / n);
            int r0 = Math.max(4, (int) (R * (hit / (double) radius)));
            for (int rr = r0; rr < R - 2; rr += 3) {
                int x0 = cx + (int) (Math.cos(a0) * rr);
                int y0 = cy + (int) (Math.sin(a0) * rr);
                int x1 = cx + (int) (Math.cos(a1) * rr);
                int y1 = cy + (int) (Math.sin(a1) * rr);
                c.blendLine(x0, y0, x1, y1, 0x2A1A1408);
            }
        }
    }

    private static com.yourname.radaraddon.sensor.RadarSpan spanOf(SensorFeedCache.SearchFeed f, long id) {
        if (f.spans == null) return null;
        for (var s : f.spans) {
            if (s != null && s.shipId == id) return s;
        }
        return null;
    }

    private static void drawAuthoritativeClutter(PixelCanvas c, int cx, int cy, int R, int radius,
                                                SensorFeedCache.SearchFeed f) {
        if (f == null || f.clutter == null || f.clutter.isEmpty()) return;
        double scale = R / (double) Math.max(1, radius);
        for (var s : f.clutter) {
            double az = (s.az() + 0.5) * (360.0 / com.yourname.radaraddon.sensor.ClutterSample.AZ_BINS);
            double rng = (s.rng() + 0.5) / com.yourname.radaraddon.sensor.ClutterSample.RNG_BINS * radius;
            int px = cx + (int) (Math.cos(Math.toRadians(az)) * rng * scale);
            int py = cy + (int) (Math.sin(Math.toRadians(az)) * rng * scale);
            if (Math.hypot(px - cx, py - cy) > R - 3) continue;
            int a = Math.max(0x10, Math.min(0x70, s.pwr() / 3));
            int col = f.lookDown ? 0x9A8866 : 0x3CFF6A;
            c.blend(px, py, (a << 24) | col);
            if (s.pwr() > 80) {
                c.blend(px + 1, py, ((a / 2) << 24) | col);
            }
        }
    }

    private static void drawTargetSpan(PixelCanvas c, int cx, int cy, int R, int radius,
                                       com.yourname.radaraddon.sensor.RadarSpan span, int color, float glow) {
        double scale = R / (double) Math.max(1, radius);
        double midR = 0.5 * (span.minRange + span.maxRange);
        float a0 = span.minAz, a1 = span.maxAz;
        if (a1 < a0) a1 += 360f;
        int alpha = Math.max(0x55, Math.min(0xEE, (int) (0x50 + glow * 0x90)));
        int col = (alpha << 24) | (color & 0x00FFFFFF);
        for (float a = a0; a <= a1; a += 0.9f) {
            double rad = Math.toRadians(a);
            int rr = (int) (midR * scale);
            int px = cx + (int) (Math.cos(rad) * rr);
            int py = cy + (int) (Math.sin(rad) * rr);
            if (Math.hypot(px - cx, py - cy) > R - 2) continue;
            c.blend(px, py, col);
        }
        double inner = span.minRange * scale;
        double outer = span.maxRange * scale;
        double midA = Math.toRadians((a0 + a1) * 0.5);
        c.blendLine(cx + (int) (Math.cos(midA) * inner), cy + (int) (Math.sin(midA) * inner),
                cx + (int) (Math.cos(midA) * outer), cy + (int) (Math.sin(midA) * outer), col);
    }

    private static void drawSeaClutter(PixelCanvas c, int cx, int cy, int R, int seed, long now) {
        int n = Math.min(36, R / 4);
        for (int i = 0; i < n; i++) {
            int h = seed * 31 + i * 1315423911;
            double a = ((h >>> 1) & 0xFFFF) / 65535.0 * Math.PI * 2;
            double rFrac = 0.15 + (((h >>> 16) & 0xFF) / 255.0) * 0.78;
            int rr = (int) (R * rFrac);
            int px = cx + (int) (Math.cos(a) * rr);
            int py = cy + (int) (Math.sin(a) * rr);
            int flicker = (int) ((now / 180 + i * 7) % 5);
            int a8 = 0x10 + flicker * 3;
            c.blend(px, py, (a8 << 24) | 0x3CFF6A);
        }
    }

    private static void drawVelocityStub(PixelCanvas c, int px, int py, ShipScanResult ship,
                                         double scale, int color) {
        double vx = ship.velocity.x;
        double vz = ship.velocity.z;
        double spd = Math.hypot(vx, vz);
        if (spd < 0.15) return;
        double len = Math.min(22, 4 + spd * scale * 0.35);
        int tx = px + (int) (vx / spd * len);
        int ty = py + (int) (vz / spd * len);
        c.line(px, py, tx, ty, 0xFF000000 | (color & 0x00FFFFFF));
        c.fill(tx - 1, ty - 1, tx + 2, ty + 2, color);
    }

    private static void drawSectorFill(PixelCanvas c, int cx, int cy, int R, float center, float half) {
        drawTwsSector(c, cx, cy, R, center, half);
    }

    private static void drawPrfRings(PixelCanvas c, int cx, int cy, int R, int radius,
                                    RadarBand band, boolean stt) {
        if (radius < 40) return;
        float u = com.yourname.radaraddon.sensor.RadarKernel.unambRange(
                com.yourname.radaraddon.radar.SensorScanOps.prfHz(band, stt));
        if (u < 40f) return;
        for (int k = 1; k <= 4; k++) {
            float rr = u * k;
            if (rr >= radius * 0.98f) break;
            int pix = Math.max(4, (int) Math.round(R * (rr / (double) radius)));
            PpiFx.dashedCircle(c, cx, cy, pix, 0x883CFFFF, 4, 3);
            if (k == 1) {
                PpiText.drawTiny(c, "Rua", cx + 4, cy - pix + 2, 0xFF88EEFF);
            }
        }
    }

    private static void paintStandby(PixelCanvas c, int cx, int cy, int R, int pad, int scope, String msg) {
        PpiFx.drawDisk(c, cx, cy, R, C_DISK_EDGE, C_DISK, C_DISK_CORE);
        PpiFx.drawRim(c, cx, cy, R, C_MUTED);
        PpiFx.dashedCircle(c, cx, cy, R / 3, 0x443CFF9A, 5, 5);
        PpiText.drawCentered(c, msg, cx, cy - 4, C_TEXT);
        PpiFx.drawCrt(c, pad, scope, System.currentTimeMillis(), C_MUTED);
    }

    private static int resolveScanAngle(SensorFeedCache.SearchFeed f) {
        Minecraft mc = Minecraft.getInstance();
        long t = mc.level != null ? mc.level.getGameTime() : 0;
        float pt = mc.getFrameTime();
        if (f.mode == SearchRadarBlockEntity.RadarMode.TWS) {
            return Math.round(com.yourname.radaraddon.radar.RadarAntennaMotion.liveInSector(
                    mc.level, f.pos, f.scanAngle, SearchRadarBlockEntity.TWS_HALF_ANGLE, f.scanAngle, pt));
        }
        float live = com.yourname.radaraddon.radar.RadarAntennaMotion.liveOrPacket(mc.level, f.pos, Float.NaN, pt);
        if (!Float.isNaN(live)) return Math.round(live);
        if (guiNarrow) {
            return Math.round(com.yourname.radaraddon.radar.RadarAntennaMotion.sectorHeading(
                    (float) guiNarrowAngle, (float) NARROW_HALF, t));
        }
        return Math.round(com.yourname.radaraddon.radar.RadarAntennaMotion.spinHeading(t));
    }

    private static double normalize(double a) {
        while (a > 180) a -= 360;
        while (a < -180) a += 360;
        return a;
    }

    private static void drawLabelCentered(PixelCanvas c, String text, int cx, int y, int color) {
        PpiText.drawCentered(c, text, cx, y, color);
    }

    private static void drawLabel(PixelCanvas c, String text, int x, int y, int color) {
        PpiText.drawTiny(c, text, x, y, color);
    }
}
