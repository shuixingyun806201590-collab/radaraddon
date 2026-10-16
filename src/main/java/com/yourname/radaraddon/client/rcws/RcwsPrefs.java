package com.yourname.radaraddon.client.rcws;

/**
 * Client-only RCWS screen preferences, shared by all three stations. Saved by {@link RcwsClientConfig};
 * never sent to the server. Pure value type.
 *
 * @param fullHud  full display (true) or compact (H toggles)
 * @param thermal  thermal channel on (N cycles TV / white-hot / black-hot)
 * @param blackHot thermal polarity
 * @param fovStep  0 WFOV, 1 MFOV, 2 NFOV
 * @param sens     WASD slew sensitivity (Ctrl+wheel)
 * @param cues     lock / lost / laser tones
 */
public record RcwsPrefs(boolean fullHud, boolean thermal, boolean blackHot, int fovStep, float sens, boolean cues) {
    public static final RcwsPrefs DEFAULT = new RcwsPrefs(true, false, false, 0, RcwsFeel.SENS_DEFAULT, true);

    /** Out-of-range or corrupt values (hand-edited file) pulled back into range. */
    public RcwsPrefs sanitized() {
        return new RcwsPrefs(fullHud, thermal, blackHot, RcwsFeel.clampFov(fovStep), RcwsFeel.sanitizeSens(sens), cues);
    }

    public RcwsPrefs withFullHud(boolean v) {
        return new RcwsPrefs(v, thermal, blackHot, fovStep, sens, cues);
    }

    public RcwsPrefs withChannel(int channel) {
        int c = Math.floorMod(channel, 3);
        return new RcwsPrefs(fullHud, c > 0, c == 2 ? true : (c == 1 ? false : blackHot), fovStep, sens, cues);
    }

    public RcwsPrefs withFovStep(int v) {
        return new RcwsPrefs(fullHud, thermal, blackHot, RcwsFeel.clampFov(v), sens, cues);
    }

    public RcwsPrefs withSens(float v) {
        return new RcwsPrefs(fullHud, thermal, blackHot, fovStep, RcwsFeel.sanitizeSens(v), cues);
    }

    public int channel() {
        return RcwsFeel.channel(thermal, blackHot);
    }
}
