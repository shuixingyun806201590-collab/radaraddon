package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.lang.reflect.Field;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * PERF-3 / CZ-3 plan A (user 10-28 "那你做A吧"; spark 5hSba3Tk3z: 8 players, 17 player entities, 75k chunks, heap full).
 * TAOV seats an AiBoundFakePlayer on every AI hull and teleports it there each tick; ChunkMap registered it like a real
 * player, so each AI dragged a view-distance square of tickets (and c2me's no-tick ring) across the map.
 * <p>
 * For our own hulls only (AiFarKeep.holdsChunksFor: campaign / raid / arena / our pilots, and our follow ticket held right
 * now) ChunkMap.skipPlayer answers true for that pilot, the path vanilla uses for spectators that do not generate chunks.
 * Physical hulls keep their chunks through AiFarKeep's follow, lead and terrain tickets; campaign static shells need no terrain tickets. TAOV's wild AI keep theirs. Vanilla's
 * move() re-asks every tick and moves the pilot in or out of the ticket map when the answer changes.
 * Effects: no natural spawning near our AI pilots, and no view-distance block / entity ticking round them beyond our tickets.
 * Off with -Dradaraddon.aiPilotTickets=true (pilots load chunks as before). Top-level (chunk path).
 */
public final class AiPilotTickets {
    private static final boolean ENABLED = !"true".equalsIgnoreCase(System.getProperty("radaraddon.aiPilotTickets"));
    private static final String PILOT = "com.verr1.taov.unstable.blocks.AiBoundFakePlayer";
    private static volatile Class<?> pilotClass;
    private static volatile Field ownerId;
    private static volatile boolean broken;
    private static long skipped, lastLogMs;

    private AiPilotTickets() {}

    /** ChunkMap.skipPlayer answered false for this player: should it be skipped anyway? */
    public static boolean skip(ServerPlayer player) {
        if (!ENABLED || broken || player == null) return false;
        Class<?> c = player.getClass();
        Class<?> known = pilotClass;
        if (known == null) {
            if (!c.getName().equals(PILOT)) return false;
            pilotClass = known = c;
        }
        if (c != known) return false;
        if (!(player.level() instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
        long id = owner(player);
        if (id <= 0L) return false;
        // A campaign shell intentionally releases its physics/follow tickets. Requiring a follow ticket
        // here gave its fake pilot the entire view-distance square back, defeating the shell's purpose.
        // The campaign lookup is dimension-scoped; physical hulls still require the original ownership/lease gate.
        if (!com.yourname.radaraddon.ai.distant.CombatRetention.participant(sl, id)
                && !AiFarKeep.holdsChunksFor(sl, id)
                && !com.yourname.radaraddon.campaign.CampaignShell.isShell(sl, id)) return false;
        count();
        return true;
    }

    private static long owner(ServerPlayer player) {
        try {
            Field f = ownerId;
            if (f == null) {
                f = player.getClass().getDeclaredField("ownerId");
                f.setAccessible(true);
                ownerId = f;
            }
            Object v = f.get(player);
            return v instanceof Number n ? n.longValue() : 0L;
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            RadarAddonMod.LOGGER.warn("[AiPilotTickets] cannot read the TAOV pilot's ship id; pilots load chunks as before", e);
            return 0L;
        }
    }

    private static void count() {
        skipped++;
        long now = System.currentTimeMillis();
        if (now - lastLogMs >= 300_000L) {
            lastLogMs = now;
            RadarAddonMod.LOGGER.info("[AiPilotTickets] {} pilot checks of our AI hulls skipped view-distance tickets in the last 5 min", skipped);
            skipped = 0;
        }
    }
}
