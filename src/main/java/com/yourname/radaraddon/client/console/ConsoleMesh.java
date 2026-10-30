package com.yourname.radaraddon.client.console;

import java.util.ArrayDeque;

/**
 * 操作台 3D 网格构建器（PL-008 A3，纯 Java，无 Minecraft 依赖）：自带仿射姿态栈（同 {@code PoseStack} 的后乘语义）+
 * 有厚度的带 UV 图元（方体、多边形柱、圆环），全部写进一个 {@link ConsoleMeshSink}。
 * 部件网格（{@link ConsolePartMesh}）、线缆（{@link ConsoleCableMesh}）、物品图标、离线预览都只走这里，保证同一份几何。
 * 约定：贴面图元的底面（−Z，贴着面板）不出面以省顶点；悬空图元传 {@code bottom = true}。
 */
public final class ConsoleMesh {

    /** 1 像素（1/16 方块）在部件局部坐标里的长度：部件单位 = 1 格 = 1/4 方块 = 4 px */
    public static final float PX = 0.25f;

    private final ConsoleMeshSink sink;
    private float[] m = identity();
    private final ArrayDeque<float[]> stack = new ArrayDeque<>();
    private int quads;
    /** 乘到所有颜色上的亮度（未通电压暗） */
    public float dim = 1f;

    public ConsoleMesh(ConsoleMeshSink sink) {
        this.sink = sink;
    }

    public int quads() {
        return quads;
    }

    // ------------------------------------------------------------------ 姿态

    private static float[] identity() {
        return new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
    }

    public void push() {
        stack.push(m.clone());
    }

    public void pop() {
        m = stack.pop();
    }

    public void translate(float x, float y, float z) {
        m[3] += m[0] * x + m[1] * y + m[2] * z;
        m[7] += m[4] * x + m[5] * y + m[6] * z;
        m[11] += m[8] * x + m[9] * y + m[10] * z;
    }

    /** 绕局部 X 轴转（度，右手）。 */
    public void rotX(float deg) {
        float c = cos(deg), s = sin(deg);
        for (int r = 0; r < 3; r++) {
            float a = m[r * 4 + 1], b = m[r * 4 + 2];
            m[r * 4 + 1] = a * c + b * s;
            m[r * 4 + 2] = -a * s + b * c;
        }
    }

    public void rotY(float deg) {
        float c = cos(deg), s = sin(deg);
        for (int r = 0; r < 3; r++) {
            float a = m[r * 4], b = m[r * 4 + 2];
            m[r * 4] = a * c - b * s;
            m[r * 4 + 2] = a * s + b * c;
        }
    }

    /** 绕局部 Z 轴（面法线）转，正 = 从 +Z 看逆时针。 */
    public void rotZ(float deg) {
        float c = cos(deg), s = sin(deg);
        for (int r = 0; r < 3; r++) {
            float a = m[r * 4], b = m[r * 4 + 1];
            m[r * 4] = a * c + b * s;
            m[r * 4 + 1] = -a * s + b * c;
        }
    }

    public void scale(float sx, float sy, float sz) {
        for (int r = 0; r < 3; r++) {
            m[r * 4] *= sx;
            m[r * 4 + 1] *= sy;
            m[r * 4 + 2] *= sz;
        }
    }

    private static float cos(float deg) {
        return (float) Math.cos(Math.toRadians(deg));
    }

    private static float sin(float deg) {
        return (float) Math.sin(Math.toRadians(deg));
    }

    // ------------------------------------------------------------------ 输出

    private void v(int sprite, float x, float y, float z, float u, float vv, float nx, float ny, float nz, int argb, boolean glow) {
        float wx = m[0] * x + m[1] * y + m[2] * z + m[3];
        float wy = m[4] * x + m[5] * y + m[6] * z + m[7];
        float wz = m[8] * x + m[9] * y + m[10] * z + m[11];
        float tx = m[0] * nx + m[1] * ny + m[2] * nz;
        float ty = m[4] * nx + m[5] * ny + m[6] * nz;
        float tz = m[8] * nx + m[9] * ny + m[10] * nz;
        float l = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (l > 1e-6f) {
            tx /= l;
            ty /= l;
            tz /= l;
        }
        sink.vertex(sprite, wx, wy, wz, u, vv, tx, ty, tz, argb, glow);
    }

