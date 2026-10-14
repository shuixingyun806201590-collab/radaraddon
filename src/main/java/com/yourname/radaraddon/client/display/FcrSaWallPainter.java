package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.network.FcrSaContact;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 墙屏火控态势 PPI：真实相对坐标、队列、来袭、本舰艏向、我方弹迹。
 * 量程 AUTO；CPA 圈不画（数字在 GUI 左栏）。
 */
public final class FcrSaWallPainter {

    private static final int C_PHOS = 0xFF3CFF6A;
    private static final int C_MUTED = 0xFF4A7058;
    private static final int C_AMBER = 0xFFE8A830;
    private static final int C_WARN = 0xFFFF6040;
    private static final int C_FRIEND = 0xFF00F4FF;
    private static final int C_RING = 0x5530A050;
    private static final Map<BlockPos, ArrayDeque<float[]>> GLOW = new ConcurrentHashMap<>();

    private FcrSaWallPainter() {}

    /** 断线/退档：BlockPos 键在新存档无意义，全部丢弃。 */
    public static void clearAll() {
        GLOW.clear();
    }

    public static void paint(PixelCanvas c, int x, int y, int size, SensorFeedCache.TrackingFeed f) {
        if (c == null || size < 24) return;
        int cx = x + size / 2;
        int cy = y + size / 2;
        int R = size / 2 - 2;
        c.fill(x, y, x + size, y + size, 0xFF020805);
        frame(c, x, y, size, size, 0xFF1A8038);

        if (f == null) {
            PpiText.drawTiny(c, "NO SIGNAL", cx - 18, cy - 2, C_PHOS);
            return;
        }

        Vec3 lockedRel = lockedRel(f);
        Collection<FcrStrikeTrack> strikes = SensorFeedCache.strikes(f.pos);
        double dispR = autoRange(f, lockedRel, strikes);
        double scale = R / Math.max(1.0, dispR);

        for (int pct : new int[]{25, 50, 75, 100}) {
            int rr = Math.max(2, R * pct / 100);
            c.circle(cx, cy, rr, C_RING);
            if (size >= 90 && pct < 100) {
                PpiText.drawTiny(c, RadarWorkstationUi.formatRange(dispR * pct / 100.0),
                        cx + 3, cy - rr - 4, C_MUTED);
            }
        }
        c.vLine(cx, cy - R + 2, cy + R - 2, 0x4430A050);
        c.hLine(cx - R + 2, cx + R - 2, cy, 0x4430A050);

        for (int deg = 0; deg < 360; deg += 10) {
            boolean major = deg % 30 == 0;
            double rad = Math.toRadians(deg);
            int outer = R - 1;
            int inner = R - (major ? 7 : 3);
            c.line(cx + (int) (Math.cos(rad) * outer), cy + (int) (Math.sin(rad) * outer),
                    cx + (int) (Math.cos(rad) * inner), cy + (int) (Math.sin(rad) * inner),
                    major ? 0xAA3CFF6A : 0x4430A050);
        }
        if (size >= 80) {
            String[] card = {"E", "S", "W", "N"};
            int[] degs = {0, 90, 180, 270};
            for (int i = 0; i < 4; i++) {
                double rad = Math.toRadians(degs[i]);
                int lx = cx + (int) (Math.cos(rad) * (R - 12)) - 2;
                int ly = cy + (int) (Math.sin(rad) * (R - 12)) - 2;
                PpiText.drawTiny(c, card[i], lx, ly, C_MUTED);
            }
        }

        double fovHalf = 15.0;
        float beam = f.lockedShipId != 0
                ? com.yourname.radaraddon.radar.RadarAntennaMotion.bearingOf(lockedRel, (float) f.antennaAngle)
                : com.yourname.radaraddon.radar.RadarAntennaMotion.liveOrPacket(
                        net.minecraft.client.Minecraft.getInstance().level, f.pos, (float) f.antennaAngle);
        double a0 = Math.toRadians(beam - fovHalf);
        double a1 = Math.toRadians(beam + fovHalf);
        for (double a = a0; a <= a1; a += Math.toRadians(2.0)) {
            c.blendLine(cx, cy,
                    cx + (int) (R * Math.cos(a)),
                    cy + (int) (R * Math.sin(a)),
                    0x223CFF6A);
        }
        c.line(cx, cy,
                cx + (int) (R * Math.cos(Math.toRadians(beam))),
                cy + (int) (R * Math.sin(Math.toRadians(beam))),
                C_PHOS);

        PpiFx.drawHeadingArrow(c, cx, cy, f.ownHeadingDeg, C_PHOS, Math.max(8, R / 8));
        c.fill(cx - 1, cy - 1, cx + 2, cy + 2, C_PHOS);

        paintGlow(c, f.pos, lockedRel, cx, cy, scale, R);

        if (f.queueContacts != null) {
            for (FcrSaContact q : f.queueContacts) {
                if (q == null || q.locked()) continue;
                plotQueue(c, cx, cy, scale, R, q);
            }
        }
        if (f.inboundContacts != null) {
            for (FcrSaContact ib : f.inboundContacts) {
                if (ib == null) continue;
                plotInbound(c, cx, cy, scale, R, ib);
            }
        }

        if (lockedRel != null) {
            int tx = cx + (int) (lockedRel.x * scale);
            int ty = cy + (int) (lockedRel.z * scale);
            int col = f.lockedIffFriend ? C_FRIEND : C_AMBER;
            PpiFx.drawBlipSymbol(c, tx, ty, 3, col,
                    f.lockedIffFriend ? PpiFx.BlipKind.FRIENDLY : PpiFx.BlipKind.HOSTILE);
            Vec3 vel = f.targetVel;
            if (vel != null) {
                double spd = Math.hypot(vel.x, vel.z);
                if (spd > 0.12) {
                    double len = Math.min(22, 5 + spd * scale * 0.4);
                    int vx = tx + (int) (vel.x / spd * len);
                    int vy = ty + (int) (vel.z / spd * len);
                    c.line(tx, ty, vx, vy, 0xFFAAFFEE);
                }
            }
            if (size >= 100) {
                double tgtRange = Math.hypot(lockedRel.x, lockedRel.z);
                double horiz = Math.max(1e-3, tgtRange);
                float el = (float) Math.toDegrees(Math.atan2(lockedRel.y, horiz));
                float vc = 0f;
                if (vel != null) {
                    vc = (float) (-(lockedRel.x * vel.x + lockedRel.z * vel.z) / horiz);
                }
                int hx = Math.min(x + size - 40, Math.max(x + 3, tx + 6));
                int hy = Math.min(y + size - 22, Math.max(y + 10, ty - 8));
                PpiText.drawTiny(c, String.format("%03.0f/%.0f",
                        com.yourname.radaraddon.radar.RadarAntennaMotion.wrap360(beam), tgtRange), hx, hy, col);
                PpiText.drawTiny(c, String.format("EL%+.0f", el), hx, hy + 6, C_MUTED);
                PpiText.drawTiny(c, String.format("VC%+.1f", vc), hx, hy + 12, vc > 0.15 ? C_AMBER : C_MUTED);
            }
        }

        if (strikes != null) {
            for (FcrStrikeTrack st : strikes) {
                plotStrike(c, cx, cy, scale, R, st, lockedRel);
            }
        }

        PpiText.drawTiny(c, "SA AUTO", x + 3, y + 3, C_MUTED);
        if (f.inboundCpa >= 0 && size >= 80) {
            String cpa = f.inboundCpaSec >= 0
                    ? String.format("CPA %.0f/%.1f", f.inboundCpa, f.inboundCpaSec)
                    : String.format("CPA %.0f", f.inboundCpa);
            PpiText.drawTiny(c, cpa, x + 3, y + size - 8, C_AMBER);
        }
        if (f.lockedShipId == 0 && (strikes == null || strikes.isEmpty())
                && (f.queueContacts == null || f.queueContacts.isEmpty())) {
            PpiText.drawTiny(c, "NO TRACK", cx - 16, cy - 2, C_MUTED);
        }
    }

