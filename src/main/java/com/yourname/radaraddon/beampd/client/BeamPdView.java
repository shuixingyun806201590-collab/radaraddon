package com.yourname.radaraddon.beampd.client;

import com.yourname.radaraddon.antimissile.SeaRamMode;
import com.yourname.radaraddon.beampd.BeamPdStatus;

import java.util.function.IntUnaryOperator;

/** LZ-1 panel snapshot decoded from the menu data (BeamPdStatus.D_*). Angles: Minecraft yaw, block-local. Top-level. */
public record BeamPdView(int energyK, int capK, int drawPerSec, int phase, SeaRamMode mode, boolean mobs, boolean leased,
                         int ecsDx, int ecsDy, int ecsDz, int leaseLeft, int weatherPct, int result, int source, int targetDist,
                         float targetYaw, float yaw, float pitch, int kills, int dosePct, boolean powered) {

    public static BeamPdView of(IntUnaryOperator d) {
        return new BeamPdView(d.applyAsInt(BeamPdStatus.D_ENERGY_K), d.applyAsInt(BeamPdStatus.D_CAP_K),
                d.applyAsInt(BeamPdStatus.D_DRAW_S) * 10, d.applyAsInt(BeamPdStatus.D_PHASE),
                SeaRamMode.fromCode(d.applyAsInt(BeamPdStatus.D_MODE)), d.applyAsInt(BeamPdStatus.D_MOBS) != 0,
                d.applyAsInt(BeamPdStatus.D_LEASED) != 0, (short) d.applyAsInt(BeamPdStatus.D_ECS_DX),
                (short) d.applyAsInt(BeamPdStatus.D_ECS_DY), (short) d.applyAsInt(BeamPdStatus.D_ECS_DZ),
                d.applyAsInt(BeamPdStatus.D_LEASE_LEFT), d.applyAsInt(BeamPdStatus.D_WEATHER), d.applyAsInt(BeamPdStatus.D_RESULT),
                d.applyAsInt(BeamPdStatus.D_SOURCE), (short) d.applyAsInt(BeamPdStatus.D_TGT_DIST),
                (short) d.applyAsInt(BeamPdStatus.D_TGT_BRG10) / 10f, (short) d.applyAsInt(BeamPdStatus.D_YAW10) / 10f,
                (short) d.applyAsInt(BeamPdStatus.D_PITCH10) / 10f, d.applyAsInt(BeamPdStatus.D_KILLS),
                d.applyAsInt(BeamPdStatus.D_DOSE_PCT), d.applyAsInt(BeamPdStatus.D_POWERED) != 0);
    }

    /** Compass bearing (north 0, east 90) of a Minecraft yaw. */
    public static int bearing(float yaw) { return Math.floorMod(Math.round(yaw + 180f), 360); }
}
