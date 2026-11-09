package com.yourname.radaraddon.company.strike;

import java.util.Random;

/**
 * 二战高空侦察照片风格的俯视图（纯 Java，确定性，可在任意线程跑）。
 * 输出每像素一个调色板索引：0–11 灰阶（0 最暗），12 印白（胶片字、比例尺、指北针、框标），13–15 红粉笔（浅→重）。
 * 颗粒与暗角不进数据，由 {@link StrikePhotoPalette} 调色时按像素哈希加（压缩友好）。
 */
public final class StrikePhotoRenderer {

    public static final int GRAY_LEVELS = 12;
    public static final int INK = 12;
    public static final int CHALK_LIGHT = 13, CHALK_MID = 14, CHALK_HEAVY = 15;
    /** 太阳在西北：阴影投向东南；阴影斜率（高差/水平距离）。 */
    private static final double SHADOW_SLOPE = 0.85;
    private static final int SHADOW_MAX = 28;
    private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    private StrikePhotoRenderer() {}

    public static byte[] render(StrikePhotoInput in) {
        int s = in.size, n = s * s;
        float[] top = new float[n];
        for (int i = 0; i < n; i++) {
            if (in.observed[i] != 0) {
                top[i] = in.observedY[i];
            } else {
                int g = in.ground[i], w = in.water[i];
                float surf = w != StrikePhotoInput.NO_WATER && w > g ? w : g;
                top[i] = surf + Math.max(0, in.build[i]);
            }
        }
        float[] lum = new float[n];
        long seed = in.seed;
        for (int z = 0; z < s; z++) {
            for (int x = 0; x < s; x++) {
                int i = z * s + x;
                double l;
                boolean obs = in.observed[i] != 0;
                boolean wet = !obs && in.water[i] != StrikePhotoInput.NO_WATER && in.water[i] > in.ground[i];
                double dhdx = (top[idx(s, x + 1, z)] - top[idx(s, x - 1, z)]) * 0.5;
                double dhdz = (top[idx(s, x, z + 1)] - top[idx(s, x, z - 1)]) * 0.5;
                // 西北来光：朝西北的坡亮（高度向东南上升）
                double shade = clamp((dhdx + dhdz) * 0.16, -0.30, 0.30);
                int wx = in.x0 + x, wz = in.z0 + z;
                if (obs) {
                    l = 0.10 + 0.84 * luma(in.observed[i]) + shade * 0.8;
                } else if (wet) {
                    int depth = in.water[i] - in.ground[i];
                    l = 0.12 + 0.12 * Math.exp(-depth / 2.5) + (noise2(wx, wz, 3.0, seed ^ 0x51L) - 0.5) * 0.04;
                } else if (in.build[i] > 0) {
                    double tone = hash01(in.buildId[i], in.buildId[i] * 31 + 7, seed ^ 0xB1L);
                    l = 0.56 + tone * 0.26;
                    // 屋檐：北/西边亮，南/东边暗
                    if (in.build[idx(s, x, z - 1)] == 0 || in.build[idx(s, x - 1, z)] == 0) l += 0.08;
                    if (in.build[idx(s, x, z + 1)] == 0 || in.build[idx(s, x + 1, z)] == 0) l -= 0.10;
                } else if (in.street[i] != StrikePhotoInput.ST_NONE) {
                    l = switch (in.street[i]) {
                        case StrikePhotoInput.ST_ROAD -> 0.70;
                        case StrikePhotoInput.ST_WALK -> 0.80;
                        case StrikePhotoInput.ST_PLAZA -> 0.77;
                        case StrikePhotoInput.ST_QUAY -> 0.64;
                        case StrikePhotoInput.ST_RAIL -> 0.30;
                        case StrikePhotoInput.ST_RUNWAY -> 0.74;
                        default -> 0.66;
                    };
                    l += shade * 0.4;
                } else {
                    // 田块/林地：两层低频噪声 + 晕渲
                    double fields = (noise2(wx, wz, 26.0, seed ^ 0x11L) - 0.5) * 0.18
                            + (noise2(wx, wz, 7.0, seed ^ 0x22L) - 0.5) * 0.08;
                    double patch = noise2(wx, wz, 40.0, seed ^ 0x33L) > 0.62 ? -0.12 : 0.0;   // 林地暗块
                    l = 0.50 + fields + patch + shade;
                    if (nearWater(in, x, z)) l = Math.max(l, 0.66);                          // 岸线浪花/沙
                }
                lum[i] = (float) l;
            }
        }
        // 阴影：沿西北方向找挡光的高物（受光面 = 本格顶面：屋顶不被自家挡）
        for (int z = 0; z < s; z++) {
            for (int x = 0; x < s; x++) {
                int i = z * s + x;
                float b = top[i];
                for (int k = 1; k <= SHADOW_MAX; k++) {
                    int xx = x - k, zz = z - k;
                    if (xx < 0 || zz < 0) break;
                    if (top[zz * s + xx] - b >= k * SHADOW_SLOPE) {
                        lum[i] *= 0.55f;
                        break;
                    }
                }
            }
        }
        byte[] out = new byte[n];
        for (int z = 0; z < s; z++) {
            for (int x = 0; x < s; x++) {
                int i = z * s + x;
                double l = lum[i];
                // 冲印：曝光不均 + 加反差
                l += (noise2(x, z, 90.0, seed ^ 0x77L) - 0.5) * 0.08;
                l = 0.5 + (clamp(l, 0, 1) - 0.5) * 1.15;
                l = clamp(l, 0, 1);
                double v = l * (GRAY_LEVELS - 1) + BAYER[(z & 3) * 4 + (x & 3)] / 16.0;
                out[i] = (byte) Math.max(0, Math.min(GRAY_LEVELS - 1, (int) Math.floor(v)));
            }
        }
        drawPrintMarks(out, in);
        if (in.target != null) drawChalk(out, in);
        return out;
    }

