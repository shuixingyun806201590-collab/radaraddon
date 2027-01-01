package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.eo.WeaponSeekerMode;
import com.yourname.radaraddon.fleet.FleetLauncherKind;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;

/** Shared cockpit selection for the camera, the EO lease and the overlay. No radar contacts involved. */
public final class FlightPhotoWeapons {
    private FlightPhotoWeapons() {}

    private static WeakReference<Object> lastSeat = new WeakReference<>(null);
    private static int lastTick;
    private static Object snapshot;
    private static LaserPodRackEntry result;

    /** Internal guns have their own per-ship snapshot and never contribute a station. */
    public static boolean hasActiveAutocannon() {
        var player = Minecraft.getInstance().player;
        if (player == null || !(player.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity)) return false;
        var ship = VsPhysics.clientCarrier(player);
        if (ship == null) return false;
        var guns = com.yourname.radaraddon.cannon.client.CannonRadarClient.forShip(ship.getId());
        return guns != null && !guns.cannons().isEmpty();
    }

    public static boolean cannonDirect() {
        return RackSeekerTile.shortControl() && selected() == null && hasActiveAutocannon()
                && FlightPhotoSource.turret(Minecraft.getInstance()) == null && !FlightPhotoOptics.physicalSight();
    }

    public static LaserPodRackEntry selected() {
        var entry = display();
        if (entry == null || !entry.loaded()) return null;
        return entry.kind() == LaserPodRackScan.KIND_VIKHR && entry.count() <= 0 ? null : entry;
    }

    /** The empty APU-6 remains mounted and visible, but cannot own a camera or EO lease. */
    static LaserPodRackEntry display() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !VsPhysics.isLiveLevel(mc.level)) return null;
        var seat = mc.player.getVehicle();
        if (seat == null) return null;
        var p = RackSeekerTile.selectedPylon();
        LaserPodRackEntry pod = null;
        if (p == null) {
            var slots = LaserPodClientController.getRackSlots();
            int i = LaserPodClientController.getSelectedRack();
            if (slots == null || i < 0 || i >= slots.size()) return null;
            pod = slots.get(i);
            if (pod == null || pod.rackPos() == null) return null;
        } else if (p.pos() == null) {
            // An empty cockpit selection is authoritative. Never resurrect an older pod selection.
            return null;
        }
        boolean loaded = p == null ? pod.loaded() : p.loaded();
        byte kind = p == null ? pod.kind() : p.kind();
        if (!loaded && kind != LaserPodRackScan.KIND_VIKHR) return null;
        Object current = p == null ? pod : p;
        if (lastSeat.get() == seat && lastTick == mc.player.tickCount && snapshot == current) return result;
        if (lastSeat.get() != seat) lastSeat = new WeakReference<>(seat);
        lastTick = mc.player.tickCount;
        snapshot = current;
        var entry = p == null ? pod : new LaserPodRackEntry(p.pos(), loaded, Byte.toUnsignedInt(p.count()), kind);
        long id = VsPhysics.shipId(VsPhysics.seatedShip(mc.player));
        result = id != 0 && id == VsPhysics.shipId(VsPhysics.shipAt(mc.level, entry.rackPos())) ? entry : null;
        return result;
    }

    static String ammoText(LaserPodRackEntry entry) {
        if (entry.kind() != LaserPodRackScan.KIND_VIKHR) return Integer.toString(entry.count());
        int cap = FleetLauncherKind.VIKHR_APU6.cells;
        int count = entry.loaded() ? Math.max(0, Math.min(cap, entry.count())) : 0;
        return count + "/" + cap;
    }

    static boolean laserKind(byte kind) {
        return LaserPodRackScan.isLaserSeekerKind(kind) || LaserPodRackScan.isDualModeBombKind(kind);
    }

    static boolean imageKind(byte kind, int mode) {
        if (!LaserPodRackScan.isOpticalSeekerKind(kind) || laserKind(kind)) return false;
        if (kind == LaserPodRackScan.KIND_KH38MT || LaserPodRackScan.isLmurKind(kind)) return true;
        // A multimode rack in GPS or laser mode must not turn on image acquisition.
        return (mode == WeaponSeekerMode.INFRARED.ordinal() && LaserPodRackScan.supportsOpticalMode(kind, WeaponSeekerMode.INFRARED))
                || (mode == WeaponSeekerMode.TV.ordinal() && LaserPodRackScan.supportsOpticalMode(kind, WeaponSeekerMode.TV))
                || (mode == WeaponSeekerMode.VISIBLE.ordinal() && LaserPodRackScan.supportsOpticalMode(kind, WeaponSeekerMode.VISIBLE));
    }

    static boolean imageSelected() {
        var s = EoClientSession.state();
        var rack = selected();
        return s != null && rack != null && rack.rackPos().equals(EoClientSession.position())
                && imageKind(rack.kind(), s.seekerMode);
    }
}
