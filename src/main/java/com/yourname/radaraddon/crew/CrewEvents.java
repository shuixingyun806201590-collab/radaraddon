package com.yourname.radaraddon.crew;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * CREW-P1 forge-bus events (card 3.1). Step 2 part: static cleanup and the seated environmental-damage guard (r2 review 3:
 * a crew member sitting under solid armour would otherwise suffocate). Dismount guard, death notices and owner release paths
 * come with the crew member (step 3). Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CrewEvents {
    private CrewEvents() {}

    @SubscribeEvent
    public static void onAttack(LivingAttackEvent e) {
        if (!(e.getEntity().getVehicle() instanceof CrewSeatEntity)) return;
        if (e.getEntity() instanceof net.minecraft.world.entity.player.Player) return;
        String type = e.getSource().typeHolder().unwrapKey().map(k -> k.location().toString()).orElse(null);
        if (CrewRules.immuneWhileSeated(type)) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        CrewSeatTicker.tick(e.phase == TickEvent.Phase.END);
        if (e.phase == TickEvent.Phase.END && e.getServer() != null) CrewPlayerRescue.tick(e.getServer());
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel sl) CrewSeatIndex.clearLevel(sl.dimension());
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent e) {
        CrewSeatIndex.clear();
        CrewSeatTicker.clear();
        CrewPlayerRescue.clear();
    }
}
