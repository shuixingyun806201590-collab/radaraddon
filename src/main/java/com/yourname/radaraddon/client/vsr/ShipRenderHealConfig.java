package com.yourname.radaraddon.client.vsr;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * VSR-1 client switches ({@code radaraddon-vsr-client.toml}). Spec only, no Minecraft types; registered from the
 * client-only branch of {@code RadarAddonMod}.
 */
public final class ShipRenderHealConfig {
    public static final String FILE = "radaraddon-vsr-client.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue AUTO_HEAL;
    public static final ForgeConfigSpec.BooleanValue REPAIR_MISSING;
    public static final ForgeConfigSpec.BooleanValue LOG_HEALS;
    public static final ForgeConfigSpec.BooleanValue REBUILD_ORDER;
    public static final ForgeConfigSpec.BooleanValue SHIP_FACE_CULLING;
    public static final ForgeConfigSpec.BooleanValue SHIP_PART_CULLING;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("shipRenderHeal");
        AUTO_HEAL = b.comment("Re-mark a newly seen VS ship's active shipyard sections dirty 1 s / 3 s / 10 s after it"
                        + " appears, then re-check at 20 s / 40 s (VSR-1). The server-side chunk resend is separate"
                        + " (/radar_vsr auto on|off).")
                .define("autoHeal", true);
        REPAIR_MISSING = b.comment("With Embeddium: also recreate missing render sections of ship chunks and"
                        + " re-evaluate chunks the renderer never marked ready.")
                .define("repairMissing", true);
        REBUILD_ORDER = b.comment("With Embeddium and VS 2.3: build ship sections before world sections (backport of"
                        + " VS 2.4.0's rebuild-order fix, VS issue #976). Inactive when the installed VS already has it.")
                .define("rebuildOrder", true);
        SHIP_FACE_CULLING = b.comment("With Embeddium: cull the faces of ship sections that point away from the camera, with the camera"
                        + " taken into the ship's own coordinates (SHIPFPS-1). Off = VS's default of drawing every face"
                        + " of every ship section, about twice the ship geometry.")
                .define("shipFaceCulling", true);
        SHIP_PART_CULLING = b.comment("Skip ControlCraft jet/flap models wholly outside the current view, using the actual render pose."
                        + " Unknown bounds and shadow passes retain original rendering.")
                .define("shipPartCulling", true);
        LOG_HEALS = b.comment("Log '[VSR] heal ship <id> sections=<n> pass=<k>' (throttled).")
                .define("logHeals", true);
        b.pop();
        SPEC = b.build();
    }

    private ShipRenderHealConfig() {}

    public static boolean rebuildOrderEnabled() {
        return get(REBUILD_ORDER, true);
    }

    public static boolean shipFaceCullingEnabled() {
        return get(SHIP_FACE_CULLING, true);
    }

    public static boolean shipPartCullingEnabled() {
        return get(SHIP_PART_CULLING, true);
    }

    static boolean get(ForgeConfigSpec.BooleanValue v, boolean fallback) {
        try {
            return v.get();
        } catch (IllegalStateException notLoaded) {
            return fallback;
        }
    }
}
