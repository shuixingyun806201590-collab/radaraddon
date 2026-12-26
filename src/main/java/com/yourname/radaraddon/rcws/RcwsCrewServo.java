package com.yourname.radaraddon.rcws;

/** Crew-operated RCWS traverse, in the real station's local angles (positive pitch down). One step per game tick. */
public final class RcwsCrewServo {
    private long lastTick=Long.MIN_VALUE;
    public boolean claim(long tick) { if(lastTick==tick) return false;lastTick=tick;return true; }
    public void reset() { lastTick=Long.MIN_VALUE; }
    public static final float YAW_PER_TICK=45f/20f,PITCH_PER_TICK=30f/20f;
    public static float[] step(float yaw,float pitch,float wantYaw,float wantPitch,float floor,float ceiling) {
        return step(yaw,pitch,wantYaw,wantPitch,floor,ceiling,YAW_PER_TICK * 20);
    }
    public static float[] step(float yaw,float pitch,float wantYaw,float wantPitch,float floor,float ceiling,float yawDps) {
        if (!Float.isFinite(yawDps) || yawDps <= 0) return null;
        float limit = Math.min(YAW_PER_TICK, yawDps / 20);
        if(!Float.isFinite(yaw) || !Float.isFinite(pitch) || !Float.isFinite(wantYaw) || !Float.isFinite(wantPitch)
            || !Float.isFinite(floor) || !Float.isFinite(ceiling) || floor>ceiling) return null;
        float dy=RcwsAimSolver.wrap(RcwsAimSolver.wrap(wantYaw)-RcwsAimSolver.wrap(yaw)),dp=RcwsAimSolver.clamp(wantPitch,floor,ceiling)-pitch;
        return new float[]{RcwsAimSolver.wrap(yaw+RcwsAimSolver.clamp(dy,-limit,limit)),
            RcwsAimSolver.clamp(pitch+RcwsAimSolver.clamp(dp,-PITCH_PER_TICK,PITCH_PER_TICK),floor,ceiling)};
    }
}
