package com.yourname.radaraddon.client.hmd;

/** HMD 主目标投影。必须独立顶层类，禁止 {@code AirborneHmdHud$TdResult}。 */
public final class AirborneHmdTdResult {
    public int x = Integer.MIN_VALUE;
    public int y = Integer.MIN_VALUE;
    public boolean onScreen;
    public boolean locked;
    public double dist;
    public boolean inAse;
}
