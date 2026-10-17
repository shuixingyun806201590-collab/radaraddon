package com.yourname.radaraddon.aps;

/** Actual supported ammunition, grouped by registry ID. Ready means launcher cooldown is clear. */
public record EcsWeaponStock(String itemId, String translationKey, int loaded, int ready) {
    public static final int MAX_TYPES = 16;
    public static final int MAX_ROUNDS = 1_000_000;
    public EcsWeaponStock {
        if (itemId == null || itemId.isBlank() || itemId.length() > 128
                || translationKey == null || translationKey.isBlank() || translationKey.length() > 256
                || loaded <= 0 || loaded > MAX_ROUNDS || ready < 0 || ready > loaded)
            throw new IllegalArgumentException("Invalid ECS ammunition stock");
    }
    public int cooling() { return loaded - ready; }
}
