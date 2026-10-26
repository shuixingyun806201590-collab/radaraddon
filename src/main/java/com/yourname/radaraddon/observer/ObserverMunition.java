package com.yourname.radaraddon.observer;

/**
 * One munition in flight near the watched vehicle. launcherShipId is the VS ship judged to have fired it, or 0 when the
 * server could not tell (never a guess).
 */
public record ObserverMunition(int entityId, String label, long launcherShipId) {
    public static final int MAX_LABEL = 32;

    public boolean valid() {
        return entityId > 0 && label != null && label.length() <= MAX_LABEL && launcherShipId >= 0;
    }
}
