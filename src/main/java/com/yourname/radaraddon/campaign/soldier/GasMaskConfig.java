package com.yourname.radaraddon.campaign.soldier;

import net.minecraftforge.common.ForgeConfigSpec;

/** Per-world setting, synchronized by Forge. */
public final class GasMaskConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.IntValue CHARGES;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        CHARGES = builder.comment("Number of fallout damage pulses a mask absorbs before breaking. "
                + "One pulse every 2 campaign seconds inside active fallout. Zero disables wear.")
                .defineInRange("filterCharges", 0, 0, 1_000_000);
        SPEC = builder.build();
    }

    private GasMaskConfig() {}

    static int capacity() {
        return SPEC.isLoaded() ? CHARGES.get() : 0;
    }
}
