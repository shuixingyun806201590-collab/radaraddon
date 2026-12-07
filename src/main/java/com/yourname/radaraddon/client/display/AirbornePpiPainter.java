package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.AirborneMissileTrack;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneScanRaster;
import com.yourname.radaraddon.radar.AirborneScanSchedule;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Shared airborne-radar PPI for wall SensorDisplay and AirborneRadarScreen.
 */
public final class AirbornePpiPainter {

    private static final int C_BG = 0xFF040810;
    private static final int C_DISK = 0xFF081828;
    private static final int C_GRID = 0xFF1A3A2A;
    private static final int C_RING = 0xFF336688;
    private static final int C_ACCENT = 0xFF00E5FF;
    private static final int C_CYAN = 0xFF00E5FF;
    private static final int C_TEXT = 0xFFB8FFD0;
    private static final int C_WARN = 0xFFFF6644;
    private static final int C_DEGRADED = 0xFFFFB84A;
    private static final int C_LOCKED = 0xFFFFEE44;
    private static final int C_MISSILE = 0xFFFF4444;
    private static final int C_FRIEND = 0xFF3D8BFF;
    private static final java.util.Map<net.minecraft.core.BlockPos, Float> LAST_HDG = new java.util.concurrent.ConcurrentHashMap<>();

    private AirbornePpiPainter() {}

    /** 断线/退档：BlockPos 键在新存档无意义，全部丢弃。 */
    public static void clearAll() {
        LAST_HDG.clear();
    }

    public static void paint(PixelCanvas c, SensorFeedCache.AirborneFeed f) {
        paint(c, f, false);
    }

