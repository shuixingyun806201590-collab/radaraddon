package com.yourname.radaraddon.bench;

public enum BenchEndReason {
    BLUE_WIN,
    RED_WIN,
    TIMEOUT,
    ABORT_SPAWN,
    ABORT_NOT_PILOTED,
    ABORT,
    /** W3：requireRadiating 的一队在 SETTLE 期间没有任何非 JAMMER 辐射源（原理图没装本模组雷达）。 */
    ABORT_NO_RADAR
}