    private static Vec3 lockedRel(SensorFeedCache.TrackingFeed f) {
        if (f.lockedShipId == 0) return null;
        if (Math.hypot(f.lockRelX, f.lockRelZ) > 0.5) {
            return new Vec3(f.lockRelX, f.lockRelY, f.lockRelZ);
        }
        if (f.distance > 1) {
            double brg = Math.toRadians(com.yourname.radaraddon.radar.RadarAntennaMotion.bearingOf(null, (float) f.antennaAngle));
            return new Vec3(Math.cos(brg) * f.distance, 0, Math.sin(brg) * f.distance);
        }
        return null;
    }

    private static double autoRange(SensorFeedCache.TrackingFeed f, Vec3 lockedRel,
                                    Collection<FcrStrikeTrack> strikes) {
        double far = 0;
        if (lockedRel != null) far = Math.max(far, Math.hypot(lockedRel.x, lockedRel.z));
        if (f.queueContacts != null) {
            for (FcrSaContact q : f.queueContacts) {
                if (q != null) far = Math.max(far, q.horizRange());
            }
        }
        if (f.inboundContacts != null) {
            for (FcrSaContact q : f.inboundContacts) {
                if (q != null) far = Math.max(far, q.horizRange());
            }
        }
        if (strikes != null) {
            for (FcrStrikeTrack s : strikes) {
                if (s != null && s.hasRel) far = Math.max(far, Math.hypot(s.relX, s.relZ));
            }
        }
        return Math.max(200, Math.min(15000, far * 1.35 + 80));
    }

