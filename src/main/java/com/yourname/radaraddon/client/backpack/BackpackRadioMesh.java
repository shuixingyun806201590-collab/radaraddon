package com.yourname.radaraddon.client.backpack;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 背负电台网格（BP-1，模型与贴图出自 GPT 的 {@code docs/ai/assets/backpack_radio_20261105}）：读三角化 OBJ，
 * 坐标原样保留（方块单位、玩家脚底原点、Y 向上、人体朝 -Z、背部 +Z），贴图 v 按 Minecraft 约定翻转（1 - vt.v），
 * 每个三角形按逆时针绕向求面法线（OBJ 没带法线）。鞭状天线（{@code whip*}）排在最后，物品图标可以不画它。
 * 纯逻辑，无 Minecraft 类型（离线测试直接用）。顶层类。
 */
public final class BackpackRadioMesh {
    /** 每个三角形：3 × (x, y, z, u, v) + 法线 (nx, ny, nz)。 */
    public static final int STRIDE = 18;

    public final float[] tris;
    /** 三角形总数，以及不含鞭状天线的前若干个。 */
    public final int count, iconCount;
    public final float minX, minY, minZ, maxX, maxY, maxZ;

    private BackpackRadioMesh(float[] tris, int count, int iconCount) {
        this.tris = tris;
        this.count = count;
        this.iconCount = iconCount;
        float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int t = 0; t < count; t++) {
            for (int k = 0; k < 3; k++) {
                int o = t * STRIDE + k * 5;
                for (int a = 0; a < 3; a++) {
                    lo[a] = Math.min(lo[a], tris[o + a]);
                    hi[a] = Math.max(hi[a], tris[o + a]);
                }
            }
        }
        boolean empty = count == 0;
        minX = empty ? 0 : lo[0];
        minY = empty ? 0 : lo[1];
        minZ = empty ? 0 : lo[2];
        maxX = empty ? 0 : hi[0];
        maxY = empty ? 0 : hi[1];
        maxZ = empty ? 0 : hi[2];
    }

    public static BackpackRadioMesh parse(BufferedReader in) throws IOException {
        List<float[]> v = new ArrayList<>(), vt = new ArrayList<>();
        List<float[]> body = new ArrayList<>(), whip = new ArrayList<>();
        boolean inWhip = false;
        String line;
        while ((line = in.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            String[] p = line.split("\\s+");
            switch (p[0]) {
                case "o", "g" -> inWhip = p.length > 1 && p[1].toLowerCase(Locale.ROOT).startsWith("whip");
                case "v" -> v.add(new float[]{f(p, 1), f(p, 2), f(p, 3)});
                case "vt" -> vt.add(new float[]{f(p, 1), p.length > 2 ? f(p, 2) : 0f});
                case "f" -> {
                    int n = p.length - 1;
                    if (n < 3) break;
                    int[][] c = new int[n][];
                    for (int i = 0; i < n; i++) c[i] = corner(p[i + 1], v.size(), vt.size());
                    for (int i = 1; i + 1 < n; i++) { // 多边形按扇形切三角
                        float[] t = tri(v, vt, c[0], c[i], c[i + 1]);
                        if (t != null) (inWhip ? whip : body).add(t);
                    }
                }
                default -> {
                }
            }
        }
        float[] all = new float[(body.size() + whip.size()) * STRIDE];
        int t = 0;
        for (float[] x : body) System.arraycopy(x, 0, all, STRIDE * t++, STRIDE);
        for (float[] x : whip) System.arraycopy(x, 0, all, STRIDE * t++, STRIDE);
        return new BackpackRadioMesh(all, t, body.size());
    }

    private static float f(String[] p, int i) {
        return i < p.length ? Float.parseFloat(p[i]) : 0f;
    }

    /** "a"、"a/b"、"a//c"、"a/b/c"；负数为倒数第几个。返回 {顶点下标, 贴图下标或 -1}（0 起）。 */
    private static int[] corner(String s, int nv, int nt) {
        String[] q = s.split("/", -1);
        int vi = idx(q[0], nv);
        int ti = q.length > 1 && !q[1].isEmpty() ? idx(q[1], nt) : -1;
        return new int[]{vi, ti};
    }

    private static int idx(String s, int n) {
        int i = Integer.parseInt(s);
        return i < 0 ? n + i : i - 1;
    }

    private static float[] tri(List<float[]> v, List<float[]> vt, int[] a, int[] b, int[] c) {
        if (bad(a[0], v.size()) || bad(b[0], v.size()) || bad(c[0], v.size())) return null;
        float[] out = new float[STRIDE];
        int[][] cs = {a, b, c};
        for (int k = 0; k < 3; k++) {
            float[] p = v.get(cs[k][0]);
            float[] uv = cs[k][1] >= 0 && cs[k][1] < vt.size() ? vt.get(cs[k][1]) : new float[]{0f, 1f};
            int o = k * 5;
            out[o] = p[0];
            out[o + 1] = p[1];
            out[o + 2] = p[2];
            out[o + 3] = uv[0];
            out[o + 4] = 1f - uv[1];
        }
        float ux = out[5] - out[0], uy = out[6] - out[1], uz = out[7] - out[2];
        float wx = out[10] - out[0], wy = out[11] - out[1], wz = out[12] - out[2];
        float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-9f) return null; // 退化三角形不画
        out[15] = nx / len;
        out[16] = ny / len;
        out[17] = nz / len;
        return out;
    }

    private static boolean bad(int i, int n) {
        return i < 0 || i >= n;
    }
}
