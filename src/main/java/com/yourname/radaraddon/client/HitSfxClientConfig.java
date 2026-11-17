package com.yourname.radaraddon.client;

import net.minecraftforge.common.ForgeConfigSpec;

/** SFX-HIT-1 client switches ({@code radaraddon-hitsfx-client.toml}). Spec only, no Minecraft types. */
public final class HitSfxClientConfig {
    public static final String FILE = "radaraddon-hitsfx-client.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue FLYBY;
    public static final ForgeConfigSpec.BooleanValue REPLACE_CBC;
    public static final ForgeConfigSpec.DoubleValue VOLUME;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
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

    public static boolean enabled() { return get(ENABLED, true); }

    public static boolean flyby() { return enabled() && get(FLYBY, true); }

    public static boolean replaceCbc() { return get(REPLACE_CBC, true); }

    public static float volume() {
        try {
            return SPEC.isLoaded() ? (float) (double) VOLUME.get() : 1f;
        } catch (IllegalStateException e) {
            return 1f;
        }
    }
}
