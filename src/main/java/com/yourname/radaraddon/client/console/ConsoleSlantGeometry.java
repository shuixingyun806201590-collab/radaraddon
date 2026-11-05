package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsolePanelKind;
import net.minecraft.core.Direction;

/**
 * 斜台楔形几何（纯函数，{@link ConsoleSlantModel} 与测试 / 离线预览共用）。朝北作图：正面在 z = 0 一侧，
 * 斜面从 (y 0, z 0) 仰到 (y 1, z = tan30)，与 {@code ConsoleFaceFrame.of(SLANT)} 的面平面重合。
 */
public final class ConsoleSlantGeometry {

    public static final float K = (float) Math.tan(Math.toRadians(ConsolePanelKind.SLANT_DEG));

    private ConsoleSlantGeometry() {}

    /** 六面，每面 4 点逆时针（从外看）：0 斜面、1 背面、2 顶、3 底、4 西侧梯形、5 东侧梯形。 */
    public static float[][] faces() {
        float[] fb0 = {0, 0, 0}, fb1 = {1, 0, 0}, bb0 = {0, 0, 1}, bb1 = {1, 0, 1};
        float[] ft0 = {0, 1, K}, ft1 = {1, 1, K}, bt0 = {0, 1, 1}, bt1 = {1, 1, 1};
        return new float[][]{
                cat(fb1, fb0, ft0, ft1), cat(bb0, bb1, bt1, bt0), cat(ft0, bt0, bt1, ft1),
                cat(fb0, fb1, bb1, bb0), cat(fb0, bb0, bt0, ft0), cat(bb1, fb1, ft1, bt1)};
    }

    /** 贴图坐标（0..16）：斜面整张；其余按投影，不拉伸。 */
    public static float[] uv(int face) {
        switch (face) {
            case 0: return new float[]{0, 16, 16, 16, 16, 0, 0, 0};
            case 1: return new float[]{16, 16, 0, 16, 0, 0, 16, 0};
            case 2: return new float[]{0, K * 16, 0, 16, 16, 16, 16, K * 16};
            case 3: return new float[]{0, 0, 16, 0, 16, 16, 0, 16};
            case 4: return new float[]{0, 16, 16, 16, 16, 0, K * 16, 0};
            default: return new float[]{0, 16, 16, 16, 16 - K * 16, 0, 0, 0};
        }
    }

    public static int turns(Direction facing) {
        switch (facing) {
            case EAST: return 1;
            case SOUTH: return 2;
            case WEST: return 3;
            default: return 0;
        }
    }

    /** 绕方块中心俯视顺时针转 90° × turns（北 → 东）。 */
    public static float[] rotate(float[] p, int turns) {
        float[] out = p.clone();
        for (int i = 0; i < out.length; i += 3) {
            float x = out[i], z = out[i + 2];
            for (int t = 0; t < turns; t++) {
                float nx = 1 - z, nz = x;
                x = nx;
                z = nz;
            }
            out[i] = x;
            out[i + 2] = z;
        }
        return out;
    }

    public static float[] normal(float[] p) {
        float ax = p[3] - p[0], ay = p[4] - p[1], az = p[5] - p[2], bx = p[6] - p[0], by = p[7] - p[1], bz = p[8] - p[2];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        return new float[]{nx / l, ny / l, nz / l};
    }

    private static float[] cat(float[]... ps) {
        float[] out = new float[ps.length * 3];
        for (int i = 0; i < ps.length; i++) System.arraycopy(ps[i], 0, out, i * 3, 3);
        return out;
    }
}
