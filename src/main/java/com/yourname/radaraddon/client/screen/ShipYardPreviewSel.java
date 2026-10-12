package com.yourname.radaraddon.client.screen;

/** 船坞展开预览选中项。必须独立顶层类，禁止 {@code ShipYardScreen$PreviewSel}。 */
public final class ShipYardPreviewSel {
    public final byte[] top, side, front, back;
    public final byte[] topElev, sideElev, topLayer, sideLayer;
    public final int blocks, sx, sy, sz;
    public final String analysis;

    public ShipYardPreviewSel(byte[] top, byte[] side, byte[] front, byte[] back,
                              byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                              int blocks, int sx, int sy, int sz, String analysis) {
        this.top = top;
        this.side = side;
        this.front = front;
        this.back = back;
        this.topElev = topElev;
        this.sideElev = sideElev;
        this.topLayer = topLayer;
        this.sideLayer = sideLayer;
        this.blocks = blocks;
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.analysis = analysis;
    }
}
