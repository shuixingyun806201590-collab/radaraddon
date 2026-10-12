package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.AirborneMissileTrack;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 座舱组合玻璃：透明底 + 姿态梯/速度带/高度带/目标框，不是 PPI 扇形。
 */
public final class HudGlassPainter {

    private static final int C = 0xE600F0FF;
    private static final int C_DIM = 0x9900C8E8;
    private static final int C_LOCK = 0xF0FFEE66;
    private static final int C_FRIEND = 0xE03D8BFF;
    private static final int C_CUE = 0xE0FFCC66;
    private static final int C_WARN = 0xE0FF6644;
    private static final float HUD_AZ = 32f;
    private static final float HUD_EL = 22f;

    private HudGlassPainter() {}

    public static void paint(PixelCanvas c, @Nullable SensorFeedCache.AirborneFeed f,
                             @Nullable BlockPos radarPos) {
        PpiText.begin(c);
        c.clear(0x00000000);
        int s = c.size;
        int cx = s / 2;
        int cy = s / 2 + 4;
        Minecraft mc = Minecraft.getInstance();
        BlockPos anchor = radarPos != null ? radarPos
                : (f != null ? f.pos : SensorDisplayPainters.displayOverride);
        TacShipInstruments.Attitude att = TacShipInstruments.resolve(anchor);
        float ias = ownIas(mc, att);
        float alt = ownAlt(mc, att, anchor);
        float hdg = wrap360(att.yaw);

        drawHeading(c, cx, 6, Math.min(s - 16, s * 3 / 5), hdg);
        drawTape(c, 6, cy - s / 5, Math.max(28, s / 14), Math.max(70, s / 3),
                ias, 40f, 5f, "IAS", String.format("%03.0f", ias), true);
        drawTape(c, s - 6 - Math.max(28, s / 14), cy - s / 5, Math.max(28, s / 14), Math.max(70, s / 3),
                alt, 80f, 10f, "AGL", String.format("%04.0f", alt), false);
        drawLadder(c, cx, cy, att.pitch, att.roll, Math.max(90, s / 3));
        drawWaterline(c, cx, cy, C);

        boolean live = f != null && f.powered;
        if (live) {
            drawTargets(c, f, att, cx, cy, Math.max(70, s / 3));
        } else {
            PpiText.drawTiny(c, f == null ? "NO RADAR" : "STBY", cx - 16, s - 14, C_DIM);
        }
        PpiText.drawTiny(c, "HUD", 4, 4, C_DIM);
        if (live) {
            PpiText.drawTiny(c, f.mode.name(), s - 28, 4, C);
        }
    }

    private static void drawHeading(PixelCanvas c, int cx, int y, int width, float hdg) {
        int x0 = cx - width / 2;
        int x1 = cx + width / 2;
        c.hLine(x0, x1, y + 14, C_DIM);
        float px = width / 60f;
        for (int d = -30; d <= 30; d += 5) {
            float v = wrap360(hdg + d);
            int x = cx + (int) (d * px);
            boolean major = d % 10 == 0;
            c.vLine(x, y + (major ? 6 : 9), y + 14, major ? C : C_DIM);
            if (major && d != 0) {
                PpiText.drawTiny(c, String.format("%02.0f", Math.floor(v / 10.0) % 36),
                        x - 4, y, C_DIM);
            }
        }
        c.line(cx, y + 15, cx - 3, y + 20, C);
        c.line(cx, y + 15, cx + 3, y + 20, C);
        PpiText.drawTiny(c, String.format("%03.0f", hdg), cx - 8, y + 22, C);
    }

    private static void drawTape(PixelCanvas c, int x, int y, int w, int h, float value,
                                 float span, float step, String tag, String readout, boolean left) {
        int y1 = y + h;
        int mid = y + h / 2;
        c.vLine(left ? x + w - 1 : x, y, y1, C_DIM);
        float px = h / Math.max(1f, span);
        float v0 = (float) (Math.floor((value - span / 2f) / step) * step);
        for (float v = v0; v <= value + span / 2f + step; v += step) {
            int ty = mid - (int) ((v - value) * px);
            if (ty < y + 2 || ty > y1 - 2) continue;
            boolean major = Math.round(v / step) % 2 == 0;
            int tick = major ? 7 : 4;
            if (left) c.hLine(x + w - tick, x + w - 1, ty, C_DIM);
            else c.hLine(x, x + tick, ty, C_DIM);
            if (major && Math.abs(v - value) > step * 0.6f) {
                int lx = left ? x + 1 : x + tick + 2;
                PpiText.drawTiny(c, String.format("%.0f", (double) v), lx, ty - 2, C_DIM);
            }
        }
        c.hLine(x, x + w - 1, mid - 7, C);
        c.hLine(x, x + w - 1, mid + 7, C);
        c.vLine(x, mid - 7, mid + 7, C);
        c.vLine(x + w - 1, mid - 7, mid + 7, C);
        PpiText.drawTiny(c, tag, x + 2, y + 1, C_DIM);
        PpiText.drawTiny(c, readout, x + Math.max(1, (w - readout.length() * 4) / 2), mid - 3, C);
    }

