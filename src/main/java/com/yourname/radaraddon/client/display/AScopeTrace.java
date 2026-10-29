package com.yourname.radaraddon.client.display;

/** A 显一条扫迹（每像素列的幅度 0..1）与生成时刻；余辉按年龄衰减（{@link AScopePainter}）。 */
public final class AScopeTrace {

    public final float[] amp;
    public final long timeMs;

    public AScopeTrace(float[] amp, long timeMs) {
        this.amp = amp;
        this.timeMs = timeMs;
    }
}
