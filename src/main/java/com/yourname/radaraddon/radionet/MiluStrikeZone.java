package com.yourname.radaraddon.radionet;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 米露无破坏窗口。顶层类，禁止做成 EventBus 内部 record。
 */
public final class MiluStrikeZone {

    public final ResourceKey<Level> dim;
    public final Vec3 center;
    public final double radius2;
    public final long untilTick;

    public MiluStrikeZone(ResourceKey<Level> dim, Vec3 center, double radius, long untilTick) {
        this.dim = dim;
        this.center = center == null ? Vec3.ZERO : center;
        double r = Math.max(8.0, radius);
        this.radius2 = r * r;
        this.untilTick = untilTick;
    }

    public boolean covers(ResourceKey<Level> d, Vec3 p) {
        if (d == null || p == null || this.dim == null) return false;
        if (!this.dim.equals(d)) return false;
        return this.center.distanceToSqr(p) <= this.radius2;
    }
}
