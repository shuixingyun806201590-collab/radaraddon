package com.yourname.radaraddon.crew;

/**
 * CREW-P3: the gun's state for the sight - laid (on the point, steady), loaded, next round HE, and why it would not fire now
 * (CrewGunRules / back-end reason index, 0 = none). Top-level (status packet field source).
 */
public record CrewGunReadout(boolean laid, boolean loaded, boolean he, int reason, boolean shotKnown) {
    public static final CrewGunReadout NONE = new CrewGunReadout(false, false, false, 0);

    /**
     * P3's shape. SCOPE-M1 (review R2): {@code he} is the kind of the last shot pushed into the breech
     * ({@code CrewLoadStep.lastShotKind}, set on loading - not the last fired); {@code shotKnown} = one was pushed in and the gun
     * is loaded (an empty breech shows no letter).
     */
    public CrewGunReadout(boolean laid, boolean loaded, boolean he, int reason) {
        this(laid, loaded, he, reason, false);
    }

    public boolean ready() {
        return laid && loaded;
    }
}
