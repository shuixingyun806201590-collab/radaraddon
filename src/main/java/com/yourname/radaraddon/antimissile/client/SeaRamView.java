package com.yourname.radaraddon.antimissile.client;

import com.yourname.radaraddon.antimissile.SeaRamControl;
import com.yourname.radaraddon.antimissile.SeaRamMode;

import java.util.function.IntUnaryOperator;

/**
 * RAM-1 panel snapshot, decoded from the menu data (SeaRamControl.D_*). Top-level record for the Screen path.
 * Angles are Minecraft yaw (0 = +Z), block-local (ship frame on a VS ship).
 */
public record SeaRamView(int ammo, int cooldown, float yaw, float pitch, SeaRamMode mode, boolean leased,
                         int ecsDx, int ecsDy, int ecsDz, int leaseLeft, int result, int source, int shotAge,
                         int targetDist, float targetYaw, boolean powered) {

    public static SeaRamView of(IntUnaryOperator d) {
        return new SeaRamView(d.applyAsInt(SeaRamControl.D_AMMO), d.applyAsInt(SeaRamControl.D_COOLDOWN),
                (short) d.applyAsInt(SeaRamControl.D_YAW10) / 10f, (short) d.applyAsInt(SeaRamControl.D_PITCH10) / 10f,
                SeaRamMode.fromCode(d.applyAsInt(SeaRamControl.D_MODE)), d.applyAsInt(SeaRamControl.D_LEASED) != 0,
                (short) d.applyAsInt(SeaRamControl.D_ECS_DX), (short) d.applyAsInt(SeaRamControl.D_ECS_DY),
                (short) d.applyAsInt(SeaRamControl.D_ECS_DZ), d.applyAsInt(SeaRamControl.D_LEASE_LEFT),
                d.applyAsInt(SeaRamControl.D_RESULT), d.applyAsInt(SeaRamControl.D_SOURCE),
                (short) d.applyAsInt(SeaRamControl.D_SHOT_AGE), (short) d.applyAsInt(SeaRamControl.D_TGT_DIST),
                (short) d.applyAsInt(SeaRamControl.D_TGT_BRG10) / 10f, d.applyAsInt(SeaRamControl.D_POWERED) != 0);
    }

    /** Compass bearing (north 0, east 90) of a Minecraft yaw. */
    public static int bearing(float yaw) {
        return Math.floorMod(Math.round(yaw + 180f), 360);
    }
}
