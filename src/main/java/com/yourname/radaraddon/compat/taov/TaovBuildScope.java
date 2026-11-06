package com.yourname.radaraddon.compat.taov;

import net.minecraft.world.level.Level;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configurator;

/**
 * 11-06 spark hbiwYQwol3 (user asked to optimise TAOV's vehicle spawn): one campaign spawn was 2.9 s inside TAOV's
 * AISchematic.repairAt -> repairFullChunk, which places every block of the blueprint with Level.setBlock in one tick. Of that,
 * ~0.4 s was the neighbour shape updates each placement sends to the blocks around it (markAndNotifyBlock ->
 * updateNeighbourShapes -> CollectingNeighborUpdater) and ~0.34 s was TAOV logging one DEBUG line per block into debug.log.
 * <p>
 * While one of OUR calls to TaovAISpawningUtils.spawnVehicleFromUnit runs (enter/exit around it, server thread),
 * {@code MixinLevelTaovBuildShapes} adds Block.UPDATE_KNOWN_SHAPE (16) to setBlock on the server level: the blueprint already holds
 * each block's final connected state, so re-deriving shapes from half-built neighbours is wasted work (Create's schematic printer
 * places the same way). Neighbour-changed notifications (flag 1), block entities, onPlace, light and VS updates are unchanged.
 * TAOV's DEBUG logging is lowered to INFO once (loggers under com.verr1, and any logger named after TAOV).
 * Top-level class; no TAOV types.
 */
public final class TaovBuildScope {
    private static int depth;
    private static boolean quiet;

    private TaovBuildScope() {}

    public static void enter(Level level) {
        if (level == null || level.isClientSide) return;
        if (!quiet) {
            quiet = true;
            quietTaovDebug();
        }
        depth++;
    }

    public static void exit(Level level) {
        if (level == null || level.isClientSide) return;
        if (depth > 0) depth--;
    }

    public static boolean active() {
        return depth > 0;
    }

    static void quietTaovDebug() {
        try {
            Configurator.setLevel("com.verr1", org.apache.logging.log4j.Level.INFO);
            if (org.apache.logging.log4j.LogManager.getContext(false) instanceof LoggerContext ctx) {
                for (var lg : ctx.getLoggers()) {
                    String n = lg.getName();
                    if (n != null && n.toLowerCase(java.util.Locale.ROOT).contains("taov") && lg.isDebugEnabled()) {
                        Configurator.setLevel(n, org.apache.logging.log4j.Level.INFO);
                    }
                }
            }
        } catch (Throwable t) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("TAOV debug log level not changed: {}", t.toString());
        }
    }
}
