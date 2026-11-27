package com.yourname.radaraddon.munition.runtime;
import net.minecraftforge.common.ForgeConfigSpec;
public final class MunitionRuntimeConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue DEFAULT;
    static {
        ForgeConfigSpec.Builder b=new ForgeConfigSpec.Builder();
        DEFAULT=b.comment("Default logical munition admission for worlds without an explicit operator override.").define("logicalMunitionsDefault",true);
        SPEC=b.build();
    }
    private MunitionRuntimeConfig() {}
    public static boolean defaultEnabled() {
        try { return DEFAULT.get(); } catch (IllegalStateException ex) { return true; }
    }
}
