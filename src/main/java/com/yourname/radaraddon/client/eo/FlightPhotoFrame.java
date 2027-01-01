package com.yourname.radaraddon.client.eo;

import com.mojang.math.Axis;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.testflight.craft.client.CraftFlightHud;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The main camera is the TV picture. Only HUD strokes and labels are drawn over the world. */
public final class FlightPhotoFrame {
    private static final int[] INPUT = ring(12), NOSE = ring(5);
    private static final RackSeekerProjection marker = new RackSeekerProjection();
    private static int tenth = -1;
    private static String zoomText = "";
    private FlightPhotoFrame() {}

    private static int fade(int color, double amount) {
        return (color & 0xffffff) | (int) Math.round((color >>> 24) * amount) << 24;
    }

    private static String magnification(double zoom) {
        int value = (int) Math.round(zoom * 10);
        if (value != tenth) {
            tenth = value;
            zoomText = value / 10 + "." + value % 10 + "x";
        }
        return zoomText;
    }

    public static int sightHalf(int w, int h, double zoom) {
        return OpticalSightHud.half(FlightPhotoTvLayout.half(w,h), zoom, FlightPhotoOptics.controlsRack());
    }

    public static void cinematic(GuiGraphics g, Minecraft mc, double blend, double hold, double zoom,
                                 Vec3 point, String code, double snap) {
        int w = g.guiWidth(), h = g.guiHeight();
        if (w < 216 || h < 184 || blend <= .2 && hold < .05) return;
        g.drawManaged(() -> {
            int half = sightHalf(w, h, zoom);
            if (blend > .2) {
                int ink = fade(EoTgpHud.SYM, blend), warm = fade(EoTgpHud.CAUTION, blend);
                LaserPodRackEntry station = FlightPhotoWeapons.selected();
                boolean cannon = station == null && FlightPhotoWeapons.hasActiveAutocannon()
                        && FlightPhotoSource.turret(mc) == null && !FlightPhotoOptics.physicalSight();
                boolean ballistic = cannon || station != null && !FlightPhotoOptics.turretTracking() && (com.yourname.radaraddon.bombsight.NordenRackGeometry.freeFall(station.kind())
                        || com.yourname.radaraddon.LaserPodRackScan.isRocketKind(station.kind()));
                if (!cannon) FlightPhotoRecognition.draw(g, mc, w, h, blend);
                if ((!ballistic || cannon) && code != null && point != null) gate(g, w, h, point, code, snap, ink, warm);
                if (cannon && point != null && code != null && CraftFlightHud.projectPoint(point, marker)) {
                    int cx = (int)Math.round(marker.screenX(w)), cy = (int)Math.round(marker.screenY(h));
                    String label = confirmed(code) ? "TRK" : "ACQ " + (int)(snap * 100);
                    if (cx > 0 && cx < w - 60 && cy > 34 && cy < h)
                        g.drawString(mc.font, label, cx + 22, cy - 25, confirmed(code) ? ink : warm);
                }
                Vec3 nose = FlightPhotoView.noseDirection();
                boolean turret = station == null && FlightPhotoSource.turret(mc) != null;
                Vec3 aim = turret ? com.yourname.radaraddon.cannon.client.TurretSight.aimPoint(mc)
                        : cannon ? null : FlightPhotoOptics.aimPoint();
                if (!cannon && !turret && aim == null) aim = FlightPhotoOptics.stabilized();
                if (!cannon) pane(g, mc, w, h, half, zoom, code, nose, aim, ink, warm);
                direction(g, w, h, FlightPhotoView.inputDirection(), INPUT, ink);
                direction(g, w, h, nose, NOSE, ink);
                if (!ballistic && !turret) sight(g, w, h, half, aim, warm);
                if (!cannon && blend > .7 && FlightPhotoView.selected()) {
                    com.yourname.radaraddon.client.hmd.CcipHud.optical(g, mc, station, confirmed(code) ? point : null);
                    if (!FlightPhotoOptics.integral()) OpticalSightHud.laser(g,mc,w/2,h/2+half+14);
                }
            }
            if (hold >= .05) {
                int span = Math.min(54, half - 4);
                int y = h / 2 + half + 16;
                g.fill(w / 2 - span - 1, y - 1, w / 2 + span + 1, y + 2, EoTgpHud.SHADOW);
                g.fill(w / 2 - span, y, w / 2 - span + (int) Math.round(2 * span * hold),
                        y + 1, EoTgpHud.CAUTION);
            }
        });
    }