    public static void paint(PixelCanvas c, SensorFeedCache.AirborneFeed f, boolean hudGlass) {
        PpiText.begin(c);
        int size = c.size;
        int pad = Math.max(4, size / 40);
        int scope = size - pad * 2;
        int cx = pad + scope / 2;
        int cy = pad + scope / 2;
        int R = scope / 2 - 4;
        int hudH = PpiText.lineHeight() + 6;

        c.clear(hudGlass ? 0x00000000 : C_BG);
        if (!hudGlass) PpiFx.drawBezel(c, pad, scope, C_ACCENT);

        if (f == null) {
            paintStandby(c, cx, cy, R, "NO SIGNAL", hudGlass);
            return;
        }
        if (!f.powered) {
            paintStandby(c, cx, cy, R, "OFF", hudGlass);
            return;
        }
        if (f.aesa) {
            paintAesa(c, f, hudGlass);
            return;
        }

        long now = System.currentTimeMillis();
        if (!hudGlass) {
            PpiFx.drawDisk(c, cx, cy, R, 0xFF040C18, C_DISK, 0xFF0A2038);
        }
        PpiFx.drawRim(c, cx, cy, R, hudGlass ? C_ACCENT : C_ACCENT);
        if (PpiDetail.current().azimuthTicks()) {
            PpiFx.drawAzimuthTicks(c, cx, cy, R, 0x6600E5FF);
        }

        Minecraft mc = Minecraft.getInstance();
        float ownHdg = AirbornePpiGeom.ownHeadingDeg(mc.level, f.pos);
        double range = AirbornePpiGeom.rangeMeters(f);
        int[] ringM = range >= 6000 ? new int[]{2000, 4000, 6000}
                : range >= 3000 ? new int[]{1000, 2000, 3000}
                : new int[]{(int) (range * 0.25), (int) (range * 0.5), (int) (range * 0.75)};
        for (int ring : ringM) {
            if (ring <= 0 || ring >= range) continue;
            PpiFx.dashedCircle(c, cx, cy, (int) (ring / range * R), 0x4400E5FF, 5, 4);
            PpiText.drawTiny(c, ring >= 1000 ? (ring / 1000) + "K" : Integer.toString(ring),
                    cx + 4, cy - (int) (ring / range * R) + 2, C_GRID);
        }
        c.circle(cx, cy, R - 2, C_GRID);
        boolean stt = f.mode == AirborneRadarBlockEntity.AirborneMode.STT;
        float unamb = com.yourname.radaraddon.sensor.RadarKernel.unambRange(
                com.yourname.radaraddon.radar.SensorScanOps.prfHz(com.yourname.radaraddon.RadarBand.X, stt));
        if (unamb >= 40f) {
            for (int k = 1; k <= 4; k++) {
                float rr = unamb * k;
                if (rr >= range * 0.98) break;
                int pix = Math.max(4, (int) Math.round(rr / range * R));
                PpiFx.dashedCircle(c, cx, cy, pix, 0x8800E5FF, 4, 3);
                if (k == 1) {
                    PpiText.drawTiny(c, "Rua", cx + 4, cy - pix + 2, C_ACCENT);
                }
            }
        }
        PpiFx.drawCrosshair(c, cx, cy, R, 0x4400E5FF);
        float look = mc.player != null ? PpiFx.playerYawToPpiHeading(mc.player.getYRot()) : ownHdg;
        PpiFx.drawHeadingArrow(c, cx, cy, 270f, 0xFF6688AA, 10);
        PpiFx.drawHeadingArrow(c, cx, cy, AirbornePpiGeom.worldToDisplayAngle(look, ownHdg), C_ACCENT, 15);
        if (!hudGlass && PpiDetail.current().noise()) {
            PpiFx.drawNoise(c, cx, cy, R, pad, scope, now / 60, 80, C_ACCENT);
        }

        double scale = R / range;
        int[] xy = new int[2];
        int scanAngle = resolveScanAngle(f);
        float dispScan = AirbornePpiGeom.worldToDisplayAngle(scanAngle, ownHdg);
        float rate = com.yourname.radaraddon.radar.RadarAntennaMotion.liveRateDegPerTick(mc.level, f.pos);
        float trailAbs = f.mode == AirborneRadarBlockEntity.AirborneMode.SCR ? 40f
                : (f.mode == AirborneRadarBlockEntity.AirborneMode.STT ? 8f : 68f);
        trailAbs = com.yourname.radaraddon.radar.RadarAntennaMotion.trailForRate(trailAbs, rate);
        float prev = LAST_HDG.getOrDefault(f.pos, Float.NaN);
        float signed = Float.isNaN(prev) ? trailAbs
                : com.yourname.radaraddon.radar.RadarAntennaMotion.signedTrail(dispScan, prev, trailAbs);
        LAST_HDG.put(f.pos.immutable(), dispScan);
        if (f.scan.rfReady && f.mode == AirborneRadarBlockEntity.AirborneMode.STT) {
            double ang = Math.toRadians(dispScan);
            c.line(cx, cy, cx + (int) (R * Math.cos(ang)), cy + (int) (R * Math.sin(ang)), 0xAAFFEE44);
        } else if (f.scan.rfReady) {
            PpiFx.drawSweepFan(c, cx, cy, R - 2, dispScan, signed, C_ACCENT);
        }

        if (f.scan.profileId >= 3 && f.mode == AirborneRadarBlockEntity.AirborneMode.TWS) {
            float center = AirbornePpiGeom.scanAzCenter(f, ownHdg);
            int half = AirbornePpiGeom.scanAzHalf(f);
            for (int side = -1; side <= 1; side += 2) {
                double edge = Math.toRadians(AirbornePpiGeom.worldToDisplayAngle(center + side * half, ownHdg));
                c.line(cx, cy, cx + (int) (R * Math.cos(edge)), cy + (int) (R * Math.sin(edge)), 0x6600E5FF);
            }
        }

        if (f.mode == AirborneRadarBlockEntity.AirborneMode.SCR) {
            float left = AirbornePpiGeom.worldToDisplayAngle(f.scrScanAngle - 20f, ownHdg);
            float right = AirbornePpiGeom.worldToDisplayAngle(f.scrScanAngle + 20f, ownHdg);
            double a0 = Math.toRadians(left);
            double a1 = Math.toRadians(right);
            c.line(cx, cy, cx + (int) (R * Math.cos(a0)), cy + (int) (R * Math.sin(a0)), 0x6600E5FF);
            c.line(cx, cy, cx + (int) (R * Math.cos(a1)), cy + (int) (R * Math.sin(a1)), 0x6600E5FF);
            // BMS-style antenna tilt cursor
            float tilt = AirbornePpiGeom.worldToDisplayAngle(f.scrScanAngle, ownHdg);
            double at = Math.toRadians(tilt);
            int tx = cx + (int) ((R - 10) * Math.cos(at));
            int ty = cy + (int) ((R - 10) * Math.sin(at));
            c.fill(tx - 2, ty - 2, tx + 3, ty + 3, 0xFFFFEE44);
            PpiText.drawTiny(c, f.lookDown ? "LD" : "EL", tx - 6, ty - 10, C_LOCKED);
        }

        drawAirClutter(c, cx, cy, R, range, f, ownHdg);

        int contactN = 0;
        for (AirborneRadarTarget t : f.targets) {
            if (t.shipId() == 0L && !t.iffFriend()) continue;
            float confidenceAlpha = AirborneContactView.opacity(t, f, now);
            if (confidenceAlpha <= 0.01f) continue;
            Vec3 displayPos = AirborneContactView.position(t, f, now);
            if (displayPos == null) continue;
            boolean degraded = AirborneContactView.degraded(t, f);
            if (f.mode == AirborneRadarBlockEntity.AirborneMode.STT
                    && f.primaryLockedId != 0 && t.shipId() != f.primaryLockedId) {
                continue;
            }
            double relX = displayPos.x - f.radarPos.x;
            double relZ = displayPos.z - f.radarPos.z;
            if (!AirbornePpiGeom.inPpiView(f, t.shipId(), relX, relZ, ownHdg)) continue;
            var span = degraded ? null : airborneSpan(f, t.shipId());
            AirbornePpiGeom.toPixels(relX, relZ, ownHdg, scale, cx, cy, xy);
            int px = xy[0];
            int py = xy[1];
            if (Math.hypot(px - cx, py - cy) > R) continue;
            contactN++;

            float[] uv = AirbornePpiGeom.toUv(relX, relZ, ownHdg, range);
            if (!degraded) PpiTrailStore.push(f.pos, t.shipId(), uv[0], uv[1]);
            if (!degraded && PpiDetail.current().softGlow()) {
                PpiFx.drawTrail(c, cx, cy, R, PpiTrailStore.getTrail(f.pos, t.shipId()), C_ACCENT);
            }

            boolean selected = t.shipId() == SensorDisplayClientInteract.selectedShipId;
            boolean eo = AirborneScopeMarks.eo(f.scan.eoLockId, t);
            int mark = AirborneScopeMarks.kind(t, f.primaryLockedId, f.lockedShipIds, selected, false,
                    eo || AirborneContactView.hms(t, f),
                    AirborneContactView.stable(t, f));
            if (mark == AirborneScopeMarks.SKIP) continue;
            int col = mark == AirborneScopeMarks.FRIEND ? C_FRIEND : C_LOCKED;
            if (mark == AirborneScopeMarks.BAR || mark == AirborneScopeMarks.SELECT) col = C_CYAN;
            if (degraded) col = C_DEGRADED;
            col = AirborneContactView.pixelColor(col, confidenceAlpha);
            AirborneScopeMarks.pixel(c, px, py, mark, col);
            if (degraded || selected || t.shipId() == f.primaryLockedId)
                PpiText.drawTiny(c, AirborneContactView.label(t, f), px + 7, py + 8, col);
            if (eo) PpiText.drawTiny(c, "EO", px + 7, py + 2, col);
            if (AirborneScopeMarks.inertialOn(f.missiles, t.shipId())) {
                AirborneScopeMarks.pixelIog(c, px, py, col);
            }
            if (t.shipId() == f.primaryLockedId) {
                c.line(cx, cy, px, py, col);
                Vec3 own = AirborneScopeMarks.ownVel(mc.level, f.pos);
                AirborneScopeMarks.pixelLockReadout(c, px, py,
                        AirborneScopeMarks.rangeText(t.distance()),
                        AirborneScopeMarks.vcText(f.radarPos, own, t.pos(), t.vel()),
                        col);
            }
            if (span != null && Math.abs(span.maxAz - span.minAz) > 1.2f) {
                drawAirSpan(c, cx, cy, R, range, span, ownHdg, col);
            }
            int hook = hookNumber(f, t.shipId());
            if (hook > 0) {
                PpiText.drawTiny(c, String.valueOf(hook), px - 2, py + 6, C_TEXT);
            }
            if (t.trackState() != AirborneContactStyle.FROZEN)
                drawVelocityStub(c, px, py, t.vel().x, t.vel().z, ownHdg, scale, col);
        }
        PpiTrailStore.prune(f.pos);

        boolean jammed = false;
        for (AirborneRadarTarget t : f.targets) {
            if (t.jammed()) {
                jammed = true;
                break;
            }
        }
        if (jammed) {
            PpiFx.drawJamSnow(c, cx, cy, R, now);
        }

        for (AirborneMissileTrack m : f.missiles) {
            double relX = m.pos().x - f.radarPos.x;
            double relZ = m.pos().z - f.radarPos.z;
            AirbornePpiGeom.toPixels(relX, relZ, ownHdg, scale, cx, cy, xy);
            int px = xy[0];
            int py = xy[1];
            if (Math.hypot(px - cx, py - cy) > R) continue;
            paintMissile(c, f, m, ownHdg, scale, px, py, cx, cy, R, false, 0f, 0f);
        }

        if (!hudGlass) PpiFx.drawCrt(c, pad, scope, now, C_ACCENT);
        if (!hudGlass) c.fill(pad, pad, pad + scope, pad + hudH, 0xAA040810);
        String air = AirborneContactView.shortStatus(f);
        if (f.thunderNoise) air += " STORM";
        else if (f.raining) air += " RAIN";
        else if (f.ducting) air += " DUCT";
        else if (f.lookDown) air += " LD";
        PpiText.draw(c, air, pad + 4, pad + 3, C_ACCENT);
        String rngLab = range >= 1000 ? String.format("%.0fKM", range / 1000.0) : String.format("%.0fM", range);
        PpiText.draw(c, rngLab, pad + scope - PpiText.measure(rngLab) - 4, pad + 3, C_TEXT);
        int footY = pad + scope - PpiText.lineHeight() - 3;
        if (!hudGlass) c.fill(pad, footY - 2, pad + scope, pad + scope, 0x88040810);
        PpiText.draw(c, "N " + contactN, pad + 4, footY, C_TEXT);
        if (f.burnThrough) {
            PpiText.draw(c, "BT", pad + scope - PpiText.measure("BT") - 4, footY, C_WARN);
        }
        if (!f.lockedShipIds.isEmpty()) {
            PpiText.draw(c, "LCK " + f.lockedShipIds.size(), pad + 40, footY, C_LOCKED);
        }
        PpiHudFlash.draw(c, pad, scope);
    }

