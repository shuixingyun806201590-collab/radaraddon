package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A view lease is independent of the trigger. At most one lease per occupied pilot seat. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class TurretControl {
    private static final Long2ObjectOpenHashMap<TurretControl> HULLS = new Long2ObjectOpenHashMap<>();
    private final ServerLevel level;
    private final Object ship;
    private final ServerPlayer pilot;
    private final Seat2Entity seat;
    private int last, sampled = Integer.MIN_VALUE;
    private Vec3 view, point, lens;

    private TurretControl(ServerPlayer pilot, Object ship, Seat2Entity seat) {
        this.pilot=pilot;
        this.level=pilot.serverLevel();
        this.ship=ship;
        this.seat=seat;
    }

    private boolean valid(int tick) {
        return tick-last<=12 && pilot.isAlive() && !pilot.isRemoved() && !pilot.isSpectator()
                && pilot.serverLevel()==level && pilot.getVehicle()==seat && seat.getFirstPassenger()==pilot
                && seat.isAlive() && pilot.connection!=null && pilot.connection.connection.isConnected()
                && pilot.inventoryMenu==pilot.containerMenu && VsPhysics.seatedShip(pilot)==ship
                && CraftSessions.cannonHeading(pilot,ship)!=null;
    }

    static void receive(ServerPlayer pilot, TurretInputPacket packet) {
        if (pilot instanceof FakePlayer || !(pilot.getVehicle() instanceof Seat2Entity seat)
                || seat.getId()!=packet.seatId() || !VsPhysics.isLiveLevel(pilot.level())) return;
        Object ship=VsPhysics.seatedShip(pilot);
        long id=VsPhysics.shipId(ship);
        if (id<=0) return;
        var bounds=VsPhysics.localBounds(ship);
        if (bounds==null || !bounds.inflate(16).contains(packet.lens())) return;
        int now=pilot.serverLevel().getServer().getTickCount();
        var control=HULLS.get(id);
        if (control==null || control.pilot!=pilot || control.seat!=seat || control.ship!=ship) {
            if (control!=null && control.valid(now)) return;
            control=new TurretControl(pilot,ship,seat);
            control.last=now;
            if (!control.valid(now)) return;
            clear(pilot);
            HULLS.put(id,control);
        }
        control.last=now;
        control.lens=packet.lens();
        control.sampled=Integer.MIN_VALUE;
        control.view=packet.direction().normalize();
    }

    public static TurretControl current(ServerLevel level,Object ship) {
        long id=VsPhysics.shipId(ship);
        TurretControl control=HULLS.get(id);
        if (control==null || control.level!=level || control.ship!=ship) return null;
        int now=level.getServer().getTickCount();
        if (!control.valid(now)) { HULLS.remove(id); return null; }
        var trigger=SeatCannonControl.firingPilot(level,id);
        return trigger==null || trigger.equals(control.pilot.getUUID()) ? control : null;
    }

    public ServerPlayer pilot() { return pilot; }
    public Vec3 view() { return view; }

    /** Lazy single range sample per hull/tick, excluding its own voxels. No client-provided hit coordinates. */
    public Vec3 point() {
        int now=level.getServer().getTickCount();
        if (now!=sampled) {
            sampled=now;
            Vec3 eye=VsPhysics.pointToWorld(ship,lens,false);
            if (eye==null) return point=null;
            var hit=WorldShipRayClip.clip(level,eye,eye.add(view.scale(600)),VsPhysics.shipId(ship));
            point=hit.miss() ? null : hit.location();
        }
        return point;
    }

    private static void clear(ServerPlayer pilot) { HULLS.values().removeIf(c->c.pilot==pilot); }
    @SubscribeEvent public static void dismount(EntityMountEvent e) {
        if (e.isDismounting() && e.getEntityMounting() instanceof ServerPlayer p) clear(p);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) clear(p);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel level) HULLS.values().removeIf(c->c.level==level);
    }
    @SubscribeEvent public static void expiry(TickEvent.ServerTickEvent e) {
        if (e.phase==TickEvent.Phase.END && !HULLS.isEmpty()) {
            int now=e.getServer().getTickCount();
            HULLS.values().removeIf(c->!c.valid(now));
        }
    }
    @SubscribeEvent public static void stop(ServerStoppingEvent e) { HULLS.clear(); }
}
