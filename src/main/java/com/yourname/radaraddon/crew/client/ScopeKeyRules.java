package com.yourname.radaraddon.crew.client;

/**
 * SCOPE-M1 (card 3.5, acceptance 4.1 #8): whether a vanilla key's clicks are eaten this tick - an M1 sight is open, no screen
 * is up, and the vanilla key is bound to the same key as one of the sight's keys. Esc (256) and F1-F12 (290-301) never.
 * Review 8.6 L1: only the key codes are compared, not the input type (keyboard / mouse button); mouse buttons are 0-7 and no
 * keyboard key has those codes, so a mix-up needs a deliberately odd binding (and would only eat that vanilla click).
 * Pure (GLFW key codes as ints). Top-level.
 */
public final class ScopeKeyRules {
    private ScopeKeyRules() {}

    public static final int ESC = 256, F1 = 290, F12 = 301;

    public static boolean swallow(boolean sightOpen, boolean screenUp, int vanillaKey, int[] sightKeys) {
        if (!sightOpen || screenUp || vanillaKey == ESC || (vanillaKey >= F1 && vanillaKey <= F12) || vanillaKey < 0) return false;
        for (int k : sightKeys) if (k == vanillaKey) return true;
        return false;
    }
}