    private static void drawVelocityStub(PixelCanvas c, int px, int py, double vx, double vz,
                                         float ownHdg, double scale, int color) {
        double spd = Math.hypot(vx, vz);
        if (spd < 0.15) return;
        int[] xy = new int[2];
        AirbornePpiGeom.toPixels(vx, vz, ownHdg, 1.0, 0, 0, xy);
        double dx = xy[0];
        double dy = xy[1];
        double lenScr = Math.hypot(dx, dy);
        if (lenScr < 1e-3) return;
        double len = Math.min(22, 4 + spd * scale * 0.35);
        int tx = px + (int) (dx / lenScr * len);
        int ty = py + (int) (dy / lenScr * len);
        c.line(px, py, tx, ty, 0xFF000000 | (color & 0x00FFFFFF));
        c.fill(tx - 1, ty - 1, tx + 2, ty + 2, color);
    }

    private static int hookNumber(SensorFeedCache.AirborneFeed f, long shipId) {
        if (f.candidates == null || f.candidates.isEmpty()) return 0;
        int i = f.candidates.indexOf(shipId);
        return (i >= 0 && i < 8) ? i + 1 : 0;
    }

    private static void paintAesa(PixelCanvas c, SensorFeedCache.AirborneFeed f, boolean hudGlass) {
        AirbornePpiGeom.AesaFan fan = AirbornePpiGeom.aesaFan(c.size,AirbornePpiGeom.scanAzHalf(f));
        int pad = fan.pad();
        int scope = fan.scope();
        int ox = fan.ox();
        int oy = fan.oy();
        int fanR = fan.fanR();
        float fovHalf = AirbornePpiGeom.scanAzHalf(f);
        float beamHalf = f.mode == AirborneRadarBlockEntity.AirborneMode.STT ? 8f
                : (f.mode == AirborneRadarBlockEntity.AirborneMode.SCR ? 25f : fovHalf);
        Minecraft mc = Minecraft.getInstance();
        float ownHdg = AirbornePpiGeom.ownHeadingDeg(mc.level, f.pos);
        float nose = AirbornePpiGeom.worldToDisplayAngle(AirbornePpiGeom.scanAzCenter(f, ownHdg), ownHdg);
        double range = AirbornePpiGeom.rangeMeters(f);
        long now = System.currentTimeMillis();

        if (!hudGlass) PpiFx.drawBezel(c, pad, scope, C_ACCENT);
        if (!hudGlass) c.fill(pad, pad, pad + scope, pad + scope, C_BG);
        float a0 = nose - fovHalf;
        float a1 = nose + fovHalf;
        float beamCenter = nose;
        float ring0 = a0;
        float ring1 = a1;
        if (f.mode == AirborneRadarBlockEntity.AirborneMode.STT
                || f.mode == AirborneRadarBlockEntity.AirborneMode.SCR) {
            ring0 = beamCenter - beamHalf;
            ring1 = beamCenter + beamHalf;
            float o0 = PpiFx.wrapDeg(ring0 - nose);
            float o1 = PpiFx.wrapDeg(ring1 - nose);
            if (o0 > o1) {
                float swap = o0;
                o0 = o1;
                o1 = swap;
            }
            if (o0 < -fovHalf) o0 = -fovHalf;
            if (o1 > fovHalf) o1 = fovHalf;
            if (o0 > o1) {
                o0 = 0f;
                o1 = 0f;
            }
            ring0 = nose + o0;
            ring1 = nose + o1;
        }
        fillFan(c, ox, oy, fanR, a0, a1, 0x1800E5FF);
        if (f.mode == AirborneRadarBlockEntity.AirborneMode.STT) {
            fillFan(c, ox, oy, fanR, ring0, ring1, 0x2800E5FF);
        }
        for (int i = 0; i <= 8; i++) {
            float a = ring0 + (ring1 - ring0) * (i / 8f);
            double rad = Math.toRadians(a);
            int x = ox + (int) (fanR * Math.cos(rad));
            int y = oy + (int) (fanR * Math.sin(rad));
            c.line(ox, oy, x, y, 0x2800E5FF);
        }
        int[] ringM = range >= 6000 ? new int[]{2000, 4000, 6000}
                : range >= 3000 ? new int[]{1000, 2000, 3000}
                : new int[]{(int) (range * 0.25), (int) (range * 0.5), (int) (range * 0.75)};
        for (int ring : ringM) {
            if (ring <= 0 || ring >= range) continue;
            int rr = (int) (ring / range * fanR);
            arc(c, ox, oy, rr, ring0, ring1, 0x66336688);
            PpiText.drawTiny(c, ring >= 1000 ? (ring / 1000) + "k" : Integer.toString(ring),
                    ox + 4, oy - rr - 2, C_TEXT);
        }
        arc(c, ox, oy, fanR, a0, a1, C_ACCENT);
        double e0 = Math.toRadians(a0);
        double e1 = Math.toRadians(a1);
        c.line(ox, oy, ox + (int) (fanR * Math.cos(e0)), oy + (int) (fanR * Math.sin(e0)), C_ACCENT);
        c.line(ox, oy, ox + (int) (fanR * Math.cos(e1)), oy + (int) (fanR * Math.sin(e1)), C_ACCENT);
        double boreRad = Math.toRadians(nose);
        c.line(ox, oy, ox + (int) (fanR * Math.cos(boreRad)), oy + (int) (fanR * Math.sin(boreRad)), 0x446688AA);

        int fingers = 7;
        for (int i = 0; i < fingers; i++) {
            float a = (f.mode == AirborneRadarBlockEntity.AirborneMode.TWS)
                    ? a0 + (a1 - a0) * (i / (float) (fingers - 1))
                    : ring0 + (ring1 - ring0) * (i / (float) (fingers - 1));
            double rad = Math.toRadians(a);
            int col = i == fingers / 2 ? 0x6600E5FF : 0x330088AA;
            c.line(ox, oy, ox + (int) (fanR * Math.cos(rad)), oy + (int) (fanR * Math.sin(rad)), col);
        }
        if (f.scan.rfReady) {
            float sweep = AirbornePpiGeom.worldToDisplayAngle(resolveScanAngle(f), ownHdg);
            if (Math.abs(PpiFx.wrapDeg(sweep - nose)) <= fovHalf + 1f) {
                double rad = Math.toRadians(sweep);
                c.line(ox, oy, ox + (int) (fanR * Math.cos(rad)), oy + (int) (fanR * Math.sin(rad)), C_ACCENT);
            }
        }

        c.fill(ox - 3, oy - 1, ox + 4, oy + 3, 0xFFD0E8FF);
        c.line(ox, oy, ox, oy - 6, 0xFFD0E8FF);
        drawAirClutter(c, ox, oy, fanR, range, f, ownHdg);

        double scale = fanR / range;
        int[] xy = new int[2];
        int contactN = 0;
        for (AirborneRadarTarget t : f.targets) {
            if (t.shipId() == 0L && !t.iffFriend()) continue;
            float confidenceAlpha = AirborneContactView.opacity(t, f, now);
            if (confidenceAlpha <= 0.01f) continue;
            Vec3 displayPos = AirborneContactView.position(t, f, now);
            if (displayPos == null) continue;
            boolean degraded = AirborneContactView.degraded(t, f);
            if (f.mode == AirborneRadarBlockEntity.AirborneMode.STT
                    && f.primaryLockedId != 0 && t.shipId() != f.primaryLockedId) {
                continue;
            }
            double relX = displayPos.x - f.radarPos.x;
            double relZ = displayPos.z - f.radarPos.z;
            if (!AirbornePpiGeom.inPpiView(f, t.shipId(), relX, relZ, ownHdg)) continue;
            AirbornePpiGeom.toPixels(relX, relZ, ownHdg, scale, ox, oy, xy);
            int px = xy[0];
            int py = xy[1];
            double dx = px - ox;
            double dy = py - oy;
            if (Math.hypot(dx, dy) > fanR) continue;
            float disp = (float) Math.toDegrees(Math.atan2(dy, dx));
            if (Math.abs(PpiFx.wrapDeg(disp - nose)) > fovHalf + 1f) continue;
            boolean selected = t.shipId() == SensorDisplayClientInteract.selectedShipId;
            boolean eo = AirborneScopeMarks.eo(f.scan.eoLockId, t);
            int mark = AirborneScopeMarks.kind(t, f.primaryLockedId, f.lockedShipIds, selected, false,
                    eo || AirborneContactView.hms(t, f),
                    AirborneContactView.stable(t, f));
            if (mark == AirborneScopeMarks.SKIP) continue;
            contactN++;
            int col = mark == AirborneScopeMarks.FRIEND ? C_FRIEND : C_LOCKED;
            if (mark == AirborneScopeMarks.BAR || mark == AirborneScopeMarks.SELECT) col = C_CYAN;
            if (degraded) col = C_DEGRADED;
            col = AirborneContactView.pixelColor(col, confidenceAlpha);
            AirborneScopeMarks.pixel(c, px, py, mark, col);
            if (degraded || selected || t.shipId() == f.primaryLockedId)
                PpiText.drawTiny(c, AirborneContactView.label(t, f), px + 7, py + 8, col);
            if (eo) PpiText.drawTiny(c, "EO", px + 7, py + 2, col);
            if (AirborneScopeMarks.inertialOn(f.missiles, t.shipId())) {
                AirborneScopeMarks.pixelIog(c, px, py, col);
            }
            if (t.shipId() == f.primaryLockedId) {
                c.line(ox, oy, px, py, col);

                Vec3 own = AirborneScopeMarks.ownVel(mc.level, f.pos);
                AirborneScopeMarks.pixelLockReadout(c, px, py,
                        AirborneScopeMarks.rangeText(t.distance()),
                        AirborneScopeMarks.vcText(f.radarPos, own, t.pos(), t.vel()),
                        col);
            }
            if (t.trackState() != AirborneContactStyle.FROZEN)
                drawVelocityStub(c, px, py, t.vel().x, t.vel().z, ownHdg, scale, col);
        }
        for (AirborneMissileTrack m : f.missiles) {
            double relX = m.pos().x - f.radarPos.x;
            double relZ = m.pos().z - f.radarPos.z;
            AirbornePpiGeom.toPixels(relX, relZ, ownHdg, scale, ox, oy, xy);
            int px = xy[0];
            int py = xy[1];
            if (Math.hypot(px - ox, py - oy) > fanR) continue;
            float disp = (float) Math.toDegrees(Math.atan2(py - oy, px - ox));
            if (Math.abs(PpiFx.wrapDeg(disp - nose)) > fovHalf + 1f) continue;
            paintMissile(c, f, m, ownHdg, scale, px, py, ox, oy, fanR, true, nose, fovHalf);
        }

        boolean aesaJammed = false;
        for (AirborneRadarTarget t : f.targets) {
            if (t.jammed()) {
                aesaJammed = true;
                break;
            }
        }
        if (aesaJammed) {
            PpiFx.drawJamSnow(c, ox, oy, fanR, now);
        }

        if (!hudGlass) PpiFx.drawCrt(c, pad, scope, now, C_ACCENT);
        int hudH = PpiText.lineHeight() + 6;
        if (!hudGlass) c.fill(pad, pad, pad + scope, pad + hudH, 0xAA040810);
        String status = AirborneContactView.shortStatus(f);
        PpiText.draw(c, status, pad + 4, pad + 3, C_ACCENT);
        String rngLab = range >= 1000 ? String.format("%.0fKM", range / 1000.0) : String.format("%.0fM", range);
        PpiText.draw(c, rngLab, pad + scope - PpiText.measure(rngLab) - 4, pad + 3, C_TEXT);
        int footY = pad + scope - PpiText.lineHeight() - 3;
        if (!hudGlass) c.fill(pad, footY - 2, pad + scope, pad + scope, 0x88040810);
        PpiText.draw(c, "N " + contactN, pad + 4, footY, C_TEXT);
        PpiText.draw(c, "FOV " + Math.round(fovHalf * 2f), pad + 40, footY, C_TEXT);
        if (!f.lockedShipIds.isEmpty()) {
            PpiText.draw(c, "LCK " + f.lockedShipIds.size(), pad + 90, footY, C_LOCKED);
        }
        PpiHudFlash.draw(c, pad, scope);
    }

