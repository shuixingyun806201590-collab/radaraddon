package com.yourname.radaraddon.company.strike;

import java.util.Arrays;

/**
 * 侦察照片的全部输入（纯数组，行优先：下标 = (z − z0)·size + (x − x0)，第 0 行是北）。
 * 服务端线程只填 {@link #observed}/{@link #observedY}（已加载区块）；其余由工作线程从城市快照与规划栅格化。
 */
public final class StrikePhotoInput {

    public static final int NO_WATER = Integer.MIN_VALUE;
    public static final byte ST_NONE = 0, ST_ROAD = 1, ST_WALK = 2, ST_PLAZA = 3, ST_QUAY = 4, ST_RAIL = 5, ST_RUNWAY = 6;

    public final int size, x0, z0;
    /** 地面高（建城前快照）。 */
    public final int[] ground;
    /** 水面高，无水 = {@link #NO_WATER}。 */
    public final int[] water;
    /** 房屋高出地面的格数，0 无房。 */
    public final short[] build;
    /** 房屋编号（同一栋屋顶色调一致），0 无。 */
    public final int[] buildId;
    /** 铺装类 ST_*。 */
    public final byte[] street;
    /** 已加载区块的真实地图色 ARGB，0 = 未加载（用合成画面）。 */
    public final int[] observed;
    /** 已加载区块的真实表面高（含房屋、弹坑）。 */
    public final int[] observedY;
    /** 城镇建造日志：每列最高的已写方块 y，Integer.MIN_VALUE = 没写过（服务端线程填）。 */
    public final int[] townTop;

    public StrikeTarget target;
    public String filmCode = "F-0000";
    public String dateText = "";
    public long seed;
    /** 画粉笔箭头和手写批注（关掉只画框，测试用）。 */
    public boolean annotate = true;

    public StrikePhotoInput(int size, int x0, int z0) {
        if (size < 16 || size > 256) throw new IllegalArgumentException("photo size " + size);
        this.size = size;
        this.x0 = x0;
        this.z0 = z0;
        int n = size * size;
        ground = new int[n];
        water = new int[n];
        Arrays.fill(water, NO_WATER);
        build = new short[n];
        buildId = new int[n];
        street = new byte[n];
        observed = new int[n];
        observedY = new int[n];
        townTop = new int[n];
        Arrays.fill(townTop, Integer.MIN_VALUE);
    }

    /**
     * 诊断用（用户 11-09“照片什么也没有”）：照片里各类像素有多少、已加载真实色有几种、高度范围。
     * 形如 {@code frame -238,57 160 | house 0 street 0 water 812 | observed 9216 colours 1 y 70..70 | ground 63..81}。
     */
    public String stats() {
        int town = 0;
        for (int v : townTop) if (v != Integer.MIN_VALUE) town++;
        int house = 0, st = 0, wet = 0, obs = 0, gMin = Integer.MAX_VALUE, gMax = Integer.MIN_VALUE, oMin = Integer.MAX_VALUE, oMax = Integer.MIN_VALUE;
        java.util.Set<Integer> colours = new java.util.HashSet<>();
        for (int i = 0; i < ground.length; i++) {
            if (build[i] > 0) house++;
            if (street[i] != ST_NONE) st++;
            if (water[i] != NO_WATER && water[i] > ground[i]) wet++;
            gMin = Math.min(gMin, ground[i]);
            gMax = Math.max(gMax, ground[i]);
            if (observed[i] != 0) {
                obs++;
                if (colours.size() < 64) colours.add(observed[i]);
                oMin = Math.min(oMin, observedY[i]);
                oMax = Math.max(oMax, observedY[i]);
            }
        }
        return "frame " + x0 + "," + z0 + " " + size + " | journal " + town + " house " + house + " street " + st + " water " + wet
                + " | observed " + obs + " colours " + colours.size() + (obs > 0 ? " y " + oMin + ".." + oMax : "")
                + " | ground " + gMin + ".." + gMax;
    }

    public int index(int x, int z) {
        int ix = x - x0, iz = z - z0;
        if (ix < 0 || iz < 0 || ix >= size || iz >= size) return -1;
        return iz * size + ix;
    }
}
