package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewRules;
import com.yourname.radaraddon.parachute.ParachuteLandEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PA-1 forge-bus events: boarding orders driven at server tick END (after entity ticks, so a carrier is moved after VS moved
 * the plane - same as CREW routes); the environmental-damage guard while riding a carrier through the cabin (a hull block
 * brushing the head would otherwise suffocate him: the crew seat guard does not cover the carrier); death ends an order;
 * stop clears the memory-only orders. PA-2: the drop runs right after the boarding orders (same END); a landing ends a jumper's
 * JUMPED; stop also clears the drop zones and plans. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ParaEvents {
    private ParaEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        ParaBoarding.tickEnd(e.getServer());
        ParaJumps.tickEnd(e.getServer());
        ParaRally.tickEnd(e.getServer());                // PA-3: the gather, after the drop (same END, fixed order)
    }

    @SubscribeEvent
    public static void onAttack(LivingAttackEvent e) {
        if (!(e.getEntity().getVehicle() instanceof ParaCarrierEntity)) return;
        String type = e.getSource().typeHolder().unwrapKey().map(k -> k.location().toString()).orElse(null);
        if (CrewRules.immuneWhileSeated(type)) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent e) {
        if (e.getEntity() instanceof ParatrooperEntity t && t.level() instanceof ServerLevel level) {
            ParaBoarding.forget(level, t.getUUID());
            ParaRally.forget(t.getUUID());
        }
    }

    /**
     * PA-3 code review 8.4 L3: a climber discarded / killed / moved to another level keeps no climb entry (unloaded with
     * his chunk he stays paused: that is the H3 pause).
     */
    @SubscribeEvent
    public static void onLeave(net.minecraftforge.event.entity.EntityLeaveLevelEvent e) {
        if (!(e.getEntity() instanceof ParatrooperEntity t) || e.getLevel().isClientSide()) return;
        net.minecraft.world.entity.Entity.RemovalReason r = t.getRemovalReason();
        if (r != null && (r.shouldDestroy() || r == net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION)) ParaClimb.forget(t.getUUID());
    }

    @SubscribeEvent
    public static void onLand(ParachuteLandEvent e) {
        if (e.jumper instanceof ParatrooperEntity t && t.isAlive()
                && e.outcome == com.yourname.radaraddon.parachute.ParachuteEntity.LANDED) t.landedForOwner();
        ParaJumps.landed(e);
        ParaRally.landed(e);                             // PA-3: a paratrooper of a stick, or an owner of one
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) {
        ParaBoarding.clear();
        ParaJumps.clear();
        ParaRally.clear();
        ParaZones.clearAll();
    }
}