    private static void paintMissile(PixelCanvas c, SensorFeedCache.AirborneFeed f, AirborneMissileTrack m,
                                     float ownHdg, double scale, int px, int py, int ox, int oy, int clipR,
                                     boolean fan, float nose, float fovHalf) {
        int[] dir = new int[2];
        AirbornePpiGeom.toPixels(m.vel().x, m.vel().z, ownHdg, 1.0, 0, 0, dir);
        int col = m.friendly() ? 0xFF44E0C0 : C_MISSILE;
        AirborneScopeMarks.pixelTriangle(c, px, py, dir[0], dir[1], col);
        if (!m.guided() || m.aim() == null || f.radarPos == null) return;
        int[] xy = new int[2];
        AirbornePpiGeom.toPixels(m.aim().x - f.radarPos.x, m.aim().z - f.radarPos.z, ownHdg, scale, ox, oy, xy);
        int ax = xy[0];
        int ay = xy[1];
        double adx = ax - ox;
        double ady = ay - oy;
        double ar = Math.hypot(adx, ady);
        if (ar > clipR && ar > 1.0) {
            ax = ox + (int) Math.round(adx / ar * clipR);
            ay = oy + (int) Math.round(ady / ar * clipR);
        }
        if (fan) {
            float disp = (float) Math.toDegrees(Math.atan2(ay - oy, ax - ox));
            float off = PpiFx.wrapDeg(disp - nose);
            if (Math.abs(off) > fovHalf) {
                float edge = nose + Math.copySign(fovHalf, off);
                double rad = Math.toRadians(edge);
                double rr = Math.min(clipR, Math.max(8.0, Math.hypot(ax - ox, ay - oy)));
                ax = ox + (int) Math.round(Math.cos(rad) * rr);
                ay = oy + (int) Math.round(Math.sin(rad) * rr);
            }
        }
        if (m.seekerActive()) c.line(px, py, ax, ay, col);
        else AirborneScopeMarks.pixelDashed(c, px, py, ax, ay, col);
    }

