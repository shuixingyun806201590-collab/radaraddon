package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.eo.WeaponSeekerMode;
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

    public static LaserPodRackEntry selected() {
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
            if (pod == null || !pod.loaded() || pod.rackPos() == null) return null;
        } else if (!p.loaded() || p.pos() == null) {
            // An empty cockpit selection is authoritative. Never resurrect an older pod selection.
            return null;
        }
        Object current = p == null ? pod : p;
        if (lastSeat.get() == seat && lastTick == mc.player.tickCount && snapshot == current) return result;
        if (lastSeat.get() != seat) lastSeat = new WeakReference<>(seat);
        lastTick = mc.player.tickCount;
        snapshot = current;
        var entry = p == null ? pod : new LaserPodRackEntry(p.pos(), true, Byte.toUnsignedInt(p.count()), p.kind());
        long id = VsPhysics.shipId(VsPhysics.seatedShip(mc.player));
        result = id != 0 && id == VsPhysics.shipId(VsPhysics.shipAt(mc.level, entry.rackPos())) ? entry : null;
        return result;
    }

    static boolean laserKind(byte kind) {
        return LaserPodRackScan.isLaserSeekerKind(kind) || LaserPodRackScan.isDualModeBombKind(kind);
    }

    static boolean imageKind(byte kind, int mode) {
        if (!LaserPodRackScan.isOpticalSeekerKind(kind) || laserKind(kind)) return false;
        if (kind == LaserPodRackScan.KIND_KH38MT) return true;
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
