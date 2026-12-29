package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/** Main thread only. One active pilot per hull, with no retained guns, chunks or idle seats. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SeatCannonControl {
    private static final Long2ObjectOpenHashMap<SeatCannonControl> ACTIVE = new Long2ObjectOpenHashMap<>();
    private final ServerPlayer pilot;
    private final Seat2Entity seat;
    private final ServerLevel level;
    private final Object ship;
    private final SeatTrigger trigger = new SeatTrigger();
    private int checked;
    private Direction heading;

    private SeatCannonControl(ServerPlayer pilot, Seat2Entity seat, Object ship) {
        this.pilot = pilot;
        this.seat = seat;
        this.ship = ship;
        this.level = pilot.serverLevel();
    }

    private boolean seated() {
        return pilot.serverLevel() == level && pilot.isAlive() && !pilot.isRemoved() && !pilot.isSpectator()
                && pilot.connection != null && pilot.connection.connection.isConnected()
                && pilot.containerMenu == pilot.inventoryMenu && pilot.getVehicle() == seat
                && seat.isAlive() && seat.getFirstPassenger() == pilot;
    }

    private boolean authorized(int now) {
        if (!seated()) return false;
        if (heading == null || checked != now) {
            heading = CraftSessions.cannonHeading(pilot, ship);
            checked = now;
        }
        return heading != null;
    }

    static void input(ServerPlayer pilot, SeatTriggerPacket packet) {
        if (pilot instanceof FakePlayer) return;
        if (packet.cancel() || !packet.triggerDown()) {
            // A normal release preserves a press between two BE ticks. Losing context drops even that edge.
            for (var it = ACTIVE.values().iterator(); it.hasNext();) {
                var control = it.next();
                if (control.pilot != pilot || control.seat.getId() != packet.seatId()) continue;
                control.trigger.input(packet, control.tick());
                if (!control.trigger.active(control.tick())) it.remove();
            }
            return;
        }
        if (!(pilot.getVehicle() instanceof Seat2Entity seat) || seat.getId() != packet.seatId()
                || !VsPhysics.isLiveLevel(pilot.level())) return;
        Object ship = VsPhysics.seatedShip(pilot);
        long id = VsPhysics.shipId(ship);
        if (id <= 0) return;
        int now = pilot.serverLevel().getServer().getTickCount();
        var control = ACTIVE.get(id);
        if (control == null || control.ship != ship || control.seat != seat || control.pilot != pilot) {
            if (control != null && control.ship == ship && control.trigger.active(now) && control.authorized(now)) return;
            control = new SeatCannonControl(pilot, seat, ship);
            if (!control.authorized(now)) return;
            clear(pilot);
            ACTIVE.put(id, control);
        } else if (!control.authorized(now)) {
            ACTIVE.remove(id);
            return;
        }
        control.trigger.input(packet, now);
    }

    private int tick() { return level.getServer().getTickCount(); }

    /** Capture the operator at launch even if the pilot dismounts while a round is in flight. */
    @Nullable
    public static java.util.UUID firingPilot(ServerLevel level, long shipId) {
        var control = ACTIVE.get(shipId);
        return control != null && control.level == level && control.authorized(control.tick())
                && control.trigger.active(control.tick()) ? control.pilot.getUUID() : null;
    }

    /** Called by each loaded cannon BE. A non-null value is the local axis of the live nose reticle. */
    @Nullable
    public static Direction trigger(ServerLevel level, BlockPos pos) {
        if (ACTIVE.isEmpty() || !VsPhysics.isLiveLevel(level) || !VsPhysics.isShipyardBlock(level, pos)) return null;
        Object ship = VsPhysics.shipAt(level, pos);
        long id = VsPhysics.shipId(ship);
        var control = ACTIVE.get(id);
        if (control == null || control.level != level || control.ship != ship) return null;
        int now = control.tick();
        if (control.trigger.active(now) && control.authorized(now)) return control.heading;
        ACTIVE.remove(id);
        return null;
    }

    @SubscribeEvent
    public static void afterLevel(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || ACTIVE.isEmpty()) return;
        for (var it = ACTIVE.values().iterator(); it.hasNext();) {
            var control = it.next();
            if (control.level != level) continue;
            control.trigger.afterGuns();
            if (!control.trigger.active(control.tick()) || !control.seated()) it.remove();
        }
    }

    private static void clear(ServerPlayer pilot) {
        if (!ACTIVE.isEmpty()) ACTIVE.values().removeIf(control -> control.pilot == pilot);
    }

    @SubscribeEvent public static void dismount(EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityMounting() instanceof ServerPlayer pilot) clear(pilot);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer pilot) clear(pilot);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ACTIVE.values().removeIf(control -> control.level == level);
    }

    @SubscribeEvent public static void stop(ServerStoppingEvent event) { ACTIVE.clear(); }
}