    private static void pane(GuiGraphics g, Minecraft mc, int w, int h, int half, double zoom,
                             String code, Vec3 nose, Vec3 aim, int ink, int warm) {
        Font font = mc.font;
        int cx = w / 2, cy = h / 2, l = cx - half, r = cx + half, t = cy - half, b = cy + half;
        EoTgpHud.text(g, font, FlightPhotoView.mountLabel(),
                FlightPhotoTvLayout.labelX(w), FlightPhotoTvLayout.labelY(h), ink);
        EoTgpHud.box(g, l, t, r, b, ink);
        OpticalSightHud.scale(g,cx,cy,half,ink);
        // Leave room for both concentric flight rings even when the pointer is centred.
        EoTgpHud.hLine(g, l + 8, cx - 15, cy, ink);
        EoTgpHud.hLine(g, cx + 15, r - 8, cy, ink);
        EoTgpHud.vLine(g, cx, t + 26, cy - 15, ink);
        EoTgpHud.vLine(g, cx, cy + 15, b - 26, ink);

        String mode = code == null ? "CAGE" : "MARK".equals(code) ? "SRCH" : code;
        if (FlightPhotoOptics.stabilized() != null) mode = "STB";
        int mx = r - 5 - font.width(mode), row = t + 5;
        EoTgpHud.text(g, font, mode, mx, row, "MEM".equals(mode) || "ACQ".equals(mode) ? warm : ink);
        LaserPodRackEntry rack = FlightPhotoWeapons.display();
        String store = FlightPhotoSource.turret(mc) != null ? "30MM TURRET" : "NO WPN";
        if (rack != null) {
            String ammo = " " + FlightPhotoWeapons.ammoText(rack);
            int space = Math.max(0, mx - l - 10 - font.width(ammo));
            String name = font.plainSubstrByWidth(AirbornePylonSnap.hudTag(rack.kind()), space);
            var status = EoClientSession.observationFresh() ? EoClientSession.state() : null;
            String readiness = !rack.loaded() ? " EMPTY" : status == null ? "" : status.fireReady ? " RDY" : " WAIT";
            store = name + ammo + (font.width(name) + font.width(readiness) <= space ? readiness : "");
            // A U below the frame denotes a selected station. Never imply a rack on an empty airframe.
            EoTgpHud.vLine(g, cx - 6, b + 5, b + 10, ink);
            EoTgpHud.vLine(g, cx + 6, b + 5, b + 10, ink);
            EoTgpHud.hLine(g, cx - 6, cx + 6, b + 10, ink);
        }
        EoTgpHud.text(g, font, store, l + 5, row, ink);
        row += font.lineHeight + 2;
        String laser = FlightPhotoOptics.integral() ? "EO" : OpticalSightHud.clock(laserStatus());
        EoTgpHud.text(g, font, laser, l + 5, row, warm);
        String lens = magnification(zoom);
        EoTgpHud.text(g, font, lens, r - 5 - font.width(lens), row, ink);

        var camera = mc.gameRenderer.getMainCamera();
        Vec3 look = aim == null ? Vec3.directionFromRotation(camera.getXRot(), camera.getYRot())
                : aim.subtract(camera.getPosition());
        gimbal(g, l + 5, b - 5, nose, look, ink);
        String distance = "R " + range(mc, aim);
        EoTgpHud.text(g, font, distance, r - 5 - font.width(distance), b - 4 - font.lineHeight, ink);
    }

    private static String laserStatus() {
        if (!FlightPhotoOptics.active() || !EoClientSession.observationFresh()) return "LAS --";
        if (FlightPhotoOptics.illuminating()) return "LAS ON";
        return EoClientSession.state().laserEnabled ? "LAS ARM" : "LAS OFF";
    }

