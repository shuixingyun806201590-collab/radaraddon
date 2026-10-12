package com.yourname.radaraddon.flight;

/** Reusable output. The runtime commits only valid results and owns collision along all four segments. */
public final class FlightStepResult {
    public static final int OK = 0, INVALID_INPUT = 1, NUMERIC_FAILURE = 2;
    public final MunitionState nextState = new MunitionState();
    public final double[] pathX = new double[5], pathY = new double[5], pathZ = new double[5];
    public boolean valid;
    public int statusCode = INVALID_INPUT;
}
