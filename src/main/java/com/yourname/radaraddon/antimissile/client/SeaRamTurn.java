package com.yourname.radaraddon.antimissile.client;

import com.yourname.radaraddon.antimissile.SeaRamBlockEntity;
import net.minecraft.util.Mth;

/** Client slew of the drawn turret toward the synced aim, at the bread CIWS rates (8 / 6 degrees per tick). */
public final class SeaRamTurn {
    private SeaRamTurn() {}

    public static float[] shown(SeaRamBlockEntity be, float pt) {
        long now = be.getLevel().getGameTime();
        float[] s = be.clientAim();
        if (Float.isNaN(s[0])) { s[0] = be.yaw(); s[1] = be.pitch(); be.clientAim(s, now); }
        long dt = Math.max(0, Math.min(40, now - be.clientAimAt()));
        if (dt > 0) {
            float dy = Mth.wrapDegrees(be.yaw() - s[0]);
            s[0] += Mth.clamp(dy, -8f * dt, 8f * dt);
            s[1] += Mth.clamp(be.pitch() - s[1], -6f * dt, 6f * dt);
            be.clientAim(s, now);
        }
        float dy = Mth.wrapDegrees(be.yaw() - s[0]);
        return new float[]{s[0] + Mth.clamp(dy, -8f * pt, 8f * pt), s[1] + Mth.clamp(be.pitch() - s[1], -6f * pt, 6f * pt)};
    }
}
