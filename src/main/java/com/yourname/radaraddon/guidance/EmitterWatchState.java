package com.yourname.radaraddon.guidance;

/** 辐射源抽样缓存。顶层类，禁止 {@code EmitterWatch$State}。 */
final class EmitterWatchState {
    final boolean radiating;
    final long checkedAt;

    EmitterWatchState(boolean radiating, long checkedAt) {
        this.radiating = radiating;
        this.checkedAt = checkedAt;
    }

    boolean radiating() {
        return radiating;
    }

    long checkedAt() {
        return checkedAt;
    }
}
