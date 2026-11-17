package com.yourname.radaraddon.crew;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * CREW-P1 forge-bus events (card 3.1): the seated environmental-damage guard (r2 review 3: a crew member sitting under solid
 * armour would otherwise suffocate), the dismount guard (r2 review 2: only a living CrewMember on a live seat, and only when
 * CrewSeats itself is not the one taking it off), death notices and roster upkeep, join-time reconciliation, the server tick
 * driving seat checks, and static cleanup. Owner logout / dimension change / death need no event: the boarding goal checks the
 * owner every tick and releases the order (CrewBoardState). Top-level.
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

    /** r2 review 2: block only a living CrewMember getting itself off a live crew seat; deaths, discards, TAOV crew pass. */
    @SubscribeEvent
    public static void onMount(EntityMountEvent e) {
        if (!e.isDismounting() || CrewSeats.releasing) return;
        if (!(e.getEntityMounting() instanceof CrewMember m) || !m.isAlive() || m.isRemoved()) return;
        if (!(e.getEntityBeingMounted() instanceof CrewSeatEntity s) || s.isRemoved()) return;
        if (e.getLevel().isClientSide) return;
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof CrewMember m) || !(m.level() instanceof ServerLevel level)) return;
        CrewBoarding.end(level, m, null);
        if (m.owner() == null) return;
        CrewRoster.get(level.getServer()).remove(m.owner(), m.getUUID());
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(m.owner());
        if (p != null) p.displayClientMessage(Component.translatable("crew.radaraddon.died", m.getDisplayName()), false);
        CrewSeats.log("crew %s died (%s)", m.getStringUUID(), e.getSource().getMsgId());
    }

    /** TK-018 #4: a crew member whose owner's roster no longer lists it (dismissed, or a stray copy) does not come back. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (!(e.getEntity() instanceof CrewMember m) || !(e.getLevel() instanceof ServerLevel level) || m.owner() == null) return;
        if (!CrewRoster.get(level.getServer()).has(m.owner(), m.getUUID())) {
            CrewSeats.log("crew %s is not on its owner's roster: removed on load", m.getStringUUID());
            e.setCanceled(true);
        }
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
        CrewOrders.clear();
    }
}