    /** Boresight-relative azimuth and elevation. The mini display alone saturates at the gimbal limits. */
    private static void gimbal(GuiGraphics g, int x, int y, Vec3 nose, Vec3 look, int ink) {
        EoTgpHud.box(g, x, y - 14, x + 18, y, ink);
        if (nose == null || look == null || !(look.lengthSqr() > 1e-10)) return;
        double az = Math.atan2(nose.x * look.z - nose.z * look.x, nose.x * look.x + nose.z * look.z);
        double el = Math.atan2(nose.y, Math.hypot(nose.x, nose.z)) - Math.atan2(look.y, Math.hypot(look.x, look.z));
        if (!Double.isFinite(az) || !Double.isFinite(el)) return;
        int dx = (int) Math.round(6 * RackSeekerMath.clamp((float) Math.toDegrees(az)) / RackSeekerMath.LIMIT);
        int dy = (int) Math.round(4 * RackSeekerMath.clamp((float) Math.toDegrees(el)) / RackSeekerMath.LIMIT);
        EoTgpHud.dot(g, x + 9 + dx, y - 7 + dy);
    }

    /** Scanline runs for a one-pixel annulus. Cache once and draw all outlines before their white cores. */
    private static int[] ring(int radius) {
        int[] rows = new int[2 * radius + 1];
        for (int y = -radius; y <= radius; y++) {
            int outer = (int) Math.sqrt((radius + .5) * (radius + .5) - y * y);
            int inner = (int) Math.ceil(Math.sqrt(Math.max(0, (radius - .5) * (radius - .5) - y * y)));
            rows[radius + y] = inner << 8 | outer;
        }
        return rows;
    }

    private static void direction(GuiGraphics g, int w, int h, Vec3 direction, int[] rows, int ink) {
        if (!CraftFlightHud.projectDirection(direction, marker)) return;
        int x = (int) Math.round(marker.screenX(w)), y = (int) Math.round(marker.screenY(h));
        int r = rows.length / 2, margin = r + 1;
        if (!FlightPhotoTvLayout.clear(w, h, x - margin, y - margin, x + margin, y + margin)) return;
        for (int pad = 1; pad >= 0; pad--) {
            int color = pad == 1 ? EoTgpHud.SHADOW : ink;
            for (int i = 0; i < rows.length; i++) {
                int inner = rows[i] >> 8, outer = rows[i] & 255, line = y + i - r;
                if (inner <= pad) {
                    g.fill(x - outer - pad, line - pad, x + outer + pad + 1, line + pad + 1, color);
                } else {
                    g.fill(x - outer - pad, line - pad, x - inner + pad + 1, line + pad + 1, color);
                    g.fill(x + inner - pad, line - pad, x + outer + pad + 1, line + pad + 1, color);
                }
            }
        }
    }

    /** A suggested/remembered track is a gate, never a measured weapon aim point. */
    private static void gate(GuiGraphics g, int w, int h, Vec3 point, String code, double snap, int ink, int warm) {
        if (!CraftFlightHud.projectPoint(point, marker)) return;
        int x = (int) Math.round(marker.screenX(w)), y = (int) Math.round(marker.screenY(h));
        int r = confirmed(code) ? 17 : 17 + (int) Math.round(6 * (1 - Mth.clamp(snap, 0, 1)));
        if (FlightPhotoTvLayout.clear(w, h, x - r - 1, y - r - 1, x + r + 1, y + r + 1))
            EoTgpHud.brackets(g, x, y, r, 5, confirmed(code) ? ink : warm);
    }

    private static void sight(GuiGraphics g, int w, int h, int half, Vec3 aim, int warm) {
        if (!CraftFlightHud.projectPoint(aim, marker)) return;
        int x = (int) Math.round(marker.screenX(w)), y = (int) Math.round(marker.screenY(h));
        int dx = x - w / 2, dy = y - h / 2;
        int radius = Math.max(Math.abs(dx), Math.abs(dy));
        if (radius > half - 5) {
            // A short amber edge tick indicates direction without displacing the true sight onto the border.
            int u = w / 2 + dx * half / radius, v = h / 2 + dy * half / radius;
            if (Math.abs(dx) == radius) EoTgpHud.vLine(g, u, v - 2, v + 2, warm);
            else EoTgpHud.hLine(g, u - 2, u + 2, v, warm);
        }
        if (!FlightPhotoTvLayout.clear(w, h, x - 4, y - 4, x + 4, y + 4)) return;
        EoTgpHud.dot(g, x - 3, y);
        EoTgpHud.dot(g, x + 3, y);
        EoTgpHud.dot(g, x, y - 3);
        EoTgpHud.dot(g, x, y + 3);
        EoTgpHud.dot(g, x, y);
    }