    private int shade(int argb) {
        if (dim >= 1f) return argb;
        int r = (int) (((argb >> 16) & 255) * dim), g = (int) (((argb >> 8) & 255) * dim), b = (int) ((argb & 255) * dim);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** 任意四边形（局部坐标，逆时针）；法线自动由前三点算。 */
    public void quad(ConsolePartSprite sp, int argb, boolean glow,
                     float ax, float ay, float az, float au, float av,
                     float bx, float by, float bz, float bu, float bv,
                     float cx, float cy, float cz, float cu, float cv,
                     float dx, float dy, float dz, float du, float dv) {
        float e1x = bx - ax, e1y = by - ay, e1z = bz - az, e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
        float nx = e1y * e2z - e1z * e2y, ny = e1z * e2x - e1x * e2z, nz = e1x * e2y - e1y * e2x;
        if (nx * nx + ny * ny + nz * nz < 1e-12f) { // 退化（三角形：c == b）→ 用 a,c,d
            e1x = cx - ax; e1y = cy - ay; e1z = cz - az; e2x = dx - ax; e2y = dy - ay; e2z = dz - az;
            nx = e1y * e2z - e1z * e2y; ny = e1z * e2x - e1x * e2z; nz = e1x * e2y - e1y * e2x;
        }
        {
            // A3 r5：所有贴图都按几何 1:1 取像素（32 texel/方块）；材质起点按位置错开，贴花从贴图左上角取
            float[] uv = worldUv(sp.material, nx, ny, nz, ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz);
            au = uv[0]; av = uv[1]; bu = uv[2]; bv = uv[3]; cu = uv[4]; cv = uv[5]; du = uv[6]; dv = uv[7];
        }
        int s = sp.ordinal(), c = glow ? argb : shade(argb);
        v(s, ax, ay, az, au, av, nx, ny, nz, c, glow);
        v(s, bx, by, bz, bu, bv, nx, ny, nz, c, glow);
        v(s, cx, cy, cz, cu, cv, nx, ny, nz, c, glow);
        v(s, dx, dy, dz, du, dv, nx, ny, nz, c, glow);
        quads++;
    }

    /** 贴图密度：每单位（部件 = 1 格 = 1/4 方块）4 texel = 16 texel/方块，与原版方块同（A3 r6，用户"改成 16x16"） */
    public static final float TEXELS_PER_UNIT = 4f;

    /**
     * UV：按局部法线主轴把四点投到面上（Z 面 = x,−y；X 面 = y,−z；Y 面 = x,−z），乘恒定密度（4 texel/格 = 16/方块）；
     * 材质起点按位置错开（取模 8）免得每块都从同一角取样，贴花从 (0,0) 起（贴图左上角画成该面的实际像素尺寸）；
     * 超出 16 texel 的面整体等比缩进贴图。
     */
    static float[] worldUv(boolean material, float nx, float ny, float nz, float... p) {
        float ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
        float[] u = new float[4], v = new float[4];
        for (int i = 0; i < 4; i++) {
            float x = p[i * 3], y = p[i * 3 + 1], z = p[i * 3 + 2];
            if (az >= ax && az >= ay) { u[i] = x; v[i] = -y; }
            else if (ax >= ay) { u[i] = y; v[i] = -z; }
            else { u[i] = x; v[i] = -z; }
            u[i] *= TEXELS_PER_UNIT;
            v[i] *= TEXELS_PER_UNIT;
        }
        float[] out = new float[8];
        fit(u, out, 0, material);
        fit(v, out, 1, material);
        return out;
    }

    private static void fit(float[] c, float[] out, int k, boolean material) {
        float lo = Math.min(Math.min(c[0], c[1]), Math.min(c[2], c[3]));
        float hi = Math.max(Math.max(c[0], c[1]), Math.max(c[2], c[3]));
        float ext = hi - lo;
        float scale = ext > 16f ? 16f / ext : 1f;
        float start = material ? (float) Math.floorMod((int) Math.floor(lo), 8) : 0f;
        if (start + ext * scale > 16f) start = Math.max(0f, 16f - ext * scale);
        for (int i = 0; i < 4; i++) out[i * 2 + k] = start + (c[i] - lo) * scale;
    }

    // ------------------------------------------------------------------ 图元

    /**
     * 方体 [x0,x1]×[y0,y1]×[z0,z1]。{@code top} = 顶面（+Z）贴图矩形 {u0,v0,u1,v1}（u 沿 +x、v 沿 −y），
     * {@code side} = 四个侧面共用的矩形（u 沿边、v 沿 −z）。
     */
    public void box(float x0, float y0, float z0, float x1, float y1, float z1, ConsolePartSprite sp,
                    float[] top, float[] side, int argb, boolean glow, boolean bottom) {
        float u0 = top[0], v0 = top[1], u1 = top[2], v1 = top[3];
        quad(sp, argb, glow, x0, y0, z1, u0, v1, x1, y0, z1, u1, v1, x1, y1, z1, u1, v0, x0, y1, z1, u0, v0);
        float su0 = side[0], sv0 = side[1], su1 = side[2], sv1 = side[3];
        // −Y（下沿，朝观众下方）
        quad(sp, argb, glow, x0, y0, z0, su0, sv1, x1, y0, z0, su1, sv1, x1, y0, z1, su1, sv0, x0, y0, z1, su0, sv0);
        // +X
        quad(sp, argb, glow, x1, y0, z0, su0, sv1, x1, y1, z0, su1, sv1, x1, y1, z1, su1, sv0, x1, y0, z1, su0, sv0);
        // +Y
        quad(sp, argb, glow, x1, y1, z0, su0, sv1, x0, y1, z0, su1, sv1, x0, y1, z1, su1, sv0, x1, y1, z1, su0, sv0);
        // −X
        quad(sp, argb, glow, x0, y1, z0, su0, sv1, x0, y0, z0, su1, sv1, x0, y0, z1, su1, sv0, x0, y1, z1, su0, sv0);
        if (bottom) quad(sp, argb, glow, x0, y1, z0, u0, v0, x1, y1, z0, u1, v0, x1, y0, z0, u1, v1, x0, y0, z0, u0, v1);
    }

    /**
     * 正多边形柱（轴 = 局部 Z），{@code seg} 边，顶面按 {@code top} 矩形平面投影（贴图随几何一起转），
     * 侧面沿圆周平铺 {@code side}。{@code phase}：第一个顶点的角度（度，0 = +X）。
     */
    public void cyl(float cx, float cy, float z0, float z1, float r, int seg, float phase, ConsolePartSprite sp,
                    float[] top, float[] side, int argb, boolean glow, boolean bottom) {
        float[] xs = new float[seg], ys = new float[seg];
        for (int i = 0; i < seg; i++) {
            double a = Math.toRadians(phase + 360.0 * i / seg);
            xs[i] = cx + r * (float) Math.cos(a);
            ys[i] = cy + r * (float) Math.sin(a);
        }
        float su0 = side[0], sv0 = side[1], su1 = side[2], sv1 = side[3];
        for (int i = 0; i < seg; i++) {
            int j = (i + 1) % seg;
            float ua = su0 + (su1 - su0) * i / seg, ub = su0 + (su1 - su0) * (i + 1) / seg;
            quad(sp, argb, glow, xs[i], ys[i], z0, ua, sv1, xs[j], ys[j], z0, ub, sv1, xs[j], ys[j], z1, ub, sv0, xs[i], ys[i], z1, ua, sv0);
        }
        cap(xs, ys, z1, cx, cy, r, sp, top, argb, glow, false);
        if (bottom) cap(xs, ys, z0, cx, cy, r, sp, top, argb, glow, true);
    }

    /** 凸多边形面：扇形拆成 ⌈(n−2)/2⌉ 个四边形（最后一个可能退化为三角形）。 */
    private void cap(float[] xs, float[] ys, float z, float cx, float cy, float r, ConsolePartSprite sp, float[] t,
                     int argb, boolean glow, boolean flip) {
        int n = xs.length;
        float uc = (t[0] + t[2]) * 0.5f, vc = (t[1] + t[3]) * 0.5f, uh = (t[2] - t[0]) * 0.5f, vh = (t[3] - t[1]) * 0.5f;
        for (int i = 1; i + 1 < n; i += 2) {
            int a = 0, b = i, c = i + 1, d = Math.min(i + 2, n - 1);
            float ua = uc + (xs[a] - cx) / r * uh, va = vc - (ys[a] - cy) / r * vh;
            float ub = uc + (xs[b] - cx) / r * uh, vb = vc - (ys[b] - cy) / r * vh;
            float ucc = uc + (xs[c] - cx) / r * uh, vcc = vc - (ys[c] - cy) / r * vh;
            float ud = uc + (xs[d] - cx) / r * uh, vd = vc - (ys[d] - cy) / r * vh;
            if (!flip) {
                quad(sp, argb, glow, xs[a], ys[a], z, ua, va, xs[b], ys[b], z, ub, vb, xs[c], ys[c], z, ucc, vcc, xs[d], ys[d], z, ud, vd);
            } else {
                quad(sp, argb, glow, xs[a], ys[a], z, ua, va, xs[d], ys[d], z, ud, vd, xs[c], ys[c], z, ucc, vcc, xs[b], ys[b], z, ub, vb);
            }
        }
    }

    /** 圆环柱（外侧面 + 内侧面 + 顶面环带），轴 = 局部 Z。 */
    public void ring(float cx, float cy, float z0, float z1, float rIn, float rOut, int seg, ConsolePartSprite sp,
                     float[] top, float[] side, int argb, boolean glow) {
        ring(cx, cy, z0, z1, rIn, rOut, seg, sp, top, side, argb, glow, true);
    }

    /** {@code inner = false}：内侧壁被别的件（如灯罩）挡住时省掉。 */
    public void ring(float cx, float cy, float z0, float z1, float rIn, float rOut, int seg, ConsolePartSprite sp,
                     float[] top, float[] side, int argb, boolean glow, boolean inner) {
        float uc = (top[0] + top[2]) * 0.5f, vc = (top[1] + top[3]) * 0.5f, uh = (top[2] - top[0]) * 0.5f, vh = (top[3] - top[1]) * 0.5f;
        for (int i = 0; i < seg; i++) {
            double off = 180.0 / seg; // 平面朝轴向（多边形风，A3 r3）
            double a0 = Math.toRadians(off + 360.0 * i / seg), a1 = Math.toRadians(off + 360.0 * (i + 1) / seg);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float ox0 = cx + rOut * c0, oy0 = cy + rOut * s0, ox1 = cx + rOut * c1, oy1 = cy + rOut * s1;
            float ix0 = cx + rIn * c0, iy0 = cy + rIn * s0, ix1 = cx + rIn * c1, iy1 = cy + rIn * s1;
            float ua = side[0] + (side[2] - side[0]) * i / seg, ub = side[0] + (side[2] - side[0]) * (i + 1) / seg;
            quad(sp, argb, glow, ox0, oy0, z0, ua, side[3], ox1, oy1, z0, ub, side[3], ox1, oy1, z1, ub, side[1], ox0, oy0, z1, ua, side[1]);
            if (inner) quad(sp, argb, glow, ix1, iy1, z0, ub, side[3], ix0, iy0, z0, ua, side[3], ix0, iy0, z1, ua, side[1], ix1, iy1, z1, ub, side[1]);
            float k = rOut;
            quad(sp, argb, glow,
                    ix0, iy0, z1, uc + (ix0 - cx) / k * uh, vc - (iy0 - cy) / k * vh,
                    ox0, oy0, z1, uc + (ox0 - cx) / k * uh, vc - (oy0 - cy) / k * vh,
                    ox1, oy1, z1, uc + (ox1 - cx) / k * uh, vc - (oy1 - cy) / k * vh,
                    ix1, iy1, z1, uc + (ix1 - cx) / k * uh, vc - (iy1 - cy) / k * vh);
        }
    }

    /** 两点之间的方截面管（线缆一段）：4 个侧面，无端盖；{@code up} 给出截面朝向参考。 */
    public void tube(float ax, float ay, float az, float bx, float by, float bz, float w, ConsolePartSprite sp,
                     int light, int dark, boolean glow) {
        tube(ax, ay, az, bx, by, bz, w, sp, light, dark, glow, 4);
    }

    /** {@code sides} = 4（方管）、2（上面与一侧）或 1（远处只画上面，扁带）。 */
    public void tube(float ax, float ay, float az, float bx, float by, float bz, float w, ConsolePartSprite sp,
                     int light, int dark, boolean glow, int sides) {
        tube(ax, ay, az, bx, by, bz, w, sp, light, dark, glow, sides, null);
    }

    /** {@code hide}：法线与它同向（点积 &gt; 0.9）的那一面不出（贴着面板背面、永远看不见的一面）。 */
    public void tube(float ax, float ay, float az, float bx, float by, float bz, float w, ConsolePartSprite sp,
                     int light, int dark, boolean glow, int sides, float[] hide) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-5f) return;
        dx /= len; dy /= len; dz /= len;
        // 截面两轴：p ⟂ d（尽量水平），q = d × p
        float px, py, pz;
        if (Math.abs(dy) < 0.9f) { px = -dz; py = 0; pz = dx; } else { px = 1; py = 0; pz = 0; }
        float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
        px /= pl; py /= pl; pz /= pl;
        float qx = dy * pz - dz * py, qy = dz * px - dx * pz, qz = dx * py - dy * px;
        if (qy < 0 || (qy == 0 && qx < 0)) { qx = -qx; qy = -qy; qz = -qz; px = -px; py = -py; pz = -pz; }
        float h = w * 0.5f;
        float[][] c = {
                {px * h + qx * h, py * h + qy * h, pz * h + qz * h},
                {-px * h + qx * h, -py * h + qy * h, -pz * h + qz * h},
                {-px * h - qx * h, -py * h - qy * h, -pz * h - qz * h},
                {px * h - qx * h, py * h - qy * h, pz * h - qz * h}};
        float ul = Math.min(16f, len * 16f);
        for (int i = 0; i < sides; i++) {
            float[] e = c[i], f = c[(i + 1) % 4];
            if (hide != null) {
                float fx = e[0] + f[0], fy = e[1] + f[1], fz = e[2] + f[2], fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
                if (fl > 1e-6f && (fx * hide[0] + fy * hide[1] + fz * hide[2]) / fl > 0.9f) continue;
            }
            int col = i == 0 ? light : (i == 2 ? dark : blend(light, dark));
            quad(sp, col, glow,
                    ax + f[0], ay + f[1], az + f[2], 0, 12,
                    bx + f[0], by + f[1], bz + f[2], ul, 12,
                    bx + e[0], by + e[1], bz + e[2], ul, 4,
                    ax + e[0], ay + e[1], az + e[2], 0, 4);
        }
    }

    static int blend(int a, int b) {
        int r = (((a >> 16) & 255) + ((b >> 16) & 255)) / 2, g = (((a >> 8) & 255) + ((b >> 8) & 255)) / 2, bl = ((a & 255) + (b & 255)) / 2;
        return (a & 0xFF000000) | (r << 16) | (g << 8) | bl;
    }

    /** 整张贴图 */
    public static final float[] FULL = {0, 0, 16, 16};

    public static float[] uv(float u0, float v0, float u1, float v1) {
        return new float[]{u0, v0, u1, v1};
    }
}
