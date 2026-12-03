package com.yourname.radaraddon.radar;

/** Shared server/wire/display states. Selection is not a fire-control solution. */
public final class AirborneCaptureState {
    public static final byte CANDIDATE = 0;
    public static final byte ACQUIRING = 1;
    public static final byte TRACKING = 2;
    public static final byte MEMORY = 3;
    public static final byte LOST = 4;
    public static final float MAX_POSITION_ERROR = 1_000_000f;
    public static final float MAX_VELOCITY_ERROR = 100_000f;

    private AirborneCaptureState() {}

    public static int sanitize(int state) {
        return state >= CANDIDATE && state <= LOST ? state : LOST;
    }

    public static float progress(float value) {
        return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : 0f;
    }

    public static boolean validErrors(float position, float velocity) {
        return Float.isFinite(position) && position >= 0f && Float.isFinite(velocity) && velocity >= 0f;
    }

    public static float positionError(float value) {
        return Float.isFinite(value) && value >= 0f ? Math.min(MAX_POSITION_ERROR, value) : MAX_POSITION_ERROR;
    }

    public static float velocityError(float value) {
        return Float.isFinite(value) && value >= 0f ? Math.min(MAX_VELOCITY_ERROR, value) : MAX_VELOCITY_ERROR;
    }
}