    // ---------------------------------------------------------------- 印白：框标、胶片条、比例尺、指北针

    private static void drawPrintMarks(byte[] px, StrikePhotoInput in) {
        int s = in.size;
        int m = s / 2;
        inkCross(px, s, m, 3);
        inkCross(px, s, m, s - 4);
        inkCross(px, s, 3, m);
        inkCross(px, s, s - 4, m);
        String strip = (in.filmCode + "  " + in.dateText).trim();
        int stripW = textWidth(strip, 1) + 4;
        fillRect(px, s, 2, 2, Math.min(s - 2, 2 + stripW), 11, 0);
        inkText(px, s, strip, 4, 4, 1);
        // 比例尺 50 格
        int bx = 8, by = s - 9, len = Math.min(50, s - 30);
        fillRect(px, s, bx - 1, by - 1, bx + len + 1, by + 3, 0);
        for (int x = 0; x < len; x++) {
            boolean white = (x / 10) % 2 == 0;
            for (int y = 0; y < 3; y++) setInk(px, s, bx + x, by + y, white ? INK : 0);
        }
        for (int t = 0; t <= len; t += 10) for (int y = -3; y < 0; y++) setInk(px, s, bx + t, by + y, INK);
        inkText(px, s, "50M", bx + len + 4, by - 4, 1);
        // 指北针（右上）
        int nx = s - 10;
        for (int y = 14; y <= 28; y++) setInk(px, s, nx, y, INK);
        for (int k = 1; k <= 3; k++) {
            setInk(px, s, nx - k, 14 + k, INK);
            setInk(px, s, nx + k, 14 + k, INK);
        }
        inkText(px, s, "N", nx - 2, 4, 1);
        // 底右曝光号
        inkText(px, s, String.format("%02d", (int) Math.floorMod(in.seed, 36L) + 1), s - 16, s - 10, 1);
    }

    private static void inkCross(byte[] px, int s, int cx, int cy) {
        for (int d = -2; d <= 2; d++) {
            setInk(px, s, cx + d, cy, INK);
            setInk(px, s, cx, cy + d, INK);
        }
    }

    private static void inkText(byte[] px, int s, String text, int x, int y, int scale) {
        int cx = x;
        for (int ci = 0; ci < text.length(); ci++) {
            char c = text.charAt(ci);
            for (int[] st : StrikeFont.strokes(c)) {
                if (st.length == 2) {
                    setInk(px, s, cx + st[0] * scale, y + st[1] * scale, INK);
                    continue;
                }
                for (int k = 0; k + 3 < st.length; k += 2) {
                    inkLine(px, s, cx + st[k] * scale, y + st[k + 1] * scale, cx + st[k + 2] * scale, y + st[k + 3] * scale);
                }
            }
            cx += StrikeFont.ADVANCE * scale;
        }
    }

    private static int textWidth(String text, int scale) {
        return Math.max(0, text.length() * StrikeFont.ADVANCE * scale - 2 * scale);
    }

