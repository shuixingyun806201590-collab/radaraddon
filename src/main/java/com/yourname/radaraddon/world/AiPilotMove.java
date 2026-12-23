package com.yourname.radaraddon.world;

import com.yourname.radaraddon.ai.AiPilotClientWork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

/** Only TAOV 0.7.21's headless pilot. Its tick maintains its lease, teleports to the hull and moves
 * its chunk tickets. No collision, block or fluid read in that tick requires a synchronous chunk. */
public final class AiPilotMove {
    private static final boolean SUPPORTED = ModList.get().getModContainerById("taov_core")
            .map(mod -> "0.7.21".equals(mod.getModInfo().getVersion().toString())).orElse(false);

    private AiPilotMove() {}

    /** Both optional hooks must have run before we relax the old-position check. */
    public static boolean followsHull(ServerLevel level, ServerPlayer player) {
        final int hooks = RiderChunkGate.NON_PASSENGER_HOOK | 16; // ServerLevel entity scope and Forge setPosRaw residency check
        return SUPPORTED && RiderChunkGate.onServerThread() && (RiderChunkGate.hooksSeen() & hooks) == hooks
                && player.level() == level && AiPilotClientWork.headless(player);
    }

    /** No nested entity, tracker, command or terrain read inherits this exemption. */
    public static boolean deferResidency(ServerLevel level, ServerPlayer player) {
        return RiderChunkGate.currentPlayerRead() == player && followsHull(level, player);
    }
}
