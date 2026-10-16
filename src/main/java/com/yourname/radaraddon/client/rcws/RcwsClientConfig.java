package com.yourname.radaraddon.client.rcws;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Client-only RCWS screen preferences ({@code radaraddon-rcws-client.toml}, registered next to the pod's
 * {@code radaraddon-eo-tgp-client.toml}). Spec only: no Minecraft types, so a dedicated server can load
 * the class. Read when the screen opens, written when the operator changes a setting.
 */
public final class RcwsClientConfig {
    public static final String FILE = "radaraddon-rcws-client.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue FULL_HUD;
    public static final ForgeConfigSpec.BooleanValue THERMAL;
    public static final ForgeConfigSpec.BooleanValue BLACK_HOT;
    public static final ForgeConfigSpec.IntValue FOV_STEP;
    public static final ForgeConfigSpec.DoubleValue SLEW_SENS;
    public static final ForgeConfigSpec.BooleanValue CUES;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("rcws");
        FULL_HUD = b.comment("Full display (key row, scale numbers, range marks). H toggles.")
                .define("fullHud", RcwsPrefs.DEFAULT.fullHud());
        THERMAL = b.comment("Open the station feed in thermal. N cycles TV / white-hot / black-hot.")
                .define("thermal", RcwsPrefs.DEFAULT.thermal());
        BLACK_HOT = b.comment("Thermal polarity: black-hot when true.")
                .define("blackHot", RcwsPrefs.DEFAULT.blackHot());
        FOV_STEP = b.comment("Field of view step: 0 WFOV 40°, 1 MFOV 12°, 2 NFOV 4°. Mouse wheel.")
                .defineInRange("fovStep", RcwsPrefs.DEFAULT.fovStep(), 0, RcwsFeel.FOV_DEG.length - 1);
        SLEW_SENS = b.comment("WASD slew sensitivity. Ctrl+wheel.")
                .defineInRange("slewSens", 0.4, 0.05, 4.0);
        CUES = b.comment("Play lock / lost / laser tones.")
                .define("cues", RcwsPrefs.DEFAULT.cues());
        b.pop();
        SPEC = b.build();
    }

    private RcwsClientConfig() {}

    /** Sensitivity as written to the file: two decimals (steps are 0.05), so 0.4f is stored as 0.4. */
    static double stored(float sens) {
        return Math.round(RcwsFeel.sanitizeSens(sens) * 100.0) / 100.0;
    }

    public static boolean loaded() {
        return SPEC.isLoaded();
    }

    /** Saved preferences, or the defaults before the file is loaded. */
    public static RcwsPrefs load() {
        if (!loaded()) return RcwsPrefs.DEFAULT;
        return new RcwsPrefs(FULL_HUD.get(), THERMAL.get(), BLACK_HOT.get(), FOV_STEP.get(),
                SLEW_SENS.get().floatValue(), CUES.get()).sanitized();
    }

    /** Writes only what changed (Forge saves the file on set). No-op before the file is loaded. */
    public static void save(RcwsPrefs prefs) {
        if (!loaded() || prefs == null) return;
        RcwsPrefs p = prefs.sanitized();
        if (FULL_HUD.get() != p.fullHud()) FULL_HUD.set(p.fullHud());
        if (THERMAL.get() != p.thermal()) THERMAL.set(p.thermal());
        if (BLACK_HOT.get() != p.blackHot()) BLACK_HOT.set(p.blackHot());
        if (FOV_STEP.get() != p.fovStep()) FOV_STEP.set(p.fovStep());
        double sens = stored(p.sens());
        if (Math.abs(SLEW_SENS.get() - sens) > 1.0E-6) SLEW_SENS.set(sens);
        if (CUES.get() != p.cues()) CUES.set(p.cues());
    }
}
