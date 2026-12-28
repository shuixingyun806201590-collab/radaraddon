package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bombsight.net.NordenCcipPacket;
import com.yourname.radaraddon.bombsight.net.NordenCcipWatchPacket;
import com.yourname.radaraddon.bombsight.net.NordenNetwork;
import com.yourname.radaraddon.bombsight.NordenRackGeometry;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.eo.EoClientSession;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * CCIP-1 pilot HUD layer, War Thunder style (user 11-03: "做一个和战争雷霆差不多的CCIP"; "飞行员切到自由下落的武器就自动开启CCIP").
 * On by itself while the rack the fire key takes next is a free-fall bomb or rocket ({@link HudRadarScope#ccipRack}); the server
 * (NordenCcipService) answers with the true impact point of a bomb released now. Drawn, world-stabilised through
 * {@link HudWorldProjector}:
 * <ul>
 * <li>flight path marker: the aircraft's real velocity direction (server VS point velocity);</li>
 * <li>bomb fall line: from the marker to the pipper;</li>
 * <li>CCIP pipper: ring and centre dot on the impact point (dashed ring when the ground there is not loaded: "EST"); a cluster
 * canister ("CBU") marks where its bomblets land, the centre of their pattern on the ground (they fall from the burst since
 * 11-05), with the pattern's ring; out of view: an edge caret toward it;</li>
 * <li>readout under the pipper: fall time, slant range (blocks), quantisation when over 2 blocks.</li>
 * </ul>
 * Between solution packets (every 2 ticks) the point is carried at its measured rate (at most EXTRAPOLATE_S). Client only;
 * top-level class.
 */
@OnlyIn(Dist.CLIENT)
public final class CcipHud {
    static final long WATCH_MS = 500L, STALE_NS = 700_000_000L;
    static final double EXTRAPOLATE_S = 0.5;
    static final int PIPPER_R = 9;

    @Nullable private static BlockPos watchRadar, watchRack;
    private static long lastWatchMs;
    private static boolean watching;
    @Nullable private static NordenCcipPacket sol;
    private static long solNs;
    @Nullable private static Vec3 impact;
    /** Impact point motion, blocks per second. */
    private static Vec3 rate = Vec3.ZERO;
    private static long impactNs;

    private CcipHud() {}

    public static void onPacket(NordenCcipPacket p) {
        if (watchRack == null || !watchRack.equals(p.rack) || !p.radar.equals(watchRadar)) return;
        long ns = System.nanoTime();
        sol = p;
        solNs = ns;
        if ((p.flags & NordenCcipPacket.HAS_SOLUTION) == 0) { impact = null; rate = Vec3.ZERO; return; }
        Vec3 now = new Vec3(p.ix, p.iy, p.iz);
        double dt = (ns - impactNs) / 1e9;
        if (impact != null && dt > 0.02 && dt < 0.5 && now.distanceTo(impact) < 400) {
            Vec3 meas = now.subtract(impact).scale(1 / dt);
            rate = rate.scale(0.5).add(meas.scale(0.5)); // packet arrival jitter
        } else {
            rate = new Vec3(p.px * 20.0, 0, p.pz * 20.0); // first fix: the point moves about as the aircraft does
        }
        impact = now;
        impactNs = ns;
    }

    /** Keep the server's watch on the rack the fire key takes; drop it when the selection has no CCIP. Main thread. */
    private static void watch(BlockPos radarPos, BlockPos rack) {
        long ms = System.currentTimeMillis();
        if (rack == null || radarPos == null) {
            if (watching && watchRadar != null && watchRack != null && Minecraft.getInstance().getConnection() != null) {
                NordenNetwork.sendToServer(new NordenCcipWatchPacket(watchRadar, watchRack, false));
            }
            watching = false;
            watchRack = null;
            sol = null;
            impact = null;
            return;
        }
        if (!rack.equals(watchRack) || !radarPos.equals(watchRadar)) {
            watchRack = rack.immutable();
            watchRadar = radarPos.immutable();
            sol = null;
            impact = null;
            rate = Vec3.ZERO;
            lastWatchMs = 0;
        }
        if (ms - lastWatchMs >= WATCH_MS && Minecraft.getInstance().getConnection() != null) {
            NordenNetwork.sendToServer(new NordenCcipWatchPacket(watchRadar, watchRack, true));
            lastWatchMs = ms;
            watching = true;
        }
    }

    @Nullable
    static Vec3 impactNow() {
        Vec3 i = impact;
        if (i == null) return null;
        double dt = Math.min(EXTRAPOLATE_S, (System.nanoTime() - impactNs) / 1e9);
        return i.add(rate.scale(dt));
    }

    static void draw(GuiGraphics g, Font font, Minecraft mc, BlockPos radarPos, int cx, int cy, int sw, int sh, float alpha) {
        if (mc == null || mc.player == null || radarPos == null) return;
        if (FlightPhotoView.selected() || LaserPodClientController.isActive()) return;
        var pylon = HudRadarScope.ccipPylon(radarPos);
        BlockPos rackPos = HudRadarScope.ccipRack(radarPos, pylon);
        watch(radarPos, rackPos);
        if (rackPos != null && pylon != null && rackPos.equals(pylon.pos()) && LaserPodRackScan.isRocketKind(pylon.kind())) {
            rocket(g, mc, rackPos, pylon.kind(), Byte.toUnsignedInt(pylon.count()));
        } else paint(g, font, mc, cx, cy, sw, sh, alpha, null, false);
    }

    /** The optical sight and the helmet share one subscription. Never pick a second rack behind the pilot's back. */
    public static void optical(GuiGraphics g, Minecraft mc, LaserPodRackEntry rack, Vec3 target) {
        BlockPos station = HeadTrackRenderer.activeFcrPos != null ? HeadTrackRenderer.activeFcrPos
                : HeadTrackRenderer.activeRadarPos;
        if (station == null || LaserPodClientController.isActive() && !LaserPodClientController.isRackView()
                && EoClientSession.ready()) station = EoClientSession.position();
        boolean loaded = rack != null && rack.loaded() && rack.rackPos() != null;
        boolean bomb = loaded && NordenRackGeometry.freeFall(rack.kind());
        boolean rocket = loaded && com.yourname.radaraddon.LaserPodRackScan.isRocketKind(rack.kind());
        watch(station, bomb || rocket ? rack.rackPos() : null);
        if (bomb) {
            int w = g.guiWidth(), h = g.guiHeight();
            if (sol == null || System.nanoTime() - solNs > STALE_NS || (sol.flags & NordenCcipPacket.UNSUPPORTED) != 0) {
                HmdSymbology.textCentered(g, mc.font, "CCIP ---", w/2, h/2+28, 0xffeeeeee);
                return;
            }
            paint(g, mc.font, mc, w/2, h/2, w, h, 1, target, true);
        } else if (rocket) {
            rocket(g, mc, rack.rackPos(), rack.kind(), rack.count());
        }
    }

    private static void rocket(GuiGraphics g, Minecraft mc, BlockPos rack, byte kind, int count) {
        boolean current = sol != null && System.nanoTime() - solNs <= STALE_NS
                && (sol.flags & (NordenCcipPacket.HAS_SOLUTION | NordenCcipPacket.UNSUPPORTED)) == NordenCcipPacket.HAS_SOLUTION;
        RocketSight.draw(g, mc, rack, kind, count, current, current ? impactNow() : null,
                current && (sol.flags & NordenCcipPacket.ESTIMATED_GROUND) != 0);
    }

    private static void paint(GuiGraphics g, Font font, Minecraft mc, int cx, int cy, int sw, int sh,
                              float alpha, Vec3 target, boolean optical) {
        NordenCcipPacket s = sol;
        if (s == null || System.nanoTime() - solNs > STALE_NS || (s.flags & NordenCcipPacket.UNSUPPORTED) != 0) return;
        int col = optical ? 0xfff7faf9 : HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha);
        int dim = HmdSymbology.withAlpha(col, alpha * 0.7f);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();

        // flight path marker: where the aircraft is actually going
        int fx = Integer.MIN_VALUE, fy = 0;
        Vec3 v = new Vec3(s.px, s.py, s.pz);
        if (v.lengthSqr() > 0.05 * 0.05) {
            int[] f = HudWorldProjector.project(mc, cam.add(v.normalize().scale(2000)), cx, cy, sw, sh);
            if (f != null && f.length >= 3 && (f[2] != 0 || optical)) {
                fx = f[0];
                fy = f[1];
                if (f[2] != 0) drawFpm(g, fx, fy, col);
                else HmdSymbology.drawCaret(g, fx, fy, Integer.compare(fx,cx), Integer.compare(fy,cy), col);
            }
        }

        Vec3 imp = impactNow();
        if (imp == null || (s.flags & NordenCcipPacket.HAS_SOLUTION) == 0) {
            HmdSymbology.textCentered(g, font, "CCIP ---", cx, cy + 40, dim);
            return;
        }
        int[] p = HudWorldProjector.project(mc, imp, cx, cy, sw, sh);
        if (p == null || p.length < 2) return;
        boolean on = p.length < 3 || p[2] != 0;
        boolean est = (s.flags & NordenCcipPacket.ESTIMATED_GROUND) != 0, burst = (s.flags & NordenCcipPacket.BURST) != 0;
        if (optical && target != null && !est) {
            String timing = GroundSightMath.release(target.x-imp.x, target.z-imp.z, s.px, s.pz, s.step);
            if (timing != null) HmdSymbology.textCentered(g, font, timing, cx, cy - sh/3, col);
        }
        if (fx != Integer.MIN_VALUE) {
            // bomb fall line: from the marker to the pipper's edge
            double dx = p[0] - fx, dy = p[1] - fy, d = Math.hypot(dx, dy);
            if (d > PIPPER_R + 6) {
                int ex = (int) Math.round(p[0] - dx / d * (on ? PIPPER_R + 1 : 8)), ey = (int) Math.round(p[1] - dy / d * (on ? PIPPER_R + 1 : 8));
                int sx = (int) Math.round(fx + dx / d * 7), sy = (int) Math.round(fy + dy / d * 7);
                HmdSymbology.line(g, sx, sy, ex, ey, col);
            }
        }
        if (!on) {
            HmdSymbology.drawCaret(g, p[0], p[1], Integer.compare(p[0], cx), Integer.compare(p[1], cy), col);
            HmdSymbology.textCentered(g, font, "CCIP", p[0], p[1] + (p[1] > cy ? -18 : 10), col);
            return;
        }
        if (est) dashedRing(g, p[0], p[1], PIPPER_R, col); else HmdSymbology.drawCircle(g, p[0], p[1], PIPPER_R, col, 12);
        g.fill(p[0] - 1, p[1] - 1, p[0] + 1, p[1] + 1, col);
        double range = cam.distanceTo(imp);
        if (burst) {
            // bomblets land within half the pattern of its centre (ClusterSubOps.scatter, same velocity for all): that ring, at this range
            double fovPx = sh / (2 * Math.tan(Math.toRadians(HudWorldProjector.worldFovDeg()) / 2));
            int rr = (int) Math.round(com.yourname.radaraddon.munitions.ClusterSubOps.halfSpreadForRack(mc.level, watchRack) * fovPx / Math.max(1, range));
            if (rr > PIPPER_R + 3 && rr < sh) dashedRing(g, p[0], p[1], rr, dim);
        }
        String line = String.format(Locale.ROOT, "%.1fs  R%d", s.fallTicks / 20.0, Math.round(range));
        if (s.step > 4) line += String.format(Locale.ROOT, "  ±%d", Math.round(s.step / 2));
        HmdSymbology.textCentered(g, font, line, p[0], p[1] + PIPPER_R + 4, col);
        String tag = (burst ? "CBU" : "CCIP") + (est ? " EST" : "");
        HmdSymbology.text(g, font, tag, p[0] + PIPPER_R + 4, p[1] - PIPPER_R - 4, dim);
        if ((s.flags & NordenCcipPacket.CYCLING) != 0) { // KG bay bringing its next round down: the fire key would be refused now
            HmdSymbology.text(g, font, "WAIT", p[0] + PIPPER_R + 4, p[1] - PIPPER_R + 6, HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha));
        }
    }

    /** Velocity vector: ring, two wings, a fin. */
    private static void drawFpm(GuiGraphics g, int x, int y, int col) {
        HmdSymbology.drawCircle(g, x, y, 4, col, 30);
        HmdSymbology.hLine(g, x - 11, x - 5, y, col);
        HmdSymbology.hLine(g, x + 5, x + 11, y, col);
        HmdSymbology.vLine(g, x, y - 9, y - 5, col);
    }

    static void dashedRing(GuiGraphics g, int x, int y, int r, int col) {
        int n = Math.max(12, Math.min(48, r * 2));
        for (int i = 0; i < n; i += 2) {
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
            HmdSymbology.line(g, (int) Math.round(x + r * Math.cos(a0)), (int) Math.round(y + r * Math.sin(a0)),
                    (int) Math.round(x + r * Math.cos(a1)), (int) Math.round(y + r * Math.sin(a1)), col);
        }
    }
}
