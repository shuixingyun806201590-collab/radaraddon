package com.yourname.radaraddon.client;

import net.minecraftforge.common.ForgeConfigSpec;

/** SFX-HIT-1 / VFX-HIT-1 client switches ({@code radaraddon-hitsfx-client.toml}). Spec only, no Minecraft types. */
public final class HitSfxClientConfig {
    public static final String FILE = "radaraddon-hitsfx-client.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue INDEPENDENT_AUDIO;
    public static final ForgeConfigSpec.DoubleValue ROTOR_VOLUME;
    public static boolean independentAudio() { return get(INDEPENDENT_AUDIO, true); }

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue FLYBY;
    public static final ForgeConfigSpec.BooleanValue REPLACE_CBC;
    public static final ForgeConfigSpec.DoubleValue VOLUME;
    public static final ForgeConfigSpec.BooleanValue VFX_ENABLED;
    public static final ForgeConfigSpec.DoubleValue VFX_INTENSITY;
    public static final ForgeConfigSpec.BooleanValue MARKER_ENABLED;
    public static final ForgeConfigSpec.BooleanValue MARKER_AUDIO_ENABLED;
    public static final ForgeConfigSpec.DoubleValue MARKER_VOLUME;

    public static final ForgeConfigSpec.BooleanValue MASK_BREATH;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("audio");
        INDEPENDENT_AUDIO = b.comment("Mix radaraddon events on one Java Sound output. Disable for vanilla playback.")
                .define("independentAudio", true);
        ROTOR_VOLUME = b.comment("Rotor and aircraft engine loop volume multiplier. 0 mutes the loops, 1 uses the default mix.")
                .defineInRange("rotorVolume", 1.0, 0.0, 2.0);
        b.pop();
        b.push("hitSfx");
        ENABLED = b.comment("Ricochet / penetration / impact / flyby sounds for kinetic rounds. Off = the old sounds come back.")
                .define("enabled", true);
        FLYBY = b.comment("Near flyby whizz / supersonic crack of shells and bullets (CBC's own incoming whistle stays).")
                .define("flyby", true);
        REPLACE_CBC = b.comment("Mute CBC's own hit sounds for rounds that get the new ones (avoids two sounds per hit).")
                .define("replaceCbcHitSounds", true);
        VOLUME = b.comment("Volume of the new sounds, 0..1 (on top of the Blocks / Neutral sliders).")
                .defineInRange("volume", 1.0, 0.0, 1.0);
        b.pop();
        b.push("hitVfx");
        VFX_ENABLED = b.comment("VFX-HIT-1: flash, sparks, embers, hot spot and dust where kinetic rounds hit (independent of the sounds).")
                .define("enabled", true);
        VFX_INTENSITY = b.comment("How many particles, 0.25..2 (also follows the vanilla Particles setting).")
                .defineInRange("intensity", 1.0, 0.25, 2.0);
        b.pop();
        b.push("hitMarker");
        MARKER_ENABLED = b.comment("Show confirmed hits at the centre of the HUD.").define("enabled", true);
        MARKER_AUDIO_ENABLED = b.comment("Play confirmation sounds independently of the HUD marker.").define("audioEnabled", true);
        MARKER_VOLUME = b.comment("Volume multiplier for confirmation sounds.").defineInRange("volume", 0.9, 0.0, 1.5);
        b.pop();
        b.push("fallout");
        MASK_BREATH = b.comment("Quiet filtered breathing while wearing the gas mask.").define("maskBreath", true);
        b.pop();
        SPEC = b.build();
    }

    private HitSfxClientConfig() {}

    private static boolean get(ForgeConfigSpec.BooleanValue v, boolean dflt) {
        try {
            return SPEC.isLoaded() ? v.get() : dflt;
        } catch (IllegalStateException e) {
            return dflt;
        }
    }

    public static boolean maskBreath() { return get(MASK_BREATH, true); }

    public static boolean hitMarkerEnabled() { return get(MARKER_ENABLED, true); }
    public static boolean hitMarkerAudioEnabled() { return get(MARKER_AUDIO_ENABLED, true); }
    public static float hitMarkerVolume() {
        try {
            return SPEC.isLoaded() ? MARKER_VOLUME.get().floatValue() : 0.9f;
        } catch (IllegalStateException e) {
            return 0.9f;
        }
    }

    public static float rotorVolume() {
        try {
            return SPEC.isLoaded() ? ROTOR_VOLUME.get().floatValue() : 1f;
        } catch (IllegalStateException e) {
            return 1f;
        }
    }

    public static boolean enabled() { return get(ENABLED, true); }

    public static boolean flyby() { return enabled() && get(FLYBY, true); }

    public static boolean replaceCbc() { return get(REPLACE_CBC, true); }

    public static boolean vfxEnabled() { return get(VFX_ENABLED, true); }

    public static double vfxIntensity() {
        try {
            return SPEC.isLoaded() ? VFX_INTENSITY.get() : 1.0;
        } catch (IllegalStateException e) {
            return 1.0;
        }
    }

    public static float volume() {
        try {
            return SPEC.isLoaded() ? (float) (double) VOLUME.get() : 1f;
        } catch (IllegalStateException e) {
            return 1f;
        }
    }
}
