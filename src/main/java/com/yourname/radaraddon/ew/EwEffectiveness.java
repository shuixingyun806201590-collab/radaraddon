package com.yourname.radaraddon.ew;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** 相干假目标偏移：沿视线水平垂直方向，符号由舰 id 固定。 */
public final class EwEffectiveness {
    private EwEffectiveness() {}

    public static Vec3 offsetPos(Vec3 truePos, Vec3 observer, long shipId, float effect) {
        if (truePos == null) return Vec3.ZERO;
        double meters = EwBurnThrough.decoyOffsetM(effect);
        Vec3 from = observer != null ? observer : truePos.add(1, 0, 0);
        Vec3 los = truePos.subtract(from);
        double hx = los.x;
        double hz = los.z;
        double h = Math.hypot(hx, hz);
        Vec3 side;
        if (h < 1e-3) {
            side = new Vec3(1, 0, 0);
        } else {
            side = new Vec3(-hz / h, 0, hx / h);
        }
        double sign = (shipId & 1L) == 0L ? 1.0 : -1.0;
        return truePos.add(side.scale(sign * meters));
    }

    public static int pct(float effect) {
        return Mth.clamp(Math.round(effect * 100f), 0, 100);
    }
}