    private static void drawLadder(PixelCanvas c, int cx, int cy, float pitch, float roll, int radius) {
        float drawRoll = -Mth.clamp(roll, -70f, 70f);
        float px = 3.2f;
        int gap = Math.max(10, radius / 10);
        for (int deg = -90; deg <= 90; deg += 10) {
            float rel = deg - pitch;
            if (Math.abs(rel) > 28f) continue;
            int ty = cy - Math.round(rel * px);
            int half = deg == 0 ? Math.min(110, radius) : (Math.abs(deg) % 30 == 0 ? 34 : 24);
            int col = deg == 0 ? C : C_DIM;
            if (deg > 0) {
                lineRot(c, cx, cy, drawRoll, cx - half, ty, cx - gap, ty, col);
                lineRot(c, cx, cy, drawRoll, cx + gap, ty, cx + half, ty, col);
            } else if (deg < 0) {
                dashRot(c, cx, cy, drawRoll, cx - half, ty, cx - gap, ty, col);
                dashRot(c, cx, cy, drawRoll, cx + gap, ty, cx + half, ty, col);
            } else {
                lineRot(c, cx, cy, drawRoll, cx - half, ty, cx - gap, ty, col);
                lineRot(c, cx, cy, drawRoll, cx + gap, ty, cx + half, ty, col);
            }
            if (deg != 0 && Math.abs(deg) % 20 == 0) {
                int[] p = rot(cx, cy, drawRoll, cx + half + 4, ty - 2);
                PpiText.drawTiny(c, String.valueOf(deg), p[0], p[1], col);
            }
        }
    }

    private static void drawWaterline(PixelCanvas c, int cx, int cy, int col) {
        c.hLine(cx - 26, cx - 7, cy, col);
        c.hLine(cx + 7, cx + 26, cy, col);
        c.line(cx - 7, cy, cx - 3, cy + 6, col);
        c.line(cx - 3, cy + 6, cx, cy + 1, col);
        c.line(cx, cy + 1, cx + 3, cy + 6, col);
        c.line(cx + 3, cy + 6, cx + 7, cy, col);
        c.vLine(cx, cy - 5, cy - 1, col);
        c.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
    }

    private static void drawTargets(PixelCanvas c, SensorFeedCache.AirborneFeed f,
                                    TacShipInstruments.Attitude att, int cx, int cy, int half) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 origin = f.radarPos != null && f.radarPos.lengthSqr() > 1 ? f.radarPos : att.pos;
        Vec3 fwd = nose(mc, f.pos, att);
        Vec3 up = up(mc, f.pos);
        Vec3 right = fwd.cross(up);
        if (right.lengthSqr() < 1e-8) right = new Vec3(1, 0, 0);
        else right = right.normalize();
        up = right.cross(fwd).normalize();