    private static boolean confirmed(String code) {
        return "PT".equals(code) || "AREA".equals(code) || "TRK".equals(code);
    }

    private static String range(Minecraft mc, Vec3 point) {
        if (point == null) return "-- km";
        double d = point.distanceTo(mc.gameRenderer.getMainCamera().getPosition());
        if (!Double.isFinite(d)) return "-- km";
        if (d < 1000) return Long.toString(Math.round(d));
        long tenths = Math.round(d / 100);
        return tenths / 10 + "." + tenths % 10 + "km";
    }

    public static void background(GuiGraphics g, Minecraft mc, Vec3 point, String code) {
        if (code == null) return;
        int w = g.guiWidth(), h = g.guiHeight();
        int x = FlightPhotoTvLayout.labelX(w), y = FlightPhotoTvLayout.labelY(h);
        String status = (FlightPhotoOptics.integral() ? "EO " : "TGP ") + ("PT".equals(code) ? "TRK" : code)
                + (point == null ? "" : " · R " + range(mc, point));
        String keys = EoTgpHud.key(KeyBindings.HUD_EO)
                + ("SRCH".equals(code) ? " 重新搜索" : " 回看 · " + EoTgpHud.key(EoKeys.UNTRACK) + " 解除");
        int color = confirmed(code) ? EoTgpHud.SYM : EoTgpHud.CAUTION;
        g.drawManaged(() -> {
            EoTgpHud.text(g, mc.font, status, x, y, color);
            if (FlightPhotoTvLayout.clear(w, h, x - 1, y + 10, x + mc.font.width(keys), y + 21))
                EoTgpHud.text(g, mc.font, keys, x, y + 11, EoTgpHud.SYM);
            if (!CraftFlightHud.projectPoint(point, marker)) return;
            int u = (int) Math.round(marker.screenX(w)), v = (int) Math.round(marker.screenY(h));
            if (!FlightPhotoTvLayout.clear(w, h, u - 8, v - 8, u + 8, v + 8)) return;
            if (FlightPhotoOptics.turretLocked()) {
                EoTgpHud.brackets(g, u, v, 8, 4, color);
                return;
            }
            g.pose().pushPose();
            g.pose().translate(u, v, 0);
            g.pose().mulPose(Axis.ZP.rotationDegrees(45));
            EoTgpHud.box(g, -4, -4, 4, 4, color);
            g.pose().popPose();
        });
    }

    /** Legacy square view for the client-side style switch. */
    public static void draw(GuiGraphics g, Font font, int left, int top, int side,
                            double zoom, int ink, int accent) {
        int half = side / 2, right = left + side, bottom = top + side;
        int len = Math.max(9, side / 16);
        EoTgpHud.brackets(g, left + half, top + half, half, len, ink);
        g.fill(left, top, left + len + 1, top + 1, accent);
        g.fill(left, top, left + 1, top + len + 1, accent);

        String zoomText = magnification(zoom);
        int y = Math.max(1, top - 12);
        EoTgpHud.text(g, font, FlightPhotoView.mountLabel(), left, y, ink);
        EoTgpHud.text(g, font, zoomText, right - font.width(zoomText), y, accent);
        int mark = (int)Math.round(4 * Math.log(zoom) / Math.log(2));
        for (int i=0; i<=8; i++) {
            int x = left + i * 5;
            EoTgpHud.vLine(g, x, bottom + 4, bottom + (i % 4 == 0 ? 9 : 6), i <= mark ? accent : ink);
        }
        String back = EoTgpHud.key(KeyBindings.HUD_EO) + "  /  BACK";
        int labelWidth = font.width(back);
        if (side >= 55 + labelWidth && bottom + 14 < g.guiHeight())
            EoTgpHud.text(g, font, back, right - labelWidth, bottom + 4, ink);
    }
}
