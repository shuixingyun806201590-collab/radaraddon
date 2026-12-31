package com.yourname.radaraddon.testflight.craft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CraftEvents {
    /** A verified flight seat keeps its hull identity across landings and pilot changes. */
    public static boolean knownAircraft(long id){return AirframeHealth.known(id);}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){if(e.phase==TickEvent.Phase.END)CraftSessions.tick(e.getServer());}
    @SubscribeEvent public static void mountChanged(net.minecraftforge.event.entity.EntityMountEvent e){
        if(e.getEntityMounting() instanceof ServerPlayer pilot
                && e.getEntityBeingMounted() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity seat){
            // Reusing an existing seat entity can bypass the block interaction.
            if(e.isMounting())CraftSessions.board(pilot,seat.blockPosition().immutable());
            else CraftSessions.departing(pilot,seat.getUUID());
        }
        if(!e.getLevel().isClientSide() && e.isDismounting() && e.getEntityBeingMounted() instanceof EscapeSeat seat
                && seat.carrying() && !seat.isRemoved() && e.getEntityMounting().isAlive()
                && e.getEntityMounting().isShiftKeyDown())e.setCanceled(true);
    }
    @SubscribeEvent public static void damage(com.yourname.radaraddon.combat.ShipDamageEvent e){
        // The public block counter includes armour cracks. Confirmed removals arrive directly.
        if(e.kind==com.yourname.radaraddon.combat.ShipDamageKind.MASS_FRACTION)CraftSessions.damage(e);
    }
    @SubscribeEvent public static void lost(com.yourname.radaraddon.combat.ShipLostEvent e){
        AirframeHealth.forget(e.targetShipId);
    }
    @SubscribeEvent public static void placed(net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent e){
        CraftSessions.changed(e);
    }
    @SubscribeEvent public static void broken(net.minecraftforge.event.level.BlockEvent.BreakEvent e){
        CraftSessions.changed(e);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){if(e.getEntity() instanceof ServerPlayer p)CraftSessions.stop(p);}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e){if(e.getEntity() instanceof ServerPlayer p)CraftSessions.stop(p);}
    @SubscribeEvent public static void stop(ServerStoppingEvent e){CraftSessions.shutdown();}
}
