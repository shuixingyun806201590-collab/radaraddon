package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.cannon.CannonRadarSnapshot;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.eo.FlightPhotoWeapons;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A geometric convergence cue. The pilot can look away without steering the guns. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonSight {
    private static final int WHITE = 0xffedf7ff, EMPTY = 0xffefbb6e;
    // Fifteen possible presets. Do the inventory work only on a new radar snapshot.
    private static final int[] ranges = new int[15];
    private static CannonRadarSnapshot previous;
    private static int count, rounds;
    private static String caption, ammunition;

    private CannonSight() {}

    private static void update(CannonRadarSnapshot snapshot) {
        previous = snapshot;
        int mask = 0;
        rounds = count = 0;
        for (var cannon : snapshot.cannons()) {
            if (cannon.profile() == com.yourname.radaraddon.cannon.AircraftCannonProfile.BELLY_30) continue;
            rounds += cannon.rounds();
            mask |= 1 << ((cannon.meters() - 100) / 50);
        }
        StringBuilder label = new StringBuilder("CONV ");
        for (int i = 0; i < ranges.length; i++) if ((mask & (1 << i)) != 0) {
            ranges[count] = 100 + 50 * i;
            if (count < 3) {
                if (count > 0) label.append('/');
                label.append(ranges[count]);
            }
            count++;
        }
        if (count > 3) label.append("…");
        ammunition = "GUN  " + rounds;
        caption = label.append("M  ·  ").append(rounds).toString();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { previous = null; }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void draw(RenderGuiEvent.Post e) {
        if (!FlightPhotoView.selected() && !LaserPodClientController.isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || mc.options.hideGui
                || !(mc.player.getVehicle() instanceof Seat2Entity) || MissileChaseCamController.isActive()
                || LaserPodClientController.isWsoSession()) return;
        var ship = VsPhysics.clientCarrier(mc.player);
        if (ship == null) return;
        var snapshot = CannonRadarClient.forShip(ship.getId());
        if (snapshot == null || snapshot.cannons().isEmpty()) return;
        if (snapshot != previous) update(snapshot);
        if (count == 0) return;
        var g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight(), cx = w/2, cy = h/2;
        int ink = rounds == 0 ? EMPTY : WHITE;
        if (LaserPodClientController.isActive() || !FlightPhotoWeapons.cannonDirect()) {
            HmdSymbology.textCentered(g, mc.font, ammunition, cx, h - 36, ink);
            return;
        }
        Vec3 center = VsPhysics.pointToWorld(ship, snapshot.center(), true);
        Vec3 nose = CraftClient.podForward(ship);
        if (nose == null) nose = VsPhysics.directionToWorld(ship, snapshot.cannons().get(0).forward(), true);
        if (center == null || nose == null || nose.lengthSqr() < 1e-8) return;
        nose = nose.normalize();
        boolean labelled = false;
        int lastX = -100, lastY = -100;
        for (int i = 0; i < count; i++) {
            int[] p = HudWorldProjector.project(mc, center.add(nose.scale(ranges[i])), cx, cy, w, h);
            if (p == null || p.length < 3) continue;
            if (p[2] == 0) {
                if (i == 0) HmdSymbology.drawCaret(g,p[0],p[1],Integer.compare(p[0],cx),Integer.compare(p[1],cy),ink);
                continue;
            }
            if (Math.abs(lastX-p[0]) < 5 && Math.abs(lastY-p[1]) < 5) continue;
            lastX = p[0];
            lastY = p[1];
            if (!labelled) {
                HmdSymbology.textCentered(g,mc.font,caption,lastX,lastY-23,ink);
                labelled = true;
            }
            HmdSymbology.drawCircle(g,lastX,lastY,6,ink,18);
            g.fill(lastX-1,lastY-1,lastX+1,lastY+1,ink);
        }
    }
}
