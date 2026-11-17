package com.yourname.radaraddon.crew;

import net.minecraftforge.fml.ModList;

/**
 * CREW-P1 card 3.1 / 9c: installs the TAOV bridge only when TAOV is loaded. This class names {@link CrewTaovBridge} only inside
 * the guarded branch, so without TAOV the bridge class (the one importing TAOV) is never loaded. A TAOV whose crew API does not
 * match what the bridge was written against (checked by reflection inside the bridge) gets a WARN and no bridge. Top-level.
 */
public final class CrewTaovInstall {
    private CrewTaovInstall() {}

    static void tryInstall() {
        ModList ml = ModList.get();
        if (ml == null || !ml.isLoaded("taov_core")) {
            CrewSeats.log("TAOV not loaded: crew bridge not installed");
            return;
        }
        try {
            CrewTaovBridge.install();
        } catch (LinkageError | RuntimeException | ReflectiveOperationException e) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] TAOV crew bridge could not be installed (TAOV version differs?)", e);
        }
    }
}