    private static void paintGlow(PixelCanvas c, BlockPos pos, Vec3 lockedRel,
                                  int cx, int cy, double scale, int R) {
        long now = System.currentTimeMillis();
        ArrayDeque<float[]> glow = GLOW.computeIfAbsent(
                pos != null ? pos.immutable() : BlockPos.ZERO, k -> new ArrayDeque<>());
        if (lockedRel != null) {
            float[] last = glow.peekLast();
            if (last == null || now - last[2] > 50) {
                glow.addLast(new float[]{(float) lockedRel.x, (float) lockedRel.z, (float) now});
            }
        }
        while (!glow.isEmpty() && now - glow.peekFirst()[2] > 2500f) glow.removeFirst();
        for (float[] gl : glow) {
            float age = (now - gl[2]) / 2500f;
            int a = (int) ((1f - age) * 70);
            int gx = cx + (int) (gl[0] * scale);
            int gy = cy + (int) (gl[1] * scale);
            if (Math.hypot(gx - cx, gy - cy) > R + 2) continue;
            c.blend(gx, gy, (a << 24) | 0x3CFF6A);
        }
    }

    private static void plotQueue(PixelCanvas c, int cx, int cy, double scale, int R, FcrSaContact q) {
        int tx = cx + (int) (q.relX * scale);
        int ty = cy + (int) (q.relZ * scale);
        if (Math.hypot(tx - cx, ty - cy) > R + 4) return;
        int col = q.friend() ? C_FRIEND : (q.source() ? C_AMBER : 0xAA6A9A78);
        if (q.source()) {
            c.fill(tx - 2, ty - 2, tx + 3, ty + 3, col);
        } else {
            c.fill(tx - 1, ty - 1, tx + 2, ty + 2, col);
        }
        double spd = Math.hypot(q.velX, q.velZ);
        if (spd > 0.4) {
            double len = Math.min(14, 4 + spd * scale * 0.25);
            c.line(tx, ty, tx + (int) (q.velX / spd * len), ty + (int) (q.velZ / spd * len), col);
        }
    }

    private static void plotInbound(PixelCanvas c, int cx, int cy, double scale, int R, FcrSaContact q) {
        int tx = cx + (int) (q.relX * scale);
        int ty = cy + (int) (q.relZ * scale);
        if (Math.hypot(tx - cx, ty - cy) > R + 4) return;
        c.fill(tx - 1, ty - 1, tx + 2, ty + 2, C_WARN);
        PpiFx.drawBlipSymbol(c, tx, ty, 2, C_WARN, PpiFx.BlipKind.MISSILE);
        double spd = Math.hypot(q.velX, q.velZ);
        if (spd > 0.2) {
            double len = Math.min(20, 8 + spd * scale * 0.15);
            dashed(c, tx, ty, tx + (int) (q.velX / spd * len), ty + (int) (q.velZ / spd * len), 0xCCFF6040, 3, 2);
        }
    }

