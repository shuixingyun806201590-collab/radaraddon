package com.yourname.radaraddon.client.hmd;

/** HMD 世界点投影。必须独立顶层类，禁止 {@code AirborneHmdHud$HudPos}。 */
public final class AirborneHmdHudPos {
    public final int x, y;
    public final boolean onScreen;

    public AirborneHmdHudPos(int x, int y, boolean onScreen) {
        this.x = x;
        this.y = y;
        this.onScreen = onScreen;
    }
}
