package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.cannon.client.CannonRadarClient;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestEnterLaserPodPacket;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** One client-owned EO session. A full-screen view or a new nonce at the same position always wins. */
public final class FlightPhotoSource {
    static final long TIMEOUT = 5_000_000_000L;
    private Object world, seat;
    private UUID nonce;
    private BlockPos pos;
    private boolean rack, waiting, integral;
    private long ship, started, cancelledUntil, cancelledShip;
    private java.lang.ref.WeakReference<Object> cancelledWorld;

    boolean active() { return waiting || nonce != null; }
    boolean rack() { return rack; }
    boolean integral() { return integral; }
    public static BlockPos turret(Minecraft mc) {
        if (mc == null || mc.player == null || !(mc.player.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity))
            return null;
        var carrier = VsPhysics.clientCarrier(mc.player);
        return carrier == null ? null : CannonRadarClient.turret(carrier.getId());
    }
    public static boolean useIntegral(boolean opticalRack, boolean physicalPod, boolean turret) {
        return turret && !opticalRack && !physicalPod;
    }
    long ship() { return ship; }
    boolean owns() {
        return nonce != null && nonce.equals(EoClientSession.sessionId()) && pos.equals(EoClientSession.position());
    }
    boolean ready() { return owns() && EoClientSession.ready(); }
    boolean at(BlockPos p) { return owns() && pos.equals(p); }

    static BlockPos selectedRack() {
        var p = FlightPhotoWeapons.selected();
        return p != null && LaserPodRackScan.isOpticalSeekerKind(p.kind()) ? p.rackPos() : null;
    }

    void open(Minecraft mc) {
        if (active() || !VsPhysics.isLiveLevel(mc.level) || !CraftClient.ownsView() || EoClientSession.sessionId() != null) return;
        Object carrier = VsPhysics.seatedShip(mc.player);
        long id = VsPhysics.shipId(carrier);
        if (id == 0) return;
        BlockPos selected = selectedRack();
        BlockPos radar = HeadTrackRenderer.activeFcrPos != null ? HeadTrackRenderer.activeFcrPos : HeadTrackRenderer.activeRadarPos;
        var feed = radar == null ? null : SensorFeedCache.getAirborne(radar);
        boolean linked = feed != null && feed.hasLinkedLaserPod && id == VsPhysics.shipId(VsPhysics.shipAt(mc.level, radar));
        if (selected != null && id != VsPhysics.shipId(VsPhysics.shipAt(mc.level, selected))) selected = null;
        boolean physical = linked || selected == null && hasPod(mc, carrier, id);
        BlockPos mount = CannonRadarClient.turret(id);
        integral = useIntegral(selected != null, physical, mount != null);
        if (selected == null && !physical && !integral) return;
        world = mc.level;
        seat = mc.player.getVehicle();
        ship = id;
        started = System.nanoTime();
        rack = selected != null;
        if (rack || integral) {
            pos = (integral ? mount : selected).immutable();
            EoClientSession.beginSubview(pos, true);
            nonce = EoClientSession.sessionId();
        } else {
            // ENTER grants a native pod before BEGIN. Only a positive local device check may request it.
            waiting = true;
            forgetGrant();
            if (linked) RadarAddonNetwork.INSTANCE.sendToServer(new RequestEnterLaserPodPacket(radar));
            else EoClientSession.requestFlightEnter();
        }
    }

    /** Once per entry, at most 25 loaded shipyard chunks and 512 existing BEs. No block search or chunk loads. */
    public static boolean hasPod(Minecraft mc, Object carrier, long id) {
        AABB box = VsPhysics.localBounds(carrier);
        if (box == null) return false;
        int x = (int)Math.floor(box.getCenter().x) >> 4, z = (int)Math.floor(box.getCenter().z) >> 4;
        int budget = 512;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            var chunk = mc.level.getChunkSource().getChunkNow(x + dx, z + dz);
            if (chunk == null) continue;
            for (var be : chunk.getBlockEntities().values()) {
                if (--budget < 0) return false;
                if (be instanceof LaserTargetingPodBlockEntity && !be.isRemoved()
                        && id == VsPhysics.shipId(VsPhysics.shipAt(mc.level, be.getBlockPos()))) return true;
            }
        }
        return false;
    }

    boolean acceptPod(Minecraft mc, BlockPos p) {
        long now = System.nanoTime();
        if (!waiting) {
            if (cancelledWorld == null || cancelledWorld.get() != mc.level || now > cancelledUntil) {
                forgetGrant();
                return false;
            }
            if (cancelledShip != VsPhysics.shipId(VsPhysics.shipAt(mc.level, p))) return false;
            forgetGrant();
            EoClientSession.releaseUnusedGrant(p);
            return true;
        }
        if (mc.level != world) { close(false); forgetGrant(); return false; }
        boolean accept = valid(mc, now) && FlightPhotoView.selected()
                && ship == VsPhysics.shipId(VsPhysics.shipAt(mc.level, p));
        waiting = false;
        forgetGrant();
        if (!accept) {
            EoClientSession.releaseUnusedGrant(p);
            close(false);
        } else {
            EoClientSession.begin(p);
            pos = p.immutable();
            nonce = EoClientSession.sessionId();
            started = now;
        }
        return true;
    }

    private boolean sameSeat(Minecraft mc) {
        return active() && world == mc.level && mc.player != null && mc.player.isAlive() && mc.getConnection() != null
                && seat == mc.player.getVehicle() && CraftClient.canPhoto()
                && ship == VsPhysics.shipId(VsPhysics.seatedShip(mc.player));
    }

    /** A deliberate change of rack in T can transfer control. Never adopt another operator's nonce. */
    boolean reselect(Minecraft mc) {
        if (!sameSeat(mc) || !(waiting ? EoClientSession.sessionId() == null : owns())) return false;
        BlockPos next = selectedRack();
        return rack ? !pos.equals(next) : next != null;
    }

    boolean valid(Minecraft mc, long now) {
        if (!sameSeat(mc)) return false;
        if (waiting) return EoClientSession.sessionId() == null && now - started < TIMEOUT;
        if (!owns() || rack && !pos.equals(selectedRack()) || integral && !pos.equals(CannonRadarClient.turret(ship))) return false;
        return EoClientSession.ready() ? EoClientSession.silenceNanos(now) < TIMEOUT : now - started < TIMEOUT;
    }

    void forgetGrant() { cancelledWorld = null; cancelledUntil = cancelledShip = 0; }

    void close(boolean laserOn) {
        if (waiting) {
            cancelledWorld = new java.lang.ref.WeakReference<>(world);
            cancelledShip = ship;
            cancelledUntil = System.nanoTime() + TIMEOUT;
        }
        if (owns()) {
            if (ready() && Minecraft.getInstance().getConnection() != null) {
                EoClientSession.action(EoAction.UNTRACK);
                // A native pod can outlive EXIT. A rack detaches the unpinned beam itself.
                if (!rack && laserOn) EoClientSession.action(EoAction.LASER);
            }
            EoClientSession.end();
        }
        nonce = null;
        pos = null;
        world = seat = null;
        waiting = rack = integral = false;
        ship = started = 0;
    }
}