    private static void plotStrike(PixelCanvas c, int cx, int cy, double scale, int R,
                                   FcrStrikeTrack st, Vec3 targetRel) {
        if (st == null) return;
        int tx = targetRel != null ? cx + (int) (targetRel.x * scale) : cx;
        int ty = targetRel != null ? cy + (int) (targetRel.z * scale) : cy;
        int mpx;
        int mpy;
        if (st.hasRel) {
            float dt = 0f;
            if (st.result < 0 && st.updatedAtMs > 0L) {
                dt = Math.max(0f, Math.min(0.8f, (System.currentTimeMillis() - st.updatedAtMs) / 1000f));
            }
            mpx = cx + (int) ((st.relX + st.velX * dt) * scale);
            mpy = cy + (int) ((st.relZ + st.velZ * dt) * scale);
        } else if (st.result >= 0 && targetRel != null) {
            mpx = tx;
            mpy = ty;
        } else {
            return;
        }
        if (st.hasRel && st.trail.size() > 1) {
            float[] prev = null;
            int i = 0;
            for (float[] pt : st.trail) {
                int px = cx + (int) (pt[0] * scale);
                int py = cy + (int) (pt[1] * scale);
                if (prev != null) {
                    int a = 0x18 + Math.min(0x50, i * 8);
                    c.blendLine(cx + (int) (prev[0] * scale), cy + (int) (prev[1] * scale),
                            px, py, (a << 24) | 0xE8A830);
                }
                prev = pt;
                i++;
            }
        }
        if (st.result < 0) {
            PpiFx.drawBlipSymbol(c, mpx, mpy, 2, C_AMBER, PpiFx.BlipKind.MISSILE);
            c.fill(mpx - 1, mpy - 1, mpx + 2, mpy + 2, 0xFFFFCC66);
            if (st.remainSec > 0) {
                PpiText.drawTiny(c, String.format("%.0f", st.remainSec), mpx + 4, mpy - 6, C_AMBER);
            }
        } else if (st.result == 1) {
            int hx = targetRel != null ? tx : mpx;
            int hy = targetRel != null ? ty : mpy;
            PpiFx.dashedCircle(c, hx, hy, 7, 0xCC3CFF6A, 6, 3);
            PpiText.drawTiny(c, "HIT", hx - 6, hy - 10, C_PHOS);
        } else if (st.result == 0) {
            c.line(mpx - 5, mpy - 5, mpx + 5, mpy + 5, C_WARN);
            c.line(mpx + 5, mpy - 5, mpx - 5, mpy + 5, C_WARN);
            PpiText.drawTiny(c, "MISS", mpx - 8, mpy - 10, C_WARN);
        }
    }

    private static void dashed(PixelCanvas c, int x0, int y0, int x1, int y1, int argb, int dash, int gap) {
        double dx = x1 - x0, dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        if (len < 1) return;
        double ux = dx / len, uy = dy / len;
        double pos = 0;
        boolean on = true;
        while (pos < len) {
            double seg = on ? dash : gap;
            double end = Math.min(len, pos + seg);
            if (on) {
                c.line((int) (x0 + ux * pos), (int) (y0 + uy * pos),
                        (int) (x0 + ux * end), (int) (y0 + uy * end), argb);
            }
            pos = end;
            on = !on;
        }
    }

    private static void frame(PixelCanvas c, int x, int y, int w, int h, int col) {
        c.hLine(x, x + w - 1, y, col);
        c.hLine(x, x + w - 1, y + h - 1, col);
        c.vLine(x, y, y + h - 1, col);
        c.vLine(x + w - 1, y, y + h - 1, col);
    }
}
