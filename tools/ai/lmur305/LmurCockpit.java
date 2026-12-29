package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.eo.EoCameraMath;
import com.yourname.radaraddon.client.eo.EoClientSession;
import com.yourname.radaraddon.eo.LmurWorld;
import com.yourname.radaraddon.eo.WeaponSeekerMode;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.AirborneRadarDataPacket;
import com.yourname.radaraddon.network.AirborneScanWire;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Exercise the production HMD with a controlled head cue, then the in-world targeting pod. */
public final class LmurCockpit {
    private static AirborneRadarDataPacket radar;
    private static boolean trackSent;
    private static Vec3 target;
    private static final float ZOOM = (float)EoCameraMath.fovMulOfLevel(1);

    public static void feed(LmurWorld world, List<AirbornePylonSnap> rows, boolean locked) {
        Vec3 eye = Vec3.atCenterOf(world.pod);
        Vec3 marker = LmurWorld.point(world.orange);
        var contact = new AirborneRadarTarget(305L, marker, Vec3.ZERO, eye.distanceTo(marker), false, false);
        radar = new AirborneRadarDataPacket(world.origin, eye, locked ? List.of(contact) : List.of(),
                List.of(), 0, 0, Vec3.ZERO, Vec3.ZERO, 0, false, -1, false, -1, false,
                List.of(), true, AirborneRadarBlockEntity.AirborneMode.TWS, 0, "", List.of(), "",
                true, world.pod, rows);
        radar.scan = new AirborneScanWire(Float.NaN, 0, 60, 20, 60, 20, 0, false, true, locked ? 305L : 0L, 0);
        SensorFeedCache.putAirborne(radar);
        var groups = StoresVisuals.group(rows);
        if (groups.size() != 2 || groups.get(0).ammo() != 1 || groups.get(1).ammo() != 4
                || !rows.get(0).fireReady() || !rows.get(1).fireReady()) {
            throw new IllegalStateException("HMD did not receive two ready groups");
        }
    }

    public static void hmd(Minecraft mc, GuiGraphics graphics, int selection) {
        HudStoresBar.select(selection);
        AirborneHmdHud.render(graphics, mc, radar.pos, 0, AirborneHmdHud.REJ_NORM, 0, true, -1, -1);
    }

    public static boolean storesReady(int selection) {
        var layout = HudStoresBar.lastLayout();
        var feed = SensorFeedCache.getAirborne(radar.pos);
        return feed != null && EoHeadAimClient.lmurStatus(feed).equals(selection == 0 ? "LOBL EO" : "LOAL DL")
                && layout != null && layout.hits.size() == 2 && HudStoresBar.selectedIndex() == selection;
    }

    public static void enter(LmurWorld world, boolean second) {
        trackSent = false;
        target = LmurWorld.point(second ? world.cyan : world.orange);
        Vec3 d = target.subtract(Vec3.atCenterOf(world.pod));
        float yaw = Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-d.x, d.z)) - 180f);
        float pitch = (float)Math.toDegrees(Math.atan2(-d.y, d.horizontalDistance()));
        LaserPodClientController.enter(world.pod, 0, -1, ZOOM, yaw, pitch, 0, false);
    }

    public static void tick() {
        if (!trackSent && EoClientSession.ready()) {
            EoClientSession.action(EoAction.UNTRACK);
            EoClientSession.sendAimWorld(LaserPodClientController.getLookYaw(), LaserPodClientController.getLookPitch(),
                    ZOOM, false, target);
            EoClientSession.action(EoAction.TRACK);
            trackSent = true;
        }
    }

    public static boolean observed(LmurWorld world, boolean second) {
        var state = EoClientSession.state();
        var slots = LaserPodClientController.getRackSlots();
        int i = LaserPodClientController.getSelectedRack();
        BlockPos rack = second ? world.quad : world.single;
        var mode = second ? WeaponSeekerMode.TV : WeaponSeekerMode.INFRARED;
        return trackSent && state != null && state.fireReady && EoClientSession.observationFresh()
                && state.seekerMode == mode.ordinal() && state.weaponState.contains(second ? "LOAL DL" : "LOBL READY")
                && "TRACKING".equals(state.trackState) && state.target != null && state.aim.distanceTo(target) < .8
                && slots != null && i >= 0 && i < slots.size() && slots.get(i).rackPos().equals(rack)
                && slots.get(i).count() == (second ? 4 : 1);
    }

    public static String status() {
        var state = EoClientSession.state();
        return "session=" + EoClientSession.ready() + " trackSent=" + trackSent + " target=" + target
                + (state == null ? " no state" : " weapon=" + state.weaponState + " ready=" + state.fireReady
                + " track=" + state.trackState + " aim=" + state.aim + " reason=" + state.reason)
                + " selected=" + LaserPodClientController.getSelectedRack()
                + " slots=" + LaserPodClientController.getRackSlots();
    }

    public static void leave() {
        if (EoClientSession.ready()) EoClientSession.action(EoAction.UNTRACK);
        LaserPodClientController.exit();
    }
}
