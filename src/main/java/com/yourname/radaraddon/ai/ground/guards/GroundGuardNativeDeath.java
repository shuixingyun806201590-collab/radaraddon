package com.yourname.radaraddon.ai.ground.guards;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.index.TaovEffects;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

/** TAOV's terminal battle/loot/protection settlement, without its duplicate explosion or unscoped delayed pool callbacks. */
public final class GroundGuardNativeDeath {
    private static final String SETTLED = "GuardNativeDeathSettled";

    private GroundGuardNativeDeath() {}

    /** Call once after the guard's persistent death latch, while the original manager and hull still exist. */
    public static void settle(AIManagerBlockEntity manager) {
        if (manager == null || manager.isRemoved() || !(manager.getLevel() instanceof ServerLevel level)
                || !VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread()
                || !manager.getPersistentData().getBoolean(GroundGuardCasualties.DEAD)
                || manager.getPersistentData().getBoolean(SETTLED)) return;
        // The native destruction notification can re-enter campaign/pool code. No callback may settle this manager twice.
        manager.getPersistentData().putBoolean(SETTLED, true);
        manager.setChanged();
        AIVehicleBlackboard board = manager.aiNetwork()
                .map(network -> network.getAttachedData().get(TaovAISpawningUtils.AI_INFO)).orElse(null);
        try {
            var ship = manager.getLoadedServerShip();
            if (ship != null) AIManagerBlockEntity.clearPlayerOn(ship, level);
        } catch (RuntimeException | LinkageError error) { failed("release passengers", manager, error); }
        try { manager.sendDestructionMessage(AIDestroyType.NO_MASS); }
        catch (RuntimeException | LinkageError error) { failed("notify native battle", manager, error); }
        // Keep TAOV 0.7.21's original precedence: a missing blackboard permits its native default loot path.
        if (board == null || board.dropLoots && manager.shouldGenerateLoot() && manager.lootNums() > 0) {
            try { manager.generateLoots(board); }
            catch (RuntimeException | LinkageError error) { failed("generate native loot", manager, error); }
        }
        if (manager.shouldAddProtection() && (board == null || board.dropLoots)) {
            try {
                for (var player : manager.getPlayersAround())
                    player.addEffect(new MobEffectInstance((MobEffect) TaovEffects.SHIP_PROTECTION_EFFECT.get(),
                            manager.protectionDuration(), 0, false, false));
            } catch (RuntimeException | LinkageError error) { failed("grant native protection", manager, error); }
        }
    }

    private static void failed(String action, AIManagerBlockEntity manager, Throwable error) {
        RadarAddonMod.LOGGER.warn("[GuardCasualty] could not {} for ship {}", action, manager.getShipOrGroundID(), error);
    }
}