    private static void fillFan(PixelCanvas c, int ox, int oy, int r, float a0, float a1, int col) {
        int steps = Math.max(24, r / 3);
        for (int i = 0; i <= steps; i++) {
            float a = a0 + (a1 - a0) * (i / (float) steps);
            double rad = Math.toRadians(a);
            int x = ox + (int) (r * Math.cos(rad));
            int y = oy + (int) (r * Math.sin(rad));
            c.blendLine(ox, oy, x, y, col);
        }
    }

    private static void arc(PixelCanvas c, int cx, int cy, int r, float a0, float a1, int col) {
        int steps = Math.max(8, r / 2);
        int px = cx + (int) (r * Math.cos(Math.toRadians(a0)));
        int py = cy + (int) (r * Math.sin(Math.toRadians(a0)));
        for (int i = 1; i <= steps; i++) {
            float a = a0 + (a1 - a0) * (i / (float) steps);
            int x = cx + (int) (r * Math.cos(Math.toRadians(a)));
            int y = cy + (int) (r * Math.sin(Math.toRadians(a)));
            c.line(px, py, x, y, col);
            px = x;
            py = y;
        }
    }

    private static void paintStandby(PixelCanvas c, int cx, int cy, int R, String msg, boolean hudGlass) {
        if (!hudGlass) {
            PpiFx.drawDisk(c, cx, cy, R, 0xFF040C18, C_DISK, 0xFF0A2038);
        }
        PpiFx.drawRim(c, cx, cy, R, C_RING);
        PpiText.drawCentered(c, msg, cx, cy - 2, C_TEXT);
    }

