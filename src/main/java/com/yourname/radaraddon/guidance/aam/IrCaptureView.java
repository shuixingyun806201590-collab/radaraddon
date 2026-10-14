package com.yourname.radaraddon.guidance.aam;

/** 一拍红外测量。独立顶层类，给每拍观测和发射共用。 */
public final class IrCaptureView {
    public long own;
    public long candidate;
    public boolean present;
    public boolean friend;
    public boolean occluded = true;
    public double angle = 180.0;
    public double range = 1.0e9;
    public double heat;
    public double cone;
    public double maxRange;
}
