package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.CrewGunOptics;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import com.yourname.radaraddon.crew.CrewLaseResultPacket;
import com.yourname.radaraddon.crew.CrewLaser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * SCOPE-M1 (card 1.3 / 3.4, M1b): the M1 gunner's primary sight drawn by {@link CrewGunHud} when the crew sight is an M1 sight -
 * a round field (black outside, a darkening rim), the reticle ({@link CrewM1Reticle}; white by day, light green in thermal),
 * the wide thermal view's corner brackets, the barrel mark for {@link #BARREL_TICKS} after a lase (card 7 Q8), and under the
 * field the green seven-segment range ({@link CrewSevenSeg}) with the ready square (top left), the multiple-return bar (above),
 * {@code F} (right; thermal cooling / a failed lase) and the breech round's letter (left, S / H, card 7 Q5). An INVALID lase
 * blinks {@code 0000} for {@link #INVALID_TICKS} then shows the stored range again; FAR blinks the reading (not used). The P3
 * text lines go small to the bottom right, outside the field. Client only. Top-level.
 */
public final class CrewM1Hud {
    private CrewM1Hud() {}

    static final int BLACK = 0xFF000000, SEG = 0xFF7CFF3A, SEG_OFF = 0xFF0F2A08, DAY = 0xFFF2F2F2, TIS = 0xFFB6FF9A, BARREL = 0xFF7CFF3A,
            DIM_TEXT = 0xFFB0B0B0;
    static final long INVALID_TICKS = 40, BARREL_TICKS = 40;
    /** Thermal cooling after the channel first opens in a sight (card 7 Q7, client only). */
    public static final long COOL_TICKS = 60;            // read by client.LaserPodFlirEffects (bench compile 11-18)

    static void render(GuiGraphics g, Minecraft mc, CrewGunStatusPacket s, CrewGunOptics o, float pt) {
        int w = g.guiWidth(), h = g.guiHeight();
        boolean thermal = CrewGunView.m1Thermal();
        // review 8.8 M1: one batch for the field's hundreds of row fills (GuiGraphics.fill flushes each one when unmanaged)
        g.drawManaged(() -> {
            sight(g, thermal, thermal && CrewGunView.m1Wide(), CrewGunView.fovDeg());
            if (thermal && CrewGunView.m1ThermalAge() < COOL_TICKS) cooling(g, mc);
        });
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        if (now - CrewGunView.m1LaseAt() <= BARREL_TICKS && CrewGunView.m1Lase() != null && CrewGunView.m1Lase().fresh) barrel(g, mc, pt, w, h);
        readout(g, mc, s, now, thermal);
        info(g, mc, s, w, h);
    }

    /** The field, its rim, the reticle and (wide thermal) the narrow field's corners - shared with the lone modern scope. */
    public static void sight(GuiGraphics g, boolean thermal, boolean corners, double fovDeg) {
        int w = g.guiWidth(), h = g.guiHeight();
        surround(g, w, h);
        int col = thermal ? TIS : DAY;
        for (int[] r : CrewM1Reticle.lines(w, h)) g.fill(r[0], r[1], r[2], r[3], col);
        if (corners) {
            double narrow = Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(fovDeg) / 2) * CrewGunOptics.M1_WIDE / CrewGunOptics.M1_NARROW));
            for (int[] r : CrewM1Reticle.corners(w, h, fovDeg, narrow)) g.fill(r[0], r[1], r[2], r[3], col);
        }
    }

    /** Black outside the round field, a darkening rim inside its edge (row by row: one fill per side per row). */
    static void surround(GuiGraphics g, int w, int h) {
        int cx = w / 2;
        double r = CrewM1Reticle.diameter(h) / 2.0, rim = r * 0.06;
        for (int y = 0; y < h; y++) {
            int c = CrewM1Reticle.halfChord(w, h, y);
            if (c <= 0) {
                g.fill(0, y, w, y + 1, BLACK);
                continue;
            }
            g.fill(0, y, Math.max(0, cx - c), y + 1, BLACK);
            g.fill(Math.min(w, cx + c), y, w, y + 1, BLACK);
            for (int band = 0; band < 4; band++) {                       // the rim: 4 bands, darker towards the edge
                double inner = r - rim * (band + 1) / 4.0;
                double dy = y + 0.5 - h / 2.0;
                if (dy * dy >= inner * inner) continue;
                int ic = (int) Math.floor(Math.sqrt(inner * inner - dy * dy));
                int a = 0x30 + band * 0x18;
                int argb = (a << 24);
                g.fill(cx - c, y, cx - ic, y + 1, argb);
                g.fill(cx + ic, y, cx + c, y + 1, argb);
            }
        }
    }

    /** Card 7 Q7: the thermal channel is cooling - a grey-green speckled field (the thermal pass starts after it). */
    static void cooling(GuiGraphics g, Minecraft mc) {
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2;
        long seed = mc.level == null ? 0 : mc.level.getGameTime() * 31L;
        for (int y = 0; y < h; y++) {
            int c = CrewM1Reticle.halfChord(w, h, y);
            if (c <= 0) continue;
            g.fill(cx - c, y, cx + c, y + 1, 0xE0243A22);
            long r = (y * 0x9E3779B97F4A7C15L) ^ seed;
            for (int k = 0; k < 3; k++) {                                  // a few speckles per row
                r = r * 6364136223846793005L + 1442695040888963407L;
                int x = cx - c + (int) Math.floorMod(r >>> 33, (long) Math.max(1, 2 * c));
                g.fill(x, y, x + 1, y + 1, 0xFF5E8A58);
            }
        }
    }

    /** The crew sight's seven-segment range and its symbols under the field. */
    static void readout(GuiGraphics g, Minecraft mc, CrewGunStatusPacket s, long now, boolean thermal) {
        CrewLaseResultPacket lr = CrewGunView.m1Lase();
        long age = now - CrewGunView.m1LaseAt();
        boolean blinkOn = (now / 5) % 2 == 0;                                    // 2 Hz
        int value = lr == null ? CrewLaser.BATTLESIGHT : CrewLaser.displayRange(lr.status, lr.range, lr.stored, lr.fresh, age, INVALID_TICKS);
        boolean show = lr == null || !(lr.fresh && lr.status != CrewLaser.OK && age <= INVALID_TICKS) || blinkOn;
        boolean ready = (s.flags & CrewGunStatusPacket.F_LAID) != 0 && (s.flags & CrewGunStatusPacket.F_LOADED) != 0;
        boolean multi = lr != null && lr.fresh && lr.multi && age <= 200;
        boolean cooling = thermal && CrewGunView.m1ThermalAge() < COOL_TICKS;
        boolean fault = cooling || (lr != null && lr.fresh && lr.status != CrewLaser.OK && age <= INVALID_TICKS);
        String letter = (s.flags & CrewGunStatusPacket.F_SHOT_KNOWN) == 0 ? null : (s.flags & CrewGunStatusPacket.F_SHOT_HE) != 0 ? "H" : "S";
        g.drawManaged(() -> digits(g, mc, value, show, ready, multi, fault && (!cooling || blinkOn), letter));
    }

    /**
     * The seven-segment readout under the field - shared with the lone modern scope: {@code value} (0000-9999), lit or blank
     * ({@code show}), the ready square, the multiple-return bar, {@code F} and the round's letter (null = none).
     */
    public static void digits(GuiGraphics g, Minecraft mc, int value, boolean show, boolean ready, boolean multi, boolean fault, String letter) {
        int w = g.guiWidth(), h = g.guiHeight();
        int dh = Math.max(7, (int) Math.round(h * 0.045));
        int adv = CrewSevenSeg.advance(dh), total = adv * CrewSevenSeg.DIGITS_SHOWN - (adv - Math.max(3, dh / 2));
        int x0 = w / 2 - total / 2, y0 = h - dh - Math.max(3, dh / 3);
        g.fill(x0 - dh, y0 - dh / 2, x0 + total + dh, y0 + dh + dh / 3, BLACK);
        int[] m = CrewSevenSeg.masks(value);
        for (int i = 0; i < m.length; i++) {
            int x = x0 + i * adv;
            for (int[] b : CrewSevenSeg.bars(0x7F, x, y0, dh)) g.fill(b[0], b[1], b[2], b[3], SEG_OFF);   // unlit segments
            if (show) for (int[] b : CrewSevenSeg.bars(m[i], x, y0, dh)) g.fill(b[0], b[1], b[2], b[3], SEG);
        }
        int sq = Math.max(2, dh / 4);
        if (ready) g.fill(x0 - sq - 2, y0 - sq - 1, x0 - 2, y0 - 1, SEG);                  // ready to fire
        if (multi) g.fill(x0, y0 - Math.max(2, dh / 6) - 2, x0 + total, y0 - 2, SEG);      // multiple return
        Font f = mc.font;
        if (fault) g.drawString(f, "F", x0 + total + 3, y0 + dh / 2 - 4, SEG, false);
        if (letter != null) g.drawString(f, letter, x0 - f.width(letter) - sq - 5, y0 + dh / 2 - 4, SEG, false);
    }

    /** P3's lines, small, bottom right outside the field: rounds aboard, loading, why it would not fire. */
    static void info(GuiGraphics g, Minecraft mc, CrewGunStatusPacket s, int w, int h) {
        Font f = mc.font;
        String kind = (s.flags & CrewGunStatusPacket.F_HE) != 0 ? "HE" : "AP";
        Component[] lines = {
                Component.translatable("crew.radaraddon.gun_hud_rounds", kind, s.ap, s.he, s.carts),
                Component.translatable((s.flags & CrewGunStatusPacket.F_LOADED) != 0 ? "crew.radaraddon.gun_hud_loaded" : "crew.radaraddon.gun_hud_loading"),
                CrewGunView.manual() ? Component.translatable("crew.radaraddon.scope_hud_manual", String.format(java.util.Locale.ROOT, "%.2f", CrewGunView.sensitivity()))
                        : Component.translatable("crew.radaraddon.scope_hud_mouse"),
                s.state == CrewGunRules.IDLE || s.reason != CrewGunRules.R_NONE ? Component.translatable("crew.radaraddon.gun_why." + s.reason) : null};
        corner(g, f, lines);
    }

    /**
     * Container run 11-18: full-size lines at the bottom right crossed the field and the readout - drawn small (0.6) in the
     * top-left black margin instead, outside the round field. Shared with the lone scope's key hint.
     */
    public static void corner(GuiGraphics g, Font f, Component... lines) {
        g.pose().pushPose();
        g.pose().translate(4, 4, 0);
        g.pose().scale(0.6f, 0.6f, 1f);
        int y = 0;
        for (Component c : lines) {
            if (c == null) continue;
            g.drawString(f, c, 0, y, DIM_TEXT, false);
            y += 10;
        }
        g.pose().popPose();
    }

    /** Card 7 Q8: where the barrel points (the fire control laid it off the line of sight), for a moment after a lase. */
    static void barrel(GuiGraphics g, Minecraft mc, float pt, int w, int h) {
        Vec3 b = CrewGunView.barrelWorld(mc, pt), f = CrewGunView.lookWorld(mc, pt);
        if (b == null || f == null) return;
        double[] cam = CrewGunRules.worldAngles(new double[]{f.x, f.y, f.z});
        double[] r = cam == null ? null : CrewGunRules.dir(cam[0] + 90, 0);
        if (r == null) return;
        Vec3 right = new Vec3(r[0], r[1], r[2]), up = right.cross(f);
        double depth = b.dot(f);
        if (!(depth > 1e-3)) return;
        double k = (h / 2.0) / Math.tan(Math.toRadians(CrewGunView.fovDeg()) / 2.0);
        int x = (int) Math.round(w / 2.0 + b.dot(right) / depth * k), y = (int) Math.round(h / 2.0 - b.dot(up) / depth * k);
        if (x < 2 || y < 2 || x > w - 3 || y > h - 3) return;
        g.fill(x - 1, y - 1, x + 2, y + 2, BARREL);
    }
}
