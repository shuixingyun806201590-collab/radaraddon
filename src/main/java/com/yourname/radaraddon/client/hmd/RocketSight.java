package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.bombsight.RocketPrediction;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.munition.runtime.MunitionRuntimeConfig;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The one selected rocket rack. Only read loaded terrain, never move the camera or issue a shot. */
final class RocketSight {
    private static final RocketPrediction predictor = new RocketPrediction();
    private static final int INK = 0xfff5f8fa;
    private static WeakReference<Level> world = new WeakReference<>(null);
    private static long tick;
    private static LaserPodRackEntry selected;
    private static Vec3 impact;

    private RocketSight() {}

    static void draw(GuiGraphics g, Minecraft mc, LaserPodRackEntry rack, boolean hasServer, Vec3 serverPoint) {
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        if (hasServer) {
            impact = serverPoint;
            selected = null;
        } else if (world.get() != mc.level || now != tick || !rack.equals(selected)) {
            if (world.get() != mc.level) world = new WeakReference<>(mc.level);
            selected = rack;
            tick = now;
            impact = predictor.solve(mc.level, rack.rackPos(), rack.kind(), MunitionRuntimeConfig.defaultEnabled());
        }
        int w = g.guiWidth(), h = g.guiHeight(), cx = w/2, cy = h/2;
        if (impact == null) {
            HmdSymbology.textCentered(g, mc.font, "RKT OUT", cx, cy+28, INK);
            return;
        }
        int[] p = HudWorldProjector.project(mc, impact, cx, cy, w, h);
        if (p[2] == 0) {
            HmdSymbology.drawCaret(g, p[0], p[1], Integer.compare(p[0],cx), Integer.compare(p[1],cy), INK);
            HmdSymbology.textCentered(g, mc.font, "RKT", p[0], p[1]+(p[1]>cy ? -16 : 8), INK);
            return;
        }
        double range = impact.distanceTo(mc.gameRenderer.getMainCamera().getPosition());
        double focal = h / (2 * Math.tan(Math.toRadians(HudWorldProjector.worldFovDeg() * .5)));
        byte kind = FleetRackKinds.base(rack.kind());
        // Pod tubes have zero random shot inaccuracy. The dashed salvo ring indicates multiple rounds.
        boolean singleAxis = kind == com.yourname.radaraddon.LaserPodRackScan.KIND_S25O || RocketpodOps.isRocketKind(kind);
        double spread = singleAxis ? 0 : range * Math.tan(Math.toRadians(FarRocketOps.SPREAD_SIGMA_DEG));
        int radius = (int) Math.min(h/3, Math.max(12, Math.round(focal * spread / Math.max(1,range))));
        HmdSymbology.drawCircle(g,p[0],p[1],8,INK,12);
        g.fill(p[0]-1,p[1]-1,p[0]+1,p[1]+1,INK);
        if (rack.count() > 1 || spread > 0) CcipHud.dashedRing(g,p[0],p[1],radius,0xbbe0e4e5);
        HmdSymbology.textCentered(g,mc.font,"RKT  R"+Math.round(range),p[0],p[1]+13,INK);
    }

}
