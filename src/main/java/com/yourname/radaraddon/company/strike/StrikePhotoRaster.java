package com.yourname.radaraddon.company.strike;

import java.util.Set;
import java.util.function.IntBinaryOperator;

/**
 * 把城市快照与规划栅格化进 {@link StrikePhotoInput}（纯 Java，工作线程）。
 * 格键与 CityPlan.cell 一致：{@code (x << 32) | (z & 0xffffffff)}。
 */
public final class StrikePhotoRaster {

    private StrikePhotoRaster() {}

    public static long cell(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    public static int cellX(long c) {
        return (int) (c >> 32);
    }

    public static int cellZ(long c) {
        return (int) c;
    }

    /** 地面与水面：ground/water 按世界 (x,z) 取值，water 无水返回 Integer.MIN_VALUE。 */
    public static void terrain(StrikePhotoInput in, IntBinaryOperator ground, IntBinaryOperator water) {
        int s = in.size;
        for (int z = 0; z < s; z++) {
            for (int x = 0; x < s; x++) {
                int i = z * s + x, wx = in.x0 + x, wz = in.z0 + z;
                in.ground[i] = ground.applyAsInt(wx, wz);
                int w = water.applyAsInt(wx, wz);
                in.water[i] = w == Integer.MIN_VALUE ? StrikePhotoInput.NO_WATER : w;
            }
        }
    }

    /** 一栋房：rect = {x0,z0,x1,z1}（两端含），cells 非空时只画这些格（斜向地块）；topY = 屋顶绝对高。 */
    public static void house(StrikePhotoInput in, int[] rect, Set<Long> cells, int topY, int id) {
        if (rect == null || rect.length < 4) return;
        int x0 = Math.max(Math.min(rect[0], rect[2]), in.x0), x1 = Math.min(Math.max(rect[0], rect[2]), in.x0 + in.size - 1);
        int z0 = Math.max(Math.min(rect[1], rect[3]), in.z0), z1 = Math.min(Math.max(rect[1], rect[3]), in.z0 + in.size - 1);
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                if (cells != null && !cells.contains(cell(x, z))) continue;
                int i = in.index(x, z);
                if (i < 0) continue;
                int h = Math.max(1, Math.min(Short.MAX_VALUE, topY - in.ground[i]));
                in.build[i] = (short) h;
                in.buildId[i] = id;
                in.street[i] = StrikePhotoInput.ST_NONE;
                if (in.water[i] != StrikePhotoInput.NO_WATER && in.water[i] > in.ground[i]) in.ground[i] = in.water[i];
            }
        }
    }

    /**
     * 城镇建造日志（{@link StrikePhotoInput#townTop}）：比地面高 {@link #JOURNAL_ROOF} 格以上的列当屋顶（同高的连成一栋的色调），
     * 贴近地面的列当整平过的地面（改地面高、去掉水）。在规划之后调用，覆盖规划（日志是实际写下的）。
     */
    public static void journal(StrikePhotoInput in) {
        for (int i = 0; i < in.townTop.length; i++) {
            int top = in.townTop[i];
            if (top == Integer.MIN_VALUE) continue;
            int g = in.ground[i];
            if (in.water[i] != StrikePhotoInput.NO_WATER && in.water[i] > g) g = in.water[i];
            int h = top - g;
            if (h >= JOURNAL_ROOF) {
                in.build[i] = (short) Math.min(Short.MAX_VALUE, h);
                in.buildId[i] = 0x7000_0000 | (top & 0xFFFF);
                in.street[i] = StrikePhotoInput.ST_NONE;
            } else if (h >= -6) {
                in.ground[i] = top;
                in.water[i] = StrikePhotoInput.NO_WATER;
                if (in.build[i] > 0 && h < 2) { in.build[i] = 0; in.buildId[i] = 0; }
            }
        }
    }

    public static final int JOURNAL_ROOF = 3;

    /** 一格铺装；不盖房子。造在水上的铺装（码头、桥）把该格当陆地。 */
    public static void paved(StrikePhotoInput in, long cellKey, byte kind) {
        int i = in.index(cellX(cellKey), cellZ(cellKey));
        if (i < 0 || in.build[i] > 0) return;
        in.street[i] = kind;
        if (in.water[i] != StrikePhotoInput.NO_WATER && in.water[i] > in.ground[i]) {
            in.ground[i] = in.water[i];
            in.water[i] = StrikePhotoInput.NO_WATER;
        }
    }
}
