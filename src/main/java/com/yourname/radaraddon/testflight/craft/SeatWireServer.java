package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/** Server-only bindings. Neither a key edge nor a save can address an arbitrary ship or position. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class SeatWireServer {
    private static final Map<ServerPlayer,SeatWireBlockEntity> PILOTS=new IdentityHashMap<>();
    private static final Map<ServerPlayer,SeatWireBlockEntity> EDITORS=new IdentityHashMap<>();

    private static void send(ServerPlayer p,int target,SeatWireBlockEntity seat) {
        if (CraftNetwork.canReceive(p)) CraftNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),
                new SeatWireFrame(target,seat==null ? 0 : seat.signals(),seat==null ? null : seat.layout()));
    }

    private static boolean canEdit(ServerPlayer p,SeatWireBlockEntity seat) {
        if (seat==null || seat.isRemoved() || !p.isAlive() || p.isSpectator() || !p.mayBuild()
                || p.level()!=seat.getLevel() || !DriveByWireSeatCompat.loaded()
                || !(SensorDisplayWrench.held(p) || SensorDisplayWrench.isWrench(p.getOffhandItem()))) return false;
        var level=p.serverLevel();
        var pos=seat.getBlockPos();
        if (!level.hasChunkAt(pos) || level.getBlockEntity(pos)!=seat) return false;
        var at=Vec3.atCenterOf(pos);
        var ship=VsPhysics.shipAt(level,pos);
        if (ship!=null) at=VsPhysics.pointToWorld(ship,at,false);
        return at!=null && at.distanceToSqr(VsPhysics.viewerPosition(p))<=64;
    }

    public static void open(ServerPlayer p,SeatWireBlockEntity seat) {
        if (!canEdit(p,seat) || !CraftNetwork.canReceive(p)) return;
        EDITORS.put(p,seat);
        send(p,SeatWireFrame.EDIT,seat);
    }

    static void indicators(SeatWireBlockEntity seat) {
        if (!EDITORS.isEmpty()) EDITORS.forEach((viewer,editing)->{
            if (editing==seat) send(viewer,SeatWireFrame.LAMPS,seat);
        });
    }

    static void receive(ServerPlayer p,SeatWireInput input) {
        if (input.target()==SeatWireFrame.EDIT) {
            var seat=EDITORS.remove(p);
            var layout=input.edit();
            if (layout==null || !layout.valid() || !canEdit(p,seat)) return;
            seat.configure(layout);
            indicators(seat);
            PILOTS.forEach((pilot,current)->{
                if (current==seat && riding(pilot,seat)) send(pilot,pilot.getVehicle().getId(),seat);
            });
            return;
        }
        var seat=PILOTS.get(p);
        if (seat!=null && riding(p,seat) && p.getVehicle().getId()==input.target()
                && (input.down() & ~15)==0) seat.input(input.down());
    }

    private static boolean riding(ServerPlayer p,SeatWireBlockEntity seat) {
        return !seat.isRemoved() && seat.getLevel()==p.level() && p.isAlive() && !p.isSpectator()
                && p.getVehicle() instanceof Seat2Entity mount && mount.isAlive() && mount.getFirstPassenger()==p
                && seat.getBlockPos().equals(mount.blockPosition());
    }

    // Check the final mount after cancellable mount events. This also handles login while already riding.
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        var old=PILOTS.get(p);
        if (old!=null) {
            if (riding(p,old)) return;
            leave(p);
        }
        if (!(p.getVehicle() instanceof Seat2Entity mount) || !DriveByWireSeatCompat.loaded()
                || !VsPhysics.isLiveLevel(p.level()) || !p.level().hasChunkAt(mount.blockPosition())
                || !(p.level().getBlockEntity(mount.blockPosition()) instanceof SeatWireBlockEntity seat)
                || !riding(p,seat) || !CraftNetwork.canReceive(p)) return;
        PILOTS.put(p,seat);
        send(p,mount.getId(),seat);
    }

    private static void leave(ServerPlayer p) {
        var seat=PILOTS.remove(p);
        if (seat==null) return;
        seat.input(0);
        send(p,SeatWireFrame.END,null);
    }

    static void detached(SeatWireBlockEntity seat) {
        EDITORS.values().removeIf(v->v==seat);
        PILOTS.entrySet().removeIf(entry->{
            if (entry.getValue()!=seat) return false;
            seat.input(0);
            send(entry.getKey(),SeatWireFrame.END,null);
            return true;
        });
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void dismount(EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityMounting() instanceof ServerPlayer p
                && event.getEntityBeingMounted() instanceof Seat2Entity) leave(p);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { EDITORS.remove(p); leave(p); }
    }

    @SubscribeEvent public static void stopping(ServerStoppingEvent e) {
        EDITORS.clear();
        for (var seat:PILOTS.values()) seat.input(0);
        PILOTS.clear();
    }
}