    private static int resolveScanAngle(SensorFeedCache.AirborneFeed f) {
        Minecraft mc = Minecraft.getInstance();
        long t = mc.level != null ? mc.level.getGameTime() : 0;
        float pt = mc.getFrameTime();
        if (f.scan != null && Float.isFinite(f.scan.volAzWorld)) {
            int dwell = AirborneRadarProfile.fromId(f.scan.profileId).dwellTicks;
            double scanTick = t + pt + f.scan.stagger;
            if (f.scan.interleaved && !f.scan.following) scanTick = AirborneScanSchedule.searchTick(scanTick, dwell);
            float[] beam = AirborneScanRaster.beamAt(scanTick, f.scan.volAzHalf, f.scan.volElHalf, dwell);
            return Math.round(f.scan.volAzWorld + beam[0]);
        }
        if (f.mode == AirborneRadarBlockEntity.AirborneMode.SCR) {
            return Math.round(com.yourname.radaraddon.radar.RadarAntennaMotion.liveInSector(
                    mc.level, f.pos, f.scrScanAngle, 20f, f.scrScanAngle, pt));
        }
        if (f.mode == AirborneRadarBlockEntity.AirborneMode.STT) {
            return Math.round(AirbornePpiGeom.scanAzCenter(f, AirbornePpiGeom.ownHeadingDeg(mc.level, f.pos)));
        }
        float live = com.yourname.radaraddon.radar.RadarAntennaMotion.liveOrPacket(mc.level, f.pos, Float.NaN, pt);
        if (!Float.isNaN(live)) return Math.round(live);
        return Math.round(com.yourname.radaraddon.radar.RadarAntennaMotion.spinHeading(t));
    }