    private static void inkLine(byte[] px, int s, double ax, double ay, double bx, double by) {
        double len = Math.hypot(bx - ax, by - ay);
        int steps = Math.max(1, (int) Math.ceil(len * 2));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            setInk(px, s, (int) Math.round(ax + (bx - ax) * t), (int) Math.round(ay + (by - ay) * t), INK);
        }
    }

    private static void fillRect(byte[] px, int s, int x0, int y0, int x1, int y1, int v) {
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) setInk(px, s, x, y, v);
    }

    private static void setInk(byte[] px, int s, int x, int y, int v) {
        if (x < 0 || y < 0 || x >= s || y >= s) return;
        int i = y * s + x;
        if ((px[i] & 0xFF) >= CHALK_LIGHT) return;
        px[i] = (byte) v;
    }

    // ---------------------------------------------------------------- 红粉笔：框、箭头、手写批注

    private static void drawChalk(byte[] px, StrikePhotoInput in) {
        StrikeTarget t = in.target;
        int s = in.size;
        Random r = new Random(in.seed ^ 0xC4A1CL);
        int nv = t.verts();
        double[] vx = new double[nv], vy = new double[nv];
        for (int i = 0; i < nv; i++) {
            vx[i] = t.px[i] - in.x0;
            vy[i] = t.pz[i] - in.z0;
        }
        int redraw = r.nextInt(nv);
        for (int i = 0; i < nv; i++) {
            int j = (i + 1) % nv;
            double dx = vx[j] - vx[i], dy = vy[j] - vy[i], len = Math.hypot(dx, dy);
            if (len < 1e-6) continue;
            double ux = dx / len, uy = dy / len;
            // 角点出头：手画的线不正好接上
            double o1 = 0.5 + r.nextDouble() * 2.0, o2 = 0.5 + r.nextDouble() * 2.0;
            double ax = vx[i] - ux * o1, ay = vy[i] - uy * o1, bx = vx[j] + ux * o2, by = vy[j] + uy * o2;
            chalkStroke(px, s, new double[]{ax, bx}, new double[]{ay, by}, 2.4, 0.7, r.nextLong());
            if (i == redraw) {
                double nx = -uy * 0.9, ny = ux * 0.9;
                chalkStroke(px, s, new double[]{ax + nx + ux * 3, bx + nx - ux * 4}, new double[]{ay + ny + uy * 3, by + ny - uy * 4},
                        1.5, 0.6, r.nextLong());
            }
        }
        if (!in.annotate) return;
        double cx = t.cx - in.x0, cy = t.cz - in.z0;
        double rad = 0;
        for (int i = 0; i < nv; i++) rad = Math.max(rad, Math.hypot(vx[i] - cx, vy[i] - cy));
        String l1 = t.code.isEmpty() ? "TGT" : t.code;
        String l2 = Math.round(StrikeConfig.REQUIRED_YIELD / 32.0) + "X32";
        double sc1 = 1.9, sc2 = 1.3, w1 = 0, lw = 0, lh = 0;
        // 八个方向里挑一个：批注框完全在照片内、不压印字区（胶片条/指北针/比例尺/曝光号）、不压目标框，离框最近；放不下就把字缩小再找
        double best = Double.MAX_VALUE, tailX = cx, tailY = cy, labX = 3, labY = 13, ux = 1, uy = 0;
        int rot = r.nextInt(8);
        for (int pass = 0; pass < 2 && best == Double.MAX_VALUE; pass++) {
            if (pass == 1) {
                sc1 = 1.4;
                sc2 = 1.0;
            }
            w1 = l1.length() * StrikeFont.ADVANCE * sc1;
            double w2 = l2.length() * StrikeFont.ADVANCE * sc2;
            lw = Math.max(w1, w2) + 4;
            lh = StrikeFont.H * (sc1 + sc2) + 8;
            for (int k = 0; k < 8; k++) {
                double ang = Math.PI / 4 * ((k + rot) % 8);
                double dx = Math.cos(ang), dy = Math.sin(ang);
                for (double extra = 6; extra <= 74; extra += 4) {
                    double tx = cx + dx * (rad + extra), ty = cy + dy * (rad + extra);
                    double lx = dx > 0.3 ? tx + 2 : dx < -0.3 ? tx - lw - 2 : tx - lw / 2;
                    double ly = dy > 0.3 ? ty + 2 : dy < -0.3 ? ty - lh - 2 : ty - lh / 2;
                    if (lx < 3 || ly < 3 || lx + lw > s - 3 || ly + lh > s - 3) continue;
                    if (overlapsMarks(lx, ly, lw, lh, s)) continue;
                    if (overlapsPolygon(lx, ly, lw, lh, vx, vy)) continue;
                    double score = extra + k * 0.01;
                    if (score < best) {
                        best = score;
                        tailX = tx;
                        tailY = ty;
                        labX = lx;
                        labY = ly;
                        ux = dx;
                        uy = dy;
                    }
                    break;
                }
            }
        }
        if (best == Double.MAX_VALUE) return;   // 实在没地方写就只画框
        double headX = cx + ux * (rad * 0.62 + 3), headY = cy + uy * (rad * 0.62 + 3);
        double bend = (r.nextDouble() - 0.5) * 8;
        double midX = (tailX + headX) / 2 - uy * bend, midY = (tailY + headY) / 2 + ux * bend;
        chalkStroke(px, s, new double[]{tailX, midX, headX}, new double[]{tailY, midY, headY}, 2.0, 0.5, r.nextLong());
        double ax = headX - midX, ay = headY - midY, al = Math.hypot(ax, ay);
        if (al > 1e-6) {
            ax /= al;
            ay /= al;
            for (int side = -1; side <= 1; side += 2) {
                double ang = Math.toRadians(150 * side);
                double hx = ax * Math.cos(ang) - ay * Math.sin(ang), hy = ax * Math.sin(ang) + ay * Math.cos(ang);
                chalkStroke(px, s, new double[]{headX, headX + hx * 7}, new double[]{headY, headY + hy * 7}, 1.9, 0.3, r.nextLong());
            }
        }
        chalkText(px, s, l1, labX + 2, labY + 2, sc1, r);
        chalkText(px, s, l2, labX + 4, labY + 2 + StrikeFont.H * sc1 + 5, sc2, r);
        double ul = labY + 2 + StrikeFont.H * sc1 + 2.5;
        chalkStroke(px, s, new double[]{labX + 1, labX + 1 + w1 - 2}, new double[]{ul + r.nextDouble(), ul + r.nextDouble() * 1.5}, 1.3, 0.4, r.nextLong());
    }

    /** 印字区：左上胶片条、右上指北针、左下比例尺、右下曝光号。 */
    private static boolean overlapsMarks(double x, double y, double w, double h, int s) {
        double[][] marks = {{0, 0, 92, 14}, {s - 18, 0, 18, 32}, {0, s - 18, 78, 18}, {s - 20, s - 14, 20, 14}};
        for (double[] m : marks) {
            if (x < m[0] + m[2] && x + w > m[0] && y < m[1] + m[3] && y + h > m[1]) return true;
        }
        return false;
    }

    /** 批注框是否压到目标框（框内或离边 3 px 内），按 2 px 网格采样。 */
    private static boolean overlapsPolygon(double x, double y, double w, double h, double[] vx, double[] vy) {
        int n = vx.length;
        for (double py = y; py <= y + h; py += 2) {
            for (double qx = x; qx <= x + w; qx += 2) {
                boolean in = false;
                double best = Double.MAX_VALUE;
                for (int i = 0, j = n - 1; i < n; j = i++) {
                    if ((vy[i] > py) != (vy[j] > py) && qx < vx[i] + (py - vy[i]) * (vx[j] - vx[i]) / (vy[j] - vy[i])) in = !in;
                    best = Math.min(best, StrikeTarget.segDist(qx, py, vx[j], vy[j], vx[i], vy[i]));
                }
                if (in || best < 3) return true;
            }
        }
        return false;
    }

    private static void chalkText(byte[] px, int s, String text, double x, double y, double scale, Random r) {
        double cx = x;
        double slant = 0.18;
        for (int ci = 0; ci < text.length(); ci++) {
            char c = text.charAt(ci);
            double jy = (r.nextDouble() - 0.5) * 1.6;
            for (int[] st : StrikeFont.strokes(c)) {
                int pts = st.length / 2;
                double[] xs = new double[Math.max(2, pts)], ys = new double[Math.max(2, pts)];
                for (int k = 0; k < pts; k++) {
                    double gx = st[2 * k], gy = st[2 * k + 1];
                    xs[k] = cx + (gx + (StrikeFont.H - gy) * slant) * scale + (r.nextDouble() - 0.5) * 0.8;
                    ys[k] = y + jy + gy * scale + (r.nextDouble() - 0.5) * 0.8;
                }
                if (pts == 1) {
                    xs[1] = xs[0] + 0.6;
                    ys[1] = ys[0] + 0.6;
                }
                chalkStroke(px, s, xs, ys, 1.6, 0.15, r.nextLong());
            }
            cx += StrikeFont.ADVANCE * scale;
        }
    }

    /** 粉笔一笔：沿折线走，法向小幅抖动、压力变粗细，按像素哈希漏笔（粉笔颗粒）。 */
    static void chalkStroke(byte[] px, int s, double[] xs, double[] ys, double width, double wobble, long salt) {
        double arc = 0;
        double phase = hash01(salt, 3, 0x9L) * Math.PI * 2;
        double lambda = 9 + hash01(salt, 5, 0xAL) * 10;
        for (int k = 0; k + 1 < xs.length; k++) {
            double ax = xs[k], ay = ys[k], bx = xs[k + 1], by = ys[k + 1];
            double len = Math.hypot(bx - ax, by - ay);
            int steps = Math.max(1, (int) Math.ceil(len / 0.4));
            double nx = len < 1e-9 ? 0 : -(by - ay) / len, ny = len < 1e-9 ? 0 : (bx - ax) / len;
            for (int i = 0; i <= steps; i++) {
                double t = i / (double) steps, a = arc + t * len;
                double wob = wobble * (Math.sin(2 * Math.PI * a / lambda + phase) * 0.7 + (noise1(a * 0.35, salt) - 0.5) * 1.2);
                double w = width * (0.75 + 0.5 * noise1(a * 0.12, salt + 7));
                stamp(px, s, ax + (bx - ax) * t + nx * wob, ay + (by - ay) * t + ny * wob, w, salt);
            }
            arc += len;
        }
    }

    private static void stamp(byte[] px, int s, double cx, double cy, double w, long salt) {
        double rad = Math.max(0.5, w * 0.5);
        int x0 = (int) Math.floor(cx - rad), x1 = (int) Math.floor(cx + rad);
        int y0 = (int) Math.floor(cy - rad), y1 = (int) Math.floor(cy + rad);
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (x < 0 || y < 0 || x >= s || y >= s) continue;
                double dd = Math.hypot(x + 0.5 - cx, y + 0.5 - cy);
                if (dd > rad) continue;
                double rel = dd / rad;
                double prob = rel < 0.45 ? 0.93 : (rel < 0.8 ? 0.72 : 0.42);
                if (hash01(x, y, 0xC7A1L) > prob) continue;
                int v = rel < 0.4 ? CHALK_HEAVY : (rel < 0.75 ? CHALK_MID : CHALK_LIGHT);
                int i = y * s + x;
                int cur = px[i] & 0xFF;
                if (cur < CHALK_LIGHT || v > cur) px[i] = (byte) v;
            }
        }
    }

    // ---------------------------------------------------------------- 工具

    private static boolean nearWater(StrikePhotoInput in, int x, int z) {
        int s = in.size;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                int xx = x + dx, zz = z + dz;
                if (xx < 0 || zz < 0 || xx >= s || zz >= s) continue;
                int j = zz * s + xx;
                if (in.observed[j] == 0 && in.water[j] != StrikePhotoInput.NO_WATER && in.water[j] > in.ground[j]) return true;
            }
        }
        return false;
    }

    private static int idx(int s, int x, int z) {
        x = x < 0 ? 0 : (x >= s ? s - 1 : x);
        z = z < 0 ? 0 : (z >= s ? s - 1 : z);
        return z * s + x;
    }

    static double luma(int argb) {
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        return (0.30 * r + 0.59 * g + 0.11 * b) / 255.0;
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static double hash01(long x, long y, long salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h ^= h >>> 30;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 27;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** 二维值噪声（平滑插值），scale 为格距。 */
    static double noise2(double x, double z, double scale, long salt) {
        double fx = x / scale, fz = z / scale;
        long ix = (long) Math.floor(fx), iz = (long) Math.floor(fz);
        double tx = fx - ix, tz = fz - iz;
        tx = tx * tx * (3 - 2 * tx);
        tz = tz * tz * (3 - 2 * tz);
        double a = hash01(ix, iz, salt), b = hash01(ix + 1, iz, salt), c = hash01(ix, iz + 1, salt), d = hash01(ix + 1, iz + 1, salt);
        return (a * (1 - tx) + b * tx) * (1 - tz) + (c * (1 - tx) + d * tx) * tz;
    }

    static double noise1(double x, long salt) {
        long ix = (long) Math.floor(x);
        double t = x - ix;
        t = t * t * (3 - 2 * t);
        return hash01(ix, 0, salt) * (1 - t) + hash01(ix + 1, 0, salt) * t;
    }
}
