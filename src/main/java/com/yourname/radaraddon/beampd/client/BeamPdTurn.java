package com.yourname.radaraddon.beampd.client;

import com.yourname.radaraddon.antimissile.SeaRamMode;
import com.yourname.radaraddon.beampd.BeamPdBlockEntity;
import com.yourname.radaraddon.beampd.BeamPdTuning;
import net.minecraft.util.Mth;

/**
 * LZ-1 drawn pose from the synced state, after the art clips (animations.json): stowed and switched on = "scan" (yaw
 * +-45 about the rest heading, pitch 5..18, 6 s loop, doors shut, glow dark); a target = "deploy" (doors 0 -> 105 deg in
 * 0.7 s) then "track_fire" (glow 0.001 -> 1 in 0.2 s while lasing); no target = "stow" (doors shut in 1 s). The head slews
 * toward the synced aim at the server rates. Returns {yaw, pitch, door 0..1, glow 0..1}. Client only, top-level.
 */
public final class BeamPdTurn {
    private BeamPdTurn() {}

    static final int SCAN_TICKS = 120;

    /** Scan clip: yaw offset and pitch at a game time (triangle waves, art keys 0 / 3 / 6 s). */
    public static float[] scan(long t, float pt) {
        float u = (float) Math.floorMod(t, SCAN_TICKS) + pt;
        float tri = u < SCAN_TICKS / 2f ? u / (SCAN_TICKS / 2f) : 2f - u / (SCAN_TICKS / 2f);
        return new float[]{-45f + 90f * tri, 5f + 13f * tri};
    }

    public static float[] shown(BeamPdBlockEntity be, float pt) {
        long now = be.getLevel().getGameTime();
        float[] s = be.clientShown();
        int phase = be.phase();
        float rest = BeamPdBlockEntity.restYaw(be.getBlockState());
        boolean scanning = phase == BeamPdTuning.P_STOWED && be.mode() != SeaRamMode.OFF;
        float[] sc = scan(now, 0);
        float wantYaw = scanning ? rest + sc[0] : be.yaw();
        float wantPitch = scanning ? sc[1] : phase == BeamPdTuning.P_STOWED ? 0f : be.pitch();
        float wantDoor = phase == BeamPdTuning.P_OPENING || phase == BeamPdTuning.P_READY || phase == BeamPdTuning.P_LASING ? 1f : 0f;
        float wantGlow = phase == BeamPdTuning.P_LASING ? 1f : 0f;
        if (Float.isNaN(s[0])) { s[0] = wantYaw; s[1] = wantPitch; s[2] = wantDoor; s[3] = wantGlow; be.clientShown(now); }
        long dt = Math.max(0, Math.min(40, now - be.clientShownAt()));
        if (dt > 0) {
            step(s, wantYaw, wantPitch, wantDoor, wantGlow, dt);
            be.clientShown(now);
        }
        float[] out = s.clone();
        step(out, wantYaw, wantPitch, wantDoor, wantGlow, pt);
        return out;
    }

    private static void step(float[] s, float yaw, float pitch, float door, float glow, float dt) {
        s[0] += Mth.clamp(Mth.wrapDegrees(yaw - s[0]), -BeamPdTuning.YAW_RATE * dt, BeamPdTuning.YAW_RATE * dt);
        s[1] += Mth.clamp(pitch - s[1], -BeamPdTuning.PITCH_RATE * dt, BeamPdTuning.PITCH_RATE * dt);
        float dRate = (door > s[2] ? 1f / BeamPdTuning.DEPLOY_TICKS : 1f / BeamPdTuning.STOW_TICKS) * dt;
        s[2] += Mth.clamp(door - s[2], -dRate, dRate);
        float gRate = dt / (float) BeamPdTuning.GLOW_TICKS;
        s[3] += Mth.clamp(glow - s[3], -gRate, gRate);
    }
}