    private static void drawSweepTrail(PixelCanvas c, int cx, int cy, int R, int scanAngle, int baseRgb) {
        int rgb = baseRgb & 0x00FFFFFF;
        for (int a = 0; a < 40; a++) {
            double ang = Math.toRadians(scanAngle - a);
            int alpha = (40 - a) * 3;
            int col = (Math.min(255, alpha) << 24) | rgb;
            c.line(cx, cy, cx + (int) (R * Math.cos(ang)), cy + (int) (R * Math.sin(ang)), col);
        }
    }

    private static void drawSectorEdges(PixelCanvas c, int cx, int cy, int R, float centerDeg, float halfWidth, int col) {
        for (float edge : new float[]{centerDeg - halfWidth, centerDeg + halfWidth}) {
            double ang = Math.toRadians(edge);
            c.line(cx, cy, cx + (int) (R * Math.cos(ang)), cy + (int) (R * Math.sin(ang)), col);
        }
    }

    private static void drawLabelCentered(PixelCanvas c, String text, int cx, int y, int color) {
        int w = text.length() * 4 - 1;
        drawLabel(c, text, cx - w / 2, y, color);
    }

    private static void drawLabel(PixelCanvas c, String text, int x, int y, int color) {
        int cx = x;
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toUpperCase(text.charAt(i));
            int[] glyph = glyph(ch);
            for (int row = 0; row < 5; row++) {
                int bits = glyph[row];
                for (int col = 0; col < 3; col++) {
                    if (((bits >> (2 - col)) & 1) != 0) c.set(cx + col, y + row, color);
                }
            }
            cx += 4;
        }
    }

    private static int[] glyph(char ch) {
        return switch (ch) {
            case 'A' -> new int[]{2, 5, 7, 5, 5};
            case 'B' -> new int[]{6, 5, 6, 5, 6};
            case 'C' -> new int[]{3, 4, 4, 4, 3};
            case 'D' -> new int[]{6, 5, 5, 5, 6};
            case 'E' -> new int[]{7, 4, 6, 4, 7};
            case 'F' -> new int[]{7, 4, 6, 4, 4};
            case 'G' -> new int[]{3, 4, 5, 5, 3};
            case 'H' -> new int[]{5, 5, 7, 5, 5};
            case 'I' -> new int[]{7, 2, 2, 2, 7};
            case 'J' -> new int[]{7, 1, 1, 5, 2};
            case 'K' -> new int[]{5, 5, 6, 5, 5};
            case 'L' -> new int[]{4, 4, 4, 4, 7};
            case 'M' -> new int[]{5, 7, 5, 5, 5};
            case 'N' -> new int[]{5, 7, 7, 5, 5};
            case 'O' -> new int[]{2, 5, 5, 5, 2};
            case 'P' -> new int[]{6, 5, 6, 4, 4};
            case 'Q' -> new int[]{2, 5, 5, 7, 2};
            case 'R' -> new int[]{6, 5, 6, 5, 5};
            case 'S' -> new int[]{3, 4, 2, 1, 6};
            case 'T' -> new int[]{7, 2, 2, 2, 2};
            case 'U' -> new int[]{5, 5, 5, 5, 7};
            case 'V' -> new int[]{5, 5, 5, 5, 2};
            case 'W' -> new int[]{5, 5, 5, 7, 5};
            case 'X' -> new int[]{5, 5, 2, 5, 5};
            case 'Y' -> new int[]{5, 5, 2, 2, 2};
            case 'Z' -> new int[]{7, 1, 2, 4, 7};
            case '0' -> new int[]{7, 5, 5, 5, 7};
            case '1' -> new int[]{2, 6, 2, 2, 7};
            case '2' -> new int[]{7, 1, 7, 4, 7};
            case '3' -> new int[]{7, 1, 3, 1, 7};
            case '4' -> new int[]{5, 5, 7, 1, 1};
            case '5' -> new int[]{7, 4, 7, 1, 7};
            case '6' -> new int[]{7, 4, 7, 5, 7};
            case '7' -> new int[]{7, 1, 2, 2, 2};
            case '8' -> new int[]{7, 5, 7, 5, 7};
            case '9' -> new int[]{7, 5, 7, 1, 7};
            case ' ' -> new int[]{0, 0, 0, 0, 0};
            case '-' -> new int[]{0, 0, 7, 0, 0};
            default -> new int[]{7, 5, 5, 5, 7};
        };
    }

    private static com.yourname.radaraddon.sensor.RadarSpan airborneSpan(SensorFeedCache.AirborneFeed f, long id) {
        if (f.spans == null) return null;
        for (var s : f.spans) {
            if (s != null && s.shipId == id) return s;
        }
        return null;
    }

    private static void drawAirClutter(PixelCanvas c, int cx, int cy, int R, double range,
                                       SensorFeedCache.AirborneFeed f, float ownHdg) {
        if (f == null || f.clutter == null || f.clutter.isEmpty()) return;
        int[] xy = new int[2];
        double scale = R / Math.max(1.0, range);
        boolean narrow = f.mode == AirborneRadarBlockEntity.AirborneMode.SCR
                || f.mode == AirborneRadarBlockEntity.AirborneMode.STT;
        float beam = f.mode == AirborneRadarBlockEntity.AirborneMode.STT ? 8f : 25f;
        float center = AirbornePpiGeom.scanAzCenter(f, ownHdg);
        for (var s : f.clutter) {
            double az = (s.az() + 0.5) * (360.0 / com.yourname.radaraddon.sensor.ClutterSample.AZ_BINS);
            if (narrow && Math.abs(PpiFx.wrapDeg((float) az - center)) > beam) continue;
            double rng = (s.rng() + 0.5) / com.yourname.radaraddon.sensor.ClutterSample.RNG_BINS * range;
            double relX = Math.cos(Math.toRadians(az)) * rng;
            double relZ = Math.sin(Math.toRadians(az)) * rng;
            if (!AirbornePpiGeom.inPpiSector(f, relX, relZ, ownHdg)) continue;
            AirbornePpiGeom.toPixels(relX, relZ, ownHdg, scale, cx, cy, xy);
            if (Math.hypot(xy[0] - cx, xy[1] - cy) > R - 2) continue;
            int a = Math.max(0x12, Math.min(0x66, s.pwr() / 3));
            c.blend(xy[0], xy[1], (a << 24) | (f.lookDown ? 0xAA8866 : 0x00E5FF));
        }
    }

    private static void drawAirSpan(PixelCanvas c, int cx, int cy, int R, double range,
                                    com.yourname.radaraddon.sensor.RadarSpan span, float ownHdg, int color) {
        int[] xy = new int[2];
        double scale = R / Math.max(1.0, range);
        float a0 = span.minAz, a1 = span.maxAz;
        if (a1 < a0) a1 += 360f;
        double midR = 0.5 * (span.minRange + span.maxRange);
        int col = (0x99 << 24) | (color & 0x00FFFFFF);
        for (float a = a0; a <= a1; a += 1.2f) {
            double rad = Math.toRadians(a);
            double relX = Math.cos(rad) * midR;
            double relZ = Math.sin(rad) * midR;
            AirbornePpiGeom.toPixels(relX, relZ, ownHdg, scale, cx, cy, xy);
            if (Math.hypot(xy[0] - cx, xy[1] - cy) > R - 2) continue;
            c.blend(xy[0], xy[1], col);
        }
    }
}
