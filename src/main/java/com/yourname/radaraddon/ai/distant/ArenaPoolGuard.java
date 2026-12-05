package com.yourname.radaraddon.ai.distant;

import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.arena.ArenaParticipant;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.server.ServerLifecycleHooks;

/** Only unrelated TAOV bulk sweeps lose custody to a currently participating arena seat. */
public final class ArenaPoolGuard {
    private static final String POOL = "com.verr1.taov.unstable.management.AIPool";

    private ArenaPoolGuard() {}

    /** Called through the mod class loader from TAOV's discard(long) hook. */
    public static boolean protectFromSweep(long id) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) return false;
        ServerLevel level = ArenaOps.resolveArenaLevel(server);
        if (!CombatRetention.active(level, id)) return false;
        CombatRoster roster = CombatRoster.find(level, id);
        if (roster == null || !(roster.owner() instanceof ArenaParticipant)) return false;
        // Select the first TAOV caller *after* AIPool.discard. A single-hull lifecycle call inside
        // a larger command or end-of-battle handler still belongs to that immediate caller.
        return StackWalker.getInstance().walk(frames -> frames
                .dropWhile(f -> !(f.getClassName().equals(POOL) && f.getMethodName().equals("discard")))
                .skip(1)
                .filter(f -> f.getClassName().startsWith("com.verr1.taov."))
                .findFirst()
                .map(f -> isBulkSweep(f.getClassName(), f.getMethodName())).orElse(false));
    }

    static boolean isBulkSweep(String type, String method) {
        return switch (type) {
            case POOL -> method.equals("resetAlive") || method.equals("resetEnemy");
            case "com.verr1.taov.util.TaovBattleUtils" -> method.equals("removeShipsInBattle");
            case "com.verr1.taov.items.instrument_of_surrender.InstrumentOfSurrenderItem",
                 "com.verr1.taov.items.ship_return_tip.ShipReturnTipItem" -> method.equals("surrender");
            default -> false;
        };
    }
}
