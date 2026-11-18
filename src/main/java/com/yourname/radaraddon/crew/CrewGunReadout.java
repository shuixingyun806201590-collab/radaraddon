package com.yourname.radaraddon.crew;

/**
 * CREW-P3: the gun's state for the sight - laid (on the point, steady), loaded, next round HE, and why it would not fire now
 * (CrewGunRules / back-end reason index, 0 = none). Top-level (status packet field source).
 */
public record CrewGunReadout(boolean laid, boolean loaded, boolean he, int reason) {
    public static final CrewGunReadout NONE = new CrewGunReadout(false, false, false, 0);

    public boolean ready() {
        return laid && loaded;
    }
}
