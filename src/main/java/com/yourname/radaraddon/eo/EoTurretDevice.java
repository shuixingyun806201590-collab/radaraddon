package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.cannon.AircraftCannonBlock;
import com.yourname.radaraddon.cannon.BellyTurretCannonBlockEntity;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.eo.net.EoIntentPacket;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** View-only optical head. One per current seat pilot, never registered as a pod, laser or rack. */
final class EoTurretDevice extends LaserTargetingPodBlockEntity {
    private static final Map<UUID,EoTurretDevice> OPEN = new HashMap<>();
    private final BellyTurretCannonBlockEntity mount;
    private final long ship;
    private final UUID seat;
    private final UUID pilot;

    private EoTurretDevice(ServerPlayer viewer, BellyTurretCannonBlockEntity gun, long id) {
        super(gun.getBlockPos(), RadarAddonMod.LASER_TARGETING_POD_BLOCK.get().defaultBlockState()
                .setValue(LaserTargetingPodBlock.FACING, gun.getBlockState().getValue(AircraftCannonBlock.FACING)));
        setLevel(viewer.serverLevel());
        pilot = viewer.getUUID();
        seat = viewer.getVehicle().getUUID();
        mount = gun;
        ship = id;
    }

    @Override public UUID getUser() { return pilot; }
    @Override public boolean setUser(UUID user) {
        if (user == null) eo().close();
        return user == null || pilot.equals(user);
    }
    @Override public boolean eoCanUse(ServerPlayer p) {
        if (p == null || !p.isAlive() || p.isSpectator() || p.serverLevel() != level || !pilot.equals(p.getUUID())
                || p.getVehicle() == null || !seat.equals(p.getVehicle().getUUID())
                || mount.isRemoved() || mount.getLevel() != level || !level.hasChunkAt(worldPosition)
                || p.serverLevel().getExistingBlockEntity(worldPosition) != mount || eoOwnShipId() != ship) return false;
        var craft = VsPhysics.seatedShip(p);
        return VsPhysics.shipId(craft) == ship && CraftSessions.cannonHeading(p, craft) != null;
    }
    @Override public Vec3 eoOrigin() {
        // Main lens on the yaw yoke, model origin (4.34, 10.65, .55) px when facing north.
        Vec3 right = mount.localRight(1);
        Vec3 origin = Vec3.atCenterOf(worldPosition).add(RackVisualShift.offset(mount))
                .add(right.scale(-3.66 / 16)).add(right.z * (7.45 / 16), 2.65 / 16, -right.x * (7.45 / 16));
        return VsPhysics.pointToWorld(VsPhysics.shipAt(level, worldPosition), origin, false);
    }
    @Override public boolean eoCanIlluminate() { return false; }
    @Override public BlockPos eoSelectedRack() { return null; }
    @Override public boolean eoFireReady(ServerLevel level) { return false; }
    @Override public void eoPublishObservation() {}
    @Override public void setChanged() {}
    @Override public void onLoad() {}

    static boolean route(ServerPlayer viewer, EoIntentPacket packet) {
        ServerLevel level = viewer.serverLevel();
        UUID id = viewer.getUUID();
        var current = OPEN.get(id);
        if (packet.action() != EoAction.BEGIN) {
            if (current == null || !current.getBlockPos().equals(packet.pos()) ||
                    !packet.session().equals(current.eo().session().id())) return false;
            if (!current.eoCanUse(viewer) || packet.action() == EoAction.EXIT
                    && current.eo().session().accept(id, packet.session(), packet.sequence())) {
                current.release();
            } else switch (packet.action()) {
                case AIM_WORLD, TRACK, UNTRACK, CHANNEL -> current.eo().intent(viewer, packet);
                default -> { /* no laser, rack configuration or fire authority */ }
            }
            return true;
        }
        if (packet.mode() != EoIntentPacket.BEGIN_FLIGHT_SUBVIEW || !level.hasChunkAt(packet.pos())
                || !(level.getExistingBlockEntity(packet.pos()) instanceof BellyTurretCannonBlockEntity gun)) return false;
        if (viewer.getVehicle() == null || !gun.getBlockState().getValue(AircraftCannonBlock.FACING).getAxis().isHorizontal()
                || EoRackSessionHistory.retired(level, id, packet.session())) return true;
        long ship = VsPhysics.shipId(VsPhysics.seatedShip(viewer));
        if (ship <= 0 || ship != VsPhysics.shipId(VsPhysics.shipAt(level, packet.pos()))) return true;
        if (current != null && current.mount == gun && packet.session().equals(current.eo().session().id())) return true;
        var head = new EoTurretDevice(viewer, gun, ship);
        if (!head.eoCanUse(viewer)) return true;
        if (current != null) current.release();
        OPEN.put(id, head);
        head.eo().begin(viewer, packet.session());
        return true;
    }

    private void retire() {
        ServerLevel server = (ServerLevel)level;
        EoRackSessionHistory.retire(server, pilot, eo().session().id());
        eo().remove(server);
    }

    private void release() {
        if (OPEN.remove(pilot, this)) retire();
    }

    static void tick(ServerLevel level) {
        var iterator = OPEN.values().iterator();
        while (iterator.hasNext()) {
            var head = iterator.next();
            if (head.level != level) continue;
            var viewer = level.getServer().getPlayerList().getPlayer(head.pilot);
            if (head.eo().hasSession() && head.eoCanUse(viewer) && OpticalTargetRef.finite(head.eoOrigin())) head.eo().tick(level);
            else {
                iterator.remove();
                head.retire();
            }
        }
    }

    static void release(UUID id) {
        var previous = OPEN.get(id);
        if (previous != null) previous.release();
    }

    static void clear(ServerLevel level) {
        OPEN.values().removeIf(head -> head.level == level);
    }
    static void clearAll() { OPEN.clear(); }
}
