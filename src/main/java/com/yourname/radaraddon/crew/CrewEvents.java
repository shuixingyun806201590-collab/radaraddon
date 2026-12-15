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
import net.minecraftforge.eventbus.api.EventPriority;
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
        if(e.getEntityMounting() instanceof ServerPlayer rider && rider.isAlive() && !rider.isRemoved()
            && rider.isShiftKeyDown() && rider.connection!=null && rider.connection.isAcceptingMessages()
            && e.getEntityBeingMounted() instanceof com.yourname.radaraddon.campaign.DeckSeat seat && seat.lockCabin()){
            e.setCanceled(true);
            if(rider.tickCount%20==0)rider.displayClientMessage(Component.literal("CH-53 · 落稳后用接送轮盘下机"),true);
            return;
        }
        if (!(e.getEntityMounting() instanceof CrewMember m) || !m.isAlive() || m.isRemoved()) return;
        if (!(e.getEntityBeingMounted() instanceof CrewSeatEntity s) || s.isRemoved()) return;
        if (e.getLevel().isClientSide) return;
        e.setCanceled(true);
    }

    /** Lowest priority, canceled deaths ignored (code review 10: an undying item cancelling at a later priority). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity().level() instanceof ServerLevel level)) return;
        // any crew kind (ours or TAOV) dying on the way to a seat drops its boarding order (code review 6)
        if (CrewKinds.isCrew(e.getEntity())) CrewBoarding.end(level, e.getEntity(), null);
        if (!(e.getEntity() instanceof CrewMember m) || m.owner() == null) return;
        CrewRoster.get(level.getServer()).remove(m.owner(), m.getUUID());
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(m.owner());
        if (p != null) p.displayClientMessage(Component.translatable("crew.radaraddon.died", m.getDisplayName()), false);
        CrewSeats.log("crew %s died (%s)", m.getStringUUID(), e.getSource().getMsgId());
    }

    /**
     * Code review 2 / TK-018 #0: the entity is the truth. Dismissed while unloaded -> removed; on the roster -> stays; owned but
     * missing from the roster (crash between saves) -> back onto it while the owner has room, else removed.
     */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (!(e.getEntity() instanceof CrewMember m) || !(e.getLevel() instanceof ServerLevel level) || m.owner() == null) return;
        CrewRoster r = CrewRoster.get(level.getServer());
        switch (CrewRules.joinVerdict(r.has(m.owner(), m.getUUID()), r.isDismissed(m.owner(), m.getUUID()), r.count(m.owner()))) {
            case CrewRules.JOIN_READD -> {
                r.readd(m.owner(), m.getUUID());
                CrewSeats.log("crew %s was missing from its owner's roster: put back", m.getStringUUID());
            }
            case CrewRules.JOIN_REMOVE -> {
                r.forgetDismissed(m.owner(), m.getUUID());
                // code re-review 1: a seated one is loaded as its seat entity's passenger; cancelling the join alone leaves it in
                // the passenger list (seat stays "taken", and it is saved back with the seat and returns on the next load)
                if (m.isPassenger()) {
                    CrewSeats.releasing = true;
                    try {
                        m.stopRiding();
                    } finally {
                        CrewSeats.releasing = false;
                    }
                }
                CrewSeats.log("crew %s dismissed (or over the cap): removed on load", m.getStringUUID());
                e.setCanceled(true);
            }
            default -> { }
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        CrewSeatTicker.tick(e.phase == TickEvent.Phase.END);
        if (e.phase == TickEvent.Phase.START && e.getServer() != null) CrewShiftGate.tickStart(e.getServer());   // CREW-P3 Q6
        if (e.phase != TickEvent.Phase.END || e.getServer() == null) return;
        CrewPlayerRescue.tick(e.getServer());
        CrewSeats.drainLater();
        CrewRoutes.tickEnd(e.getServer());                      // CREW-P1b R13: hull routes move at tick END
        CrewSeats.tickLandings(e.getServer());                  // user 11-18: a crew member set down inside the ground is lifted (logged)
        CrewDrive.tickEnd(e.getServer());                       // CREW-P2: a seated player drives through the driver
        CrewGun.tickEnd(e.getServer());                         // CREW-P3: ... and lays / fires the gun through the gunner
        long now = e.getServer().overworld().getGameTime();
        if (now % 200 == 0) {
            int n = CrewOrders.purge(now);
            if (n > 0) CrewSeats.log("dropped %d stale boarding order(s)", n);
        }
    }

    /** CREW-P3 (card review 8.3 M3): a player's gun sight state and Shift count start over after a logout / dimension change. */
    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) {
        CrewGun.forgetPlayer(e.getEntity().getUUID());
        CrewFlights.forget(e.getEntity().getUUID());
        CrewShiftGate.forget(e.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onDimension(net.minecraftforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) {
        CrewGun.forgetPlayer(e.getEntity().getUUID());
        CrewFlights.forget(e.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel sl) { CrewSeatIndex.clearLevel(sl.dimension()); CrewFlights.clearLevel(sl); }
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent e) {
        CrewRoutes.clear(e.getServer());                        // before the save: physics back on (R8)
        CrewDrills.clear();
        CrewDrive.clear();
        CrewGun.clear();
        CrewFlights.clear();
        CrewShiftGate.clear();
        CrewCommandOps.clear();
        CrewSeatIndex.clear();
        CrewSeatTicker.clear();
        CrewPlayerRescue.clear();
        CrewOrders.clear();
        CrewSeats.clearShipCache();
        CrewSeats.clearLater();
    }
}
