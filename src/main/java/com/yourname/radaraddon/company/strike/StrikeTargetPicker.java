package com.yourname.radaraddon.company.strike;

import java.util.Random;

/**
 * 从城市几何挑一块轰炸区（纯函数，确定性）：以某个攻城区种子点为中心，画一个随机旋转、顶点略抖的四边形，
 * 边长 2·BOX_HALF_MIN..2·BOX_HALF_MAX，整个框落在城心 BOX_IN_CITY·半径 的圆盘内。
 */
public final class StrikeTargetPicker {

    private StrikeTargetPicker() {}

    /**
     * @param zoneX     候选区中心 x（攻城区种子；空则用城心）
     * @param zoneZ     候选区中心 z
     * @param zoneNames 候选区名字（与 zoneX 等长，可为 null）
     * @param zoneTags  候选区字母（"A".."D" 或空），用于代号
     */
    public static StrikeTarget pick(int slot, String city, int cityX, int cityZ, int radius,
                                    int[] zoneX, int[] zoneZ, String[] zoneNames, String[] zoneTags, long seed) {
        Random rng = new Random(seed * 0x9E3779B97F4A7C15L + 0x5851F42D4C957F2DL);
        int n = zoneX == null ? 0 : Math.min(zoneX.length, zoneZ.length);
        int pickI = n == 0 ? -1 : rng.nextInt(n);
        double zx = pickI < 0 ? cityX : zoneX[pickI];
        double zz = pickI < 0 ? cityZ : zoneZ[pickI];
        String sector = pickI >= 0 && zoneNames != null && pickI < zoneNames.length && zoneNames[pickI] != null
                ? zoneNames[pickI] : "市中心";
        String tag = pickI >= 0 && zoneTags != null && pickI < zoneTags.length && zoneTags[pickI] != null
                && !zoneTags[pickI].isEmpty() ? zoneTags[pickI] : String.valueOf((char) ('A' + Math.floorMod(slot, 26)));
        String code = tag + "-" + (1 + rng.nextInt(9));

        double ha = StrikeConfig.BOX_HALF_MIN + rng.nextInt(StrikeConfig.BOX_HALF_MAX - StrikeConfig.BOX_HALF_MIN + 1);
        double hb = StrikeConfig.BOX_HALF_MIN + rng.nextInt(StrikeConfig.BOX_HALF_MAX - StrikeConfig.BOX_HALF_MIN + 1);
        double ang = rng.nextDouble() * Math.PI * 0.5;
        double[][] local = {{-ha, -hb}, {ha, -hb}, {ha, hb}, {-ha, hb}};
        double[] jx = new double[4], jz = new double[4];
        for (int i = 0; i < 4; i++) {
            jx[i] = (rng.nextDouble() * 2 - 1) * 3.0;
            jz[i] = (rng.nextDouble() * 2 - 1) * 3.0;
        }
        double limit = Math.max(8.0, radius * StrikeConfig.BOX_IN_CITY);
        double cs = Math.cos(ang), sn = Math.sin(ang);
        double scale = 1.0;
        int[] px = new int[4], pz = new int[4];
        for (int iter = 0; iter < 200; iter++) {
            boolean fits = true;
            for (int i = 0; i < 4; i++) {
                double lx = local[i][0] * scale + jx[i], lz = local[i][1] * scale + jz[i];
                double wx = zx + lx * cs - lz * sn, wz = zz + lx * sn + lz * cs;
                px[i] = (int) Math.round(wx);
                pz[i] = (int) Math.round(wz);
                double dx = px[i] - cityX, dz = pz[i] - cityZ;
                if (dx * dx + dz * dz > limit * limit) fits = false;
            }
            if (fits) break;
            // 先把中心往城心拉，拉到城心还放不下再缩框（最小到半边 MIN 的一半）
            double dx = cityX - zx, dz = cityZ - zz, d = Math.sqrt(dx * dx + dz * dz);
            if (d > 2.0) {
                double step = Math.min(d, 4.0);
                zx += dx / d * step;
                zz += dz / d * step;
            } else {
                zx = cityX;
                zz = cityZ;
                scale = Math.max(0.5, scale - 0.05);
            }
        }
        int sx = 0, sz = 0;
        for (int i = 0; i < 4; i++) { sx += px[i]; sz += pz[i]; }
        int size = StrikeConfig.PHOTO_PX;
        int fx = Math.round(sx / 4f) - size / 2, fz = Math.round(sz / 4f) - size / 2;
        return new StrikeTarget(slot, city, sector, code, cityX, cityZ, radius, px, pz, fx, fz, size,
                StrikeConfig.RECORD_RADIUS, seed);
    }
}
