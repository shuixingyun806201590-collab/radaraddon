package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;

/**
 * TAC-OS 仪表视效：姿态 / 船速 / 战术「卫星」图（非第二路 GPU 抓帧）。
 */
public final class TacShipInstruments {

    public static final class Attitude {
        public float yaw, pitch, roll;
        public Vec3 pos = Vec3.ZERO;
        public Vec3 vel = Vec3.ZERO;
        public double speed, speedHoriz;
        public boolean onShip;
        /** 仪表状态分桶：船 ID；无船用固定键 */
        public long stateKey;
    }

    private static final class InstState {
        float lastGyroHdg = Float.NaN;
        float gyroTrail;
        long spdWarnUntil;
        final ArrayDeque<long[]> wake = new ArrayDeque<>();
        long lastWakeMs;
    }

    private static final int MAX_INST = 16;
    private static final LinkedHashMap<Long, InstState> INST =
            new LinkedHashMap<>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<Long, InstState> e) {
                    return size() > MAX_INST;
                }
            };

    private TacShipInstruments() {}

    private static InstState inst(Attitude a) {
        long k = a != null ? a.stateKey : 0L;
        return INST.computeIfAbsent(k, id -> new InstState());
    }

    public static Attitude resolve(@Nullable BlockPos anchor) {
        Attitude a = new Attitude();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return a;
        Level level = mc.level;
        Object ship = null;
        if (anchor != null) ship = VS2ReflectionHelper.getShipManagingPos(level, anchor);
        if (ship == null && mc.player != null) {
            ship = VS2ReflectionHelper.getShipManagingPos(level, mc.player.blockPosition());
        }

        if (ship != null) {
            a.onShip = true;
            long id = VS2ReflectionHelper.getShipId(ship);
            a.stateKey = id != -1 ? id : (anchor != null ? anchor.asLong() : 1L);
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            if (pos == null) pos = mc.player != null ? mc.player.position() : Vec3.ZERO;
            a.pos = pos;
            a.vel = VS2ReflectionHelper.getShipVelocity(ship);
            Vec3 f = VS2ReflectionHelper.transformDirectionToWorld(ship, 0, 0, 1);
            Vec3 u = VS2ReflectionHelper.transformDirectionToWorld(ship, 0, 1, 0);
            if (f == null) f = new Vec3(0, 0, 1);
            if (u == null) u = new Vec3(0, 1, 0);
            double fl = Math.sqrt(f.x * f.x + f.y * f.y + f.z * f.z);
            if (fl > 1e-6) f = new Vec3(f.x / fl, f.y / fl, f.z / fl);
            a.pitch = (float) Math.toDegrees(Math.asin(Mth.clamp(f.y, -1, 1)));
            a.yaw = wrap360((float) Math.toDegrees(Math.atan2(-f.x, f.z)));
            Vec3 right = new Vec3(f.z, 0, -f.x);
            double rl = Math.sqrt(right.x * right.x + right.z * right.z);
            if (rl > 1e-6) {
                right = new Vec3(right.x / rl, 0, right.z / rl);
                a.roll = (float) Math.toDegrees(Math.atan2(dot(u, right), u.y));
            }
        } else if (mc.player != null) {
            a.stateKey = 0L;
            a.pos = mc.player.position();
            a.vel = mc.player.getDeltaMovement().scale(20);
            a.yaw = wrap360(mc.player.getYRot());
            a.pitch = mc.player.getXRot();
            a.roll = 0;
        }
        a.speed = a.vel.length();
        a.speedHoriz = Math.sqrt(a.vel.x * a.vel.x + a.vel.z * a.vel.z);
        return a;
    }

    /** 航向陀螺仪 */
    public static void paintGyro(PixelCanvas c, Attitude a) {
        PpiText.begin(c);
        InstState st = inst(a);
        int s = c.size;
        c.clear(0xFF081210);
        int cx = s / 2, cy = s / 2 - 6;
        int R = Math.min(cx, cy) - 5;
        float hdg = a.yaw;

        // 航向变化 → 磷光余晖
        if (!Float.isNaN(st.lastGyroHdg)) {
            float d = wrapDelta(hdg - st.lastGyroHdg);
            if (Math.abs(d) > 0.15f) st.gyroTrail = Math.min(1f, st.gyroTrail + Math.abs(d) * 0.08f);
        }
        st.lastGyroHdg = hdg;
        st.gyroTrail = Math.max(0f, st.gyroTrail - 0.035f);

        c.filledCircle(cx, cy, R, 0xFF0A1814);
        c.circle(cx, cy, R, 0xFF2A6050);
        c.circle(cx, cy, R - 1, 0xFF1A4030);

        if (st.gyroTrail > 0.02f) {
            int trailA = Math.min(120, (int) (st.gyroTrail * 140));
            float ang = -hdg * Mth.DEG_TO_RAD;
            for (int i = 1; i <= 8; i++) {
                float t = ang - i * 0.04f * Math.signum(st.gyroTrail + 0.001f);
                int x1 = cx + (int) (Mth.sin(t) * (R - 3));
                int y1 = cy - (int) (Mth.cos(t) * (R - 3));
                c.blend(x1, y1, (trailA * (9 - i) / 9 << 24) | 0x3CFF9A);
            }
        }

        for (int i = 0; i < 72; i++) {
            float deg = i * 5f;
            float ang = (deg - hdg) * Mth.DEG_TO_RAD;
            float cA = Mth.cos(ang), sA = Mth.sin(ang);
            boolean cardinal = i % 18 == 0;
            boolean major = i % 6 == 0;
            int len = cardinal ? 10 : (major ? 6 : 3);
            int col = cardinal ? 0xFF3CFF9A : (major ? 0xFF4A8870 : 0xFF2A5040);
            int x0 = cx + (int) (sA * (R - 2));
            int y0 = cy - (int) (cA * (R - 2));
            int x1 = cx + (int) (sA * (R - 2 - len));
            int y1 = cy - (int) (cA * (R - 2 - len));
            c.line(x0, y0, x1, y1, col);
            if (cardinal) {
                String lab = switch (i) {
                    case 0 -> "N";
                    case 18 -> "E";
                    case 36 -> "S";
                    case 54 -> "W";
                    default -> "";
                };
                if (!lab.isEmpty()) {
                    int tx = cx + (int) (sA * (R - 18)) - 2;
                    int ty = cy - (int) (cA * (R - 18)) - 2;
                    PpiText.drawTiny(c, lab, tx, ty, 0xFFE8FFE0);
                }
            } else if (major && i % 18 != 0) {
                int num = (i * 5) % 360;
                if (num % 30 == 0) {
                    int tx = cx + (int) (sA * (R - 17)) - 4;
                    int ty = cy - (int) (cA * (R - 17)) - 2;
                    PpiText.drawTiny(c, String.valueOf(num), tx, ty, 0xFF6A8878);
                }
            }
        }

        // 硬机头三角 + 底座
        int tipY = cy - R + 3;
        c.fill(cx - 1, tipY, cx + 2, tipY + 3, 0xFFFFCC66);
        c.line(cx, tipY, cx - 6, tipY + 10, 0xFFFFAA44);
        c.line(cx, tipY, cx + 6, tipY + 10, 0xFFFFAA44);
        c.hLine(cx - 6, cx + 6, tipY + 10, 0xFFFFAA44);
        c.hLine(cx - 12, cx + 12, cy, 0xFF3CFF9A);
        c.vLine(cx, cy - 8, cy + 8, 0xFF3CFF9A);
        c.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFB8FFE0);

        c.fill(2, s - 16, s - 2, s - 2, 0xCC081018);
        PpiText.drawTiny(c, String.format("HDG %03.0f", hdg), 4, s - 14, 0xFFFFCC66);
        PpiText.drawTiny(c, String.format("CRS %03.0f", hdg), s / 2 - 10, s - 14, 0xFF3CFF9A);
        PpiText.drawTiny(c, a.onShip ? "SHIP" : "LOC", s - 22, s - 14, 0xFF6A8878);
    }

    /** 水平姿态仪 */
    public static void paintHorizon(PixelCanvas c, Attitude a) {
        PpiText.begin(c);
        int s = c.size;
        c.clear(0xFF050810);
        int cx = s / 2, cy = s / 2;
        int R = Math.min(cx, cy) - 5;
        float pitch = Mth.clamp(a.pitch, -45, 45);
        float roll = Mth.clamp(a.roll, -70, 70);
        float pitchPx = pitch * (R / 28f);
        double rr = Math.toRadians(roll);
        float cr = (float) Math.cos(rr), sr = (float) Math.sin(rr);

        for (int y = cy - R; y <= cy + R; y++) {
            for (int x = cx - R; x <= cx + R; x++) {
                int dx = x - cx, dy = y - cy;
                if (dx * dx + dy * dy > R * R) continue;
                float ly = -dx * sr + dy * cr - pitchPx;
                float t = Mth.clamp(ly / (R * 0.85f), -1f, 1f);
                int col;
                if (t < 0) {
                    // 天空渐变
                    float u = -t;
                    col = lerpRgb(0xFF3A6898, 0xFF152840, u);
                } else {
                    float u = t;
                    col = lerpRgb(0xFF5A4830, 0xFF2A1810, u);
                }
                c.set(x, y, col);
            }
        }

        // 俯仰梯 ±10/20/30
        for (int p = -30; p <= 30; p += 10) {
            if (p == 0) continue;
            float off = (p - pitch) * (R / 28f);
            int half = Math.abs(p) >= 20 ? 10 : 7;
            for (int t = -half; t <= half; t++) {
                int px = cx + (int) (t * cr - off * sr);
                int py = cy + (int) (t * sr + off * cr);
                if ((px - cx) * (px - cx) + (py - cy) * (py - cy) <= (R - 3) * (R - 3)) {
                    c.set(px, py, 0xAAE8FFE0);
                }
            }
            if (Math.abs(p) == 20 || Math.abs(p) == 10) {
                int lx = cx + (int) ((half + 4) * cr - off * sr);
                int ly = cy + (int) ((half + 4) * sr + off * cr);
                if ((lx - cx) * (lx - cx) + (ly - cy) * (ly - cy) <= (R - 2) * (R - 2)) {
                    PpiText.drawTiny(c, String.valueOf(Math.abs(p)), lx - 2, ly - 2, 0x88B8FFE0);
                }
            }
        }

        // 地平线加粗
        for (int t = -R + 3; t <= R - 3; t++) {
            int px = cx + (int) (t * cr - pitchPx * sr);
            int py = cy + (int) (t * sr + pitchPx * cr);
            if ((px - cx) * (px - cx) + (py - cy) * (py - cy) <= (R - 2) * (R - 2)) {
                c.set(px, py, 0xFFE8FFE0);
                c.set(px, py + 1, 0x88FFFFFF);
            }
        }

        // 外圈 roll 刻度
        c.circle(cx, cy, R, 0xFF3CFF9A);
        for (int d = -60; d <= 60; d += 15) {
            float ang = (d - roll) * Mth.DEG_TO_RAD;
            // 刻度在顶部弧
            float base = -Mth.PI / 2f + ang;
            boolean major = d % 30 == 0;
            int len = major ? 5 : 3;
            int x0 = cx + (int) (Mth.cos(base) * R);
            int y0 = cy + (int) (Mth.sin(base) * R);
            int x1 = cx + (int) (Mth.cos(base) * (R - len));
            int y1 = cy + (int) (Mth.sin(base) * (R - len));
            c.line(x0, y0, x1, y1, major ? 0xFFFFCC66 : 0xFF6A8878);
        }
        // roll 指针（固定顶）
        c.line(cx, cy - R + 1, cx - 3, cy - R + 7, 0xFFFFCC66);
        c.line(cx, cy - R + 1, cx + 3, cy - R + 7, 0xFFFFCC66);

        // 飞机符号 + 机翼
        c.hLine(cx - 18, cx - 5, cy, 0xFFFFCC66);
        c.hLine(cx + 5, cx + 18, cy, 0xFFFFCC66);
        c.vLine(cx - 18, cy - 1, cy + 1, 0xFFFFAA44);
        c.vLine(cx + 18, cy - 1, cy + 1, 0xFFFFAA44);
        c.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFFFFEE88);
        c.vLine(cx, cy + 2, cy + 8, 0xFFFFCC66);

        PpiText.drawTiny(c, String.format("P%+.0f", a.pitch), 3, s - 18, 0xFFB8FFE0);
        PpiText.drawTiny(c, String.format("R%+.0f", a.roll), 3, s - 10, 0xFFB8FFE0);
    }

    /** 船速表：双柱 + 航迹矢量 */
    public static void paintSpeed(PixelCanvas c, Attitude a) {
        PpiText.begin(c);
        InstState st = inst(a);
        int s = c.size;
        c.clear(0xFF081018);
        double spdH = a.speedHoriz;
        double spdV = a.vel.y;
        double maxH = 40.0;
        double maxV = 12.0;
        long now = System.currentTimeMillis();
        if (spdH > 28) st.spdWarnUntil = now + 600;
        boolean warn = now < st.spdWarnUntil;
        int warnPulse = warn && ((now / 120) % 2 == 0) ? 1 : 0;

        int barH = s - 36;
        int left = s / 2 - 22;
        int right = s / 2 + 4;
        int fillH = Mth.clamp((int) (barH * Math.min(1.0, spdH / maxH)), 0, barH);
        int fillV = Mth.clamp((int) (barH * 0.5 + barH * 0.5 * Mth.clamp(spdV / maxV, -1, 1)), 0, barH);

        // 水平速度柱
        c.fill(left, 14, left + 14, 14 + barH, 0xFF122028);
        int hCol = warnPulse == 1 ? 0xFFFFAA44 : 0xFF3CFF9A;
        c.fill(left, 14 + barH - fillH, left + 14, 14 + barH, hCol);
        c.hLine(left - 1, left + 15, 14, 0xFF2A6050);
        c.hLine(left - 1, left + 15, 14 + barH, 0xFF2A6050);
        PpiText.drawTiny(c, "H", left + 4, 4, 0xFF88AACC);

        // 升沉柱
        c.fill(right, 14, right + 14, 14 + barH, 0xFF122028);
        int mid = 14 + barH / 2;
        c.hLine(right - 1, right + 15, mid, 0xFF4A7060);
        int vCol = spdV >= 0 ? 0xFF66AADD : 0xFFFF8866;
        if (spdV >= 0) {
            c.fill(right, mid - (fillV - barH / 2), right + 14, mid, vCol);
        } else {
            c.fill(right, mid, right + 14, mid + (barH / 2 - fillV), vCol);
        }
        PpiText.drawTiny(c, "V", right + 4, 4, 0xFF88AACC);

        for (int i = 0; i <= 4; i++) {
            int y = 14 + barH - i * barH / 4;
            c.hLine(left + 14, left + 18, y, 0xFF6A8878);
            if (i % 2 == 0) PpiText.drawTiny(c, String.valueOf(i * 10), left + 19, y - 2, 0xFF6A8878);
        }

        // 航迹矢量（速度方向，非船首）
        float track = a.speedHoriz > 0.05
                ? wrap360((float) Math.toDegrees(Math.atan2(-a.vel.x, a.vel.z)))
                : a.yaw;
        int ax = s - 20, ay = 22;
        c.filledCircle(ax, ay, 15, 0xFF0C1820);
        c.circle(ax, ay, 15, 0xFF2A6050);
        float tr = track * Mth.DEG_TO_RAD;
        c.line(ax, ay, ax + (int) (Math.sin(tr) * 11), ay - (int) (Math.cos(tr) * 11), 0xFFFFCC66);
        // 船首虚参考
        float hr = a.yaw * Mth.DEG_TO_RAD;
        c.line(ax, ay, ax + (int) (Math.sin(hr) * 7), ay - (int) (Math.cos(hr) * 7), 0x663CFF9A);
        PpiText.drawTiny(c, "TRK", ax - 6, ay + 17, 0xFF6A8878);

        PpiText.drawTiny(c, String.format("%.1f m/s", spdH), 3, s - 26, warn ? 0xFFFFAA44 : 0xFFFFCC66);
        PpiText.drawTiny(c, String.format("3D %.1f", a.speed), 3, s - 18, 0xFFB8FFE0);
        PpiText.drawTiny(c, String.format("VY%+.1f", spdV), 3, s - 10, 0xFF88AACC);
    }

    /** 战术「卫星」图 */
    public static void paintSatMap(PixelCanvas c, Attitude a,
                                   @Nullable BlockPos search, @Nullable BlockPos sonar) {
        PpiText.begin(c);
        int s = c.size;
        c.clear(0xFF061018);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            PpiText.drawTiny(c, "NO LVL", 4, 4, 0xFFFF6644);
            return;
        }
        double range = 96;
        var sf = search != null ? SensorFeedCache.getSearch(search) : null;
        if (sf != null && sf.radius > 50) range = Math.min(200, sf.radius);

        int pad = 4;
        int map = s - pad * 2 - 10;
        int grid = Math.min(52, map);
        double cell = (range * 2) / grid;
        int ox = pad + (map - grid) / 2;
        int oy = pad + 10 + (map - grid) / 2;

        // 地形 + 水陆亮边
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int[][] water = new int[grid][grid];
        for (int gy = 0; gy < grid; gy++) {
            for (int gx = 0; gx < grid; gx++) {
                double wx = a.pos.x + (gx - grid / 2.0) * cell;
                double wz = a.pos.z + (gy - grid / 2.0) * cell;
                int col = sampleTerrain(mc.level, mp, wx, a.pos.y, wz);
                water[gx][gy] = (col & 0xFFFFFF) == 0x184868 ? 1 : 0;
                c.set(ox + gx, oy + gy, col);
            }
        }
        for (int gy = 1; gy < grid - 1; gy++) {
            for (int gx = 1; gx < grid - 1; gx++) {
                int w0 = water[gx][gy];
                if (w0 != water[gx - 1][gy] || w0 != water[gx + 1][gy]
                        || w0 != water[gx][gy - 1] || w0 != water[gx][gy + 1]) {
                    c.blend(ox + gx, oy + gy, 0x66A8E8FF);
                }
            }
        }

        // 距离环 50/100/200
        int cx = ox + grid / 2;
        int cy = oy + grid / 2;
        for (int ringM : new int[]{50, 100, 200}) {
            if (ringM > range) continue;
            int rr = (int) (ringM / cell);
            c.circle(cx, cy, rr, 0x443CFF9A);
        }

        // 航迹点列（按船隔离）
        InstState st = inst(a);
        long now = System.currentTimeMillis();
        if (now - st.lastWakeMs > 280 && a.speedHoriz > 0.3) {
            st.lastWakeMs = now;
            st.wake.addLast(new long[]{(long) (a.pos.x * 10), (long) (a.pos.z * 10), now});
            while (st.wake.size() > 24) st.wake.removeFirst();
        }
        int wi = 0;
        for (long[] p : st.wake) {
            if (now - p[2] > 8000) continue;
            double wx = p[0] / 10.0, wz = p[1] / 10.0;
            int aCol = Math.min(180, 40 + wi * 6);
            plotWorld(c, ox, oy, grid, cell, a.pos, wx, wz, (aCol << 24) | 0x88AA66, range, false);
            wi++;
        }

        // 本船箭头
        float hdg = a.yaw * Mth.DEG_TO_RAD;
        int tipX = cx + (int) (Math.sin(hdg) * 7);
        int tipY = cy - (int) (Math.cos(hdg) * 7);
        int bx = cx - (int) (Math.sin(hdg) * 4);
        int by = cy + (int) (Math.cos(hdg) * 4);
        int lx = cx + (int) (Math.cos(hdg) * 3);
        int ly = cy + (int) (Math.sin(hdg) * 3);
        int rx = cx - (int) (Math.cos(hdg) * 3);
        int ry = cy - (int) (Math.sin(hdg) * 3);
        c.line(tipX, tipY, bx, by, 0xFFFFCC66);
        c.line(tipX, tipY, lx, ly, 0xFFFFEE88);
        c.line(tipX, tipY, rx, ry, 0xFFFFEE88);
        c.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFFCC66);

        // 雷达接触脉冲环
        long pulse = (now / 200) % 4;
        if (sf != null && sf.results != null) {
            for (ShipScanResult r : sf.results) {
                if (r == null || r.center == null) continue;
                int[] xy = worldToPx(ox, oy, grid, cell, a.pos, r.center.x, r.center.z, range);
                if (xy == null) continue;
                c.fill(xy[0] - 1, xy[1] - 1, xy[0] + 2, xy[1] + 2, 0xFF3CFF9A);
                if (pulse > 0) c.circle(xy[0], xy[1], (int) pulse + 1, 0x553CFF9A);
            }
        }
        PeriscopeCueOverlay.Cue cue = PeriscopeCueOverlay.find(sonar, search);
        if (cue != null) {
            int[] xy = worldToPx(ox, oy, grid, cell, a.pos, cue.x, cue.z, range);
            if (xy != null) {
                // 菱形 MARK
                c.line(xy[0], xy[1] - 4, xy[0] + 4, xy[1], 0xFFFFCC66);
                c.line(xy[0] + 4, xy[1], xy[0], xy[1] + 4, 0xFFFFCC66);
                c.line(xy[0], xy[1] + 4, xy[0] - 4, xy[1], 0xFFFFCC66);
                c.line(xy[0] - 4, xy[1], xy[0], xy[1] - 4, 0xFFFFCC66);
            }
        }

        c.hLine(pad, s - pad - 1, pad, 0xFF2A6050);
        PpiText.drawTiny(c, "SAT MAP", 4, 2, 0xFF66CCFF);
        PpiText.drawTiny(c, "GRID ON", s / 2 - 12, 2, 0xFF4A8870);
        PpiText.drawTiny(c, String.format("%.0fm", range), s - 28, 2, 0xFF6A8878);
        PpiText.drawTiny(c, String.format("%.0f %.0f", a.pos.x, a.pos.z), 4, s - 10, 0xFF88AACC);
    }

    private static void plotWorld(PixelCanvas c, int ox, int oy, int grid, double cell,
                                  Vec3 origin, double wx, double wz, int col, double range, boolean fat) {
        int[] xy = worldToPx(ox, oy, grid, cell, origin, wx, wz, range);
        if (xy == null) return;
        if (fat) c.fill(xy[0] - 1, xy[1] - 1, xy[0] + 2, xy[1] + 2, col);
        else c.blend(xy[0], xy[1], col);
    }

    @Nullable
    private static int[] worldToPx(int ox, int oy, int grid, double cell,
                                   Vec3 origin, double wx, double wz, double range) {
        double dx = wx - origin.x;
        double dz = wz - origin.z;
        if (Math.hypot(dx, dz) > range * 1.05) return null;
        int gx = Mth.clamp((int) (grid / 2.0 + dx / cell), 0, grid - 1);
        int gy = Mth.clamp((int) (grid / 2.0 + dz / cell), 0, grid - 1);
        return new int[]{ox + gx, oy + gy};
    }

    private static int sampleTerrain(Level level, BlockPos.MutableBlockPos mp,
                                     double wx, double refY, double wz) {
        int x = Mth.floor(wx);
        int z = Mth.floor(wz);
        int y = Mth.floor(refY);
        for (int dy = 8; dy >= -12; dy--) {
            mp.set(x, y + dy, z);
            if (!level.hasChunkAt(mp)) return 0xFF0A1820;
            BlockState st = level.getBlockState(mp);
            if (st.isAir()) continue;
            if (st.getFluidState().is(FluidTags.WATER)) return 0xFF184868;
            MapColor mc = st.getMapColor(level, mp);
            if (mc == MapColor.NONE) continue;
            int rgb = mc.col;
            int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
            r = r * 2 / 5;
            g = Math.min(255, g * 3 / 5 + 20);
            b = b * 2 / 5;
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        int sea = RadarSeaMask.seaLevelAt(level, wx, wz);
        return refY < sea - 2 ? 0xFF102838 : 0xFF1A2820;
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

    private static double dot(Vec3 a, Vec3 b) {
        return a.x * b.x + a.y * b.y + a.z * b.z;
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
