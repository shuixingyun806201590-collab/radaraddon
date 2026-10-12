package com.yourname.radaraddon.cannon;

/** 现代炮镜测距结果。顶层类，禁止做成 Ops 内部类。 */
public final class ModernCannonScopeLase {

    public static final ModernCannonScopeLase MISS = new ModernCannonScopeLase(false, 0, 0, 0, 0);

    public final boolean ok;
    public final int range;
    public final double x;
    public final double y;
    public final double z;

    public ModernCannonScopeLase(boolean ok, int range, double x, double y, double z) {
        this.ok = ok;
        this.range = range;
        this.x = x;
        this.y = y;
        this.z = z;
    }
}
