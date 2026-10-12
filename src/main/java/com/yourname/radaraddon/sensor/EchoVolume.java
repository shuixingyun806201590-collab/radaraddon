package com.yourname.radaraddon.sensor;

/** 有涂层的船的粗格子。0 空，1 实心未喷，2 实心且格子里有未过期涂层。 */
public final class EchoVolume {
    public static final int CAP = 4096;

    public final long shipId;
    public final int ox, oy, oz;
    public final int cell;
    public final int nx, ny, nz;
    public static final int RAYS = 9;

    public final byte[] cells;
    /** 每个方位 9 条射线打到的第一格：0 空，1 金属，2 涂层。五个波段共用。 */
    public final byte[] hitKind = new byte[36 * RAYS];
    public final boolean[] hitDone = new boolean[36];
    /**
     * 该方位最靠外那一格，相对船坞包围盒中心的水平偏移。
     * 没打到的方位是 NaN。画图落在这一格上，不能拿“沿视线的投影距离”当半径。
     */
    public final float[] hullX = nan36();
    public final float[] hullZ = nan36();
    /** 船坞包围盒中心。轮廓偏移相对这一点，和船上的世界坐标对齐。 */
    public double refX, refZ;
    public double lastHitX, lastHitZ;
    public int cursor;
    public boolean complete;
    public int hash;

    public EchoVolume(long shipId, int ox, int oy, int oz, int cell, int nx, int ny, int nz) {
        this.shipId = shipId;
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.cell = Math.max(2, cell);
        this.nx = Math.max(1, nx);
        this.ny = Math.max(1, ny);
        this.nz = Math.max(1, nz);
        this.cells = new byte[this.nx * this.ny * this.nz];
        this.refX = this.ox + this.nx * this.cell * 0.5;
        this.refZ = this.oz + this.nz * this.cell * 0.5;
    }

    private static float[] nan36() {
        float[] a = new float[36];
        java.util.Arrays.fill(a, Float.NaN);
        return a;
    }

    public int size() {
        return cells.length;
    }

    public int at(int ix, int iy, int iz) {
        if (ix < 0 || iy < 0 || iz < 0 || ix >= nx || iy >= ny || iz >= nz) return 0;
        return cells[(iz * ny + iy) * nx + ix] & 0xFF;
    }
}