        if (f.targets != null) {
        for (AirborneRadarTarget t : f.targets) {
            Vec3 rel = t.pos().subtract(origin);
            double bx = rel.dot(right);
            double by = rel.dot(up);
            double bz = rel.dot(fwd);
            if (bz < 8) continue;
            float az = (float) Math.toDegrees(Math.atan2(bx, bz));
            float el = (float) Math.toDegrees(Math.atan2(by, Math.hypot(bx, bz)));
            if (Math.abs(az) > HUD_AZ || Math.abs(el) > HUD_EL) continue;
            int px = cx + (int) (az / HUD_AZ * half);
            int py = cy - (int) (el / HUD_EL * half);
            boolean lock = (f.lockedShipIds != null && f.lockedShipIds.contains(t.shipId()))
                    || t.shipId() == f.primaryLockedId;
            boolean friend = t.iffFriend();
            boolean cue = f.candidates != null && f.candidates.contains(t.shipId());
            int col = friend ? C_FRIEND : (lock ? C_LOCK : (cue ? C_CUE : C));
            int box = lock ? 14 : (cue ? 11 : 8);
            tdBox(c, px, py, box, col, lock);
            String lab = friend ? "FND" : (lock ? "LCK" : (cue ? "CUE" : ""));
            if (!lab.isEmpty()) PpiText.drawTiny(c, lab, px + box + 2, py - 6, col);
            PpiText.drawTiny(c, String.format("R%.1f", t.distance() / 1000.0),
                    px - 8, py + box + 2, col);
        }
        }
        if (f.missiles != null) {
        for (AirborneMissileTrack m : f.missiles) {
            Vec3 rel = m.pos().subtract(origin);
            double bx = rel.dot(right);
            double by = rel.dot(up);
            double bz = rel.dot(fwd);
            if (bz < 8) continue;
            float az = (float) Math.toDegrees(Math.atan2(bx, bz));
            float el = (float) Math.toDegrees(Math.atan2(by, Math.hypot(bx, bz)));
            if (Math.abs(az) > HUD_AZ || Math.abs(el) > HUD_EL) continue;
            int px = cx + (int) (az / HUD_AZ * half);
            int py = cy - (int) (el / HUD_EL * half);
            c.line(px, py - 5, px - 4, py + 3, C_WARN);
            c.line(px, py - 5, px + 4, py + 3, C_WARN);
            c.line(px - 4, py + 3, px + 4, py + 3, C_WARN);
        }
        }
    }

    private static void tdBox(PixelCanvas c, int cx, int cy, int half, int col, boolean locked) {
        int x0 = cx - half, y0 = cy - half, x1 = cx + half, y1 = cy + half;
        int L = Math.max(3, half / 2);
        c.hLine(x0, x0 + L, y0, col);
        c.vLine(x0, y0, y0 + L, col);
        c.hLine(x1 - L, x1, y0, col);
        c.vLine(x1, y0, y0 + L, col);
        c.hLine(x0, x0 + L, y1, col);
        c.vLine(x0, y1 - L, y1, col);
        c.hLine(x1 - L, x1, y1, col);
        c.vLine(x1, y1 - L, y1, col);
        if (locked) {
            c.hLine(x0 + 1, x0 + L - 1, y0 + 1, col);
            c.hLine(x1 - L + 1, x1 - 1, y0 + 1, col);
        }
    }

    private static Vec3 nose(Minecraft mc, @Nullable BlockPos pos, TacShipInstruments.Attitude att) {
        if (mc.level != null && pos != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, pos);
            if (ship != null) {
                Vec3 f = VS2ReflectionHelper.transformDirectionToWorld(ship, 0, 0, 1);
                if (f != null && f.lengthSqr() > 1e-8) return f.normalize();
            }
        }
        float yaw = att.yaw * Mth.DEG_TO_RAD;
        float pitch = att.pitch * Mth.DEG_TO_RAD;
        return new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    private static Vec3 up(Minecraft mc, @Nullable BlockPos pos) {
        if (mc.level != null && pos != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, pos);
            if (ship != null) {
                Vec3 u = VS2ReflectionHelper.transformDirectionToWorld(ship, 0, 1, 0);
                if (u != null && u.lengthSqr() > 1e-8) return u.normalize();
            }
        }
        return new Vec3(0, 1, 0);
    }

    private static float ownIas(Minecraft mc, TacShipInstruments.Attitude att) {
        float ship = (float) att.speedHoriz;
        float player = 0f;
        if (mc.player != null) {
            Vec3 v = mc.player.getDeltaMovement();
            player = (float) (Math.hypot(v.x, v.z) * 20.0);
        }
        return Math.max(ship, player);
    }

    private static float ownAlt(Minecraft mc, TacShipInstruments.Attitude att, @Nullable BlockPos pos) {
        double y = att.pos.y;
        Vec3 sample = att.pos;
        if (mc.player != null && sample.lengthSqr() < 1) sample = mc.player.position();
        int sea = RadarSeaMask.seaLevel(mc.level, sample);
        return (float) (y - sea);
    }

    private static void lineRot(PixelCanvas c, int cx, int cy, float roll, int x0, int y0, int x1, int y1, int col) {
        int[] a = rot(cx, cy, roll, x0, y0);
        int[] b = rot(cx, cy, roll, x1, y1);
        c.line(a[0], a[1], b[0], b[1], col);
    }

    private static void dashRot(PixelCanvas c, int cx, int cy, float roll, int x0, int y0, int x1, int y1, int col) {
        int[] a = rot(cx, cy, roll, x0, y0);
        int[] b = rot(cx, cy, roll, x1, y1);
        int dx = b[0] - a[0], dy = b[1] - a[1];
        int n = Math.max(2, (int) Math.hypot(dx, dy) / 4);
        for (int i = 0; i < n; i += 2) {
            float t0 = i / (float) n;
            float t1 = Math.min(1f, (i + 1) / (float) n);
            c.line(a[0] + (int) (dx * t0), a[1] + (int) (dy * t0),
                    a[0] + (int) (dx * t1), a[1] + (int) (dy * t1), col);
        }
    }

    private static int[] rot(int cx, int cy, float rollDeg, int x, int y) {
        double r = Math.toRadians(rollDeg);
        float cr = (float) Math.cos(r), sr = (float) Math.sin(r);
        int dx = x - cx, dy = y - cy;
        return new int[]{cx + Math.round(dx * cr - dy * sr), cy + Math.round(dx * sr + dy * cr)};
    }

    private static float wrap360(float y) {
        y %= 360f;
        if (y < 0) y += 360f;
        return y;
    }
}
