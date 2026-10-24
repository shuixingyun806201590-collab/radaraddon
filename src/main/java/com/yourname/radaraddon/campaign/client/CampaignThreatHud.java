package com.yourname.radaraddon.campaign.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/**
 * Node threat warnings, middle-right of the HUD (style A, approved demo): orange recognition silhouette that
 * animates for 3 s, collapses with a burst ring into an orange triangle with "!" for 5 s; the code (PAC, RDR,
 * FTR, BMR, NAV) stays underneath. DET (red, always on top) means a campaign radar is really tracking you.
 */
public final class CampaignThreatHud {
    static final long IDENTIFY_MS = 3000, ARMED_MS = 5000, FADE_MS = 450;
    private static final String[] CODES = {"DET", "PAC", "RDR", "FTR", "BMR", "NAV", "ASM", "LCK", "HEL"};
    private static final int WARN = 0xFF8A1F, WARN_HOT = 0xFFB15C, DET = 0xFF2E2E, DET_HOT = 0xFF6A5C;
    private static final float ICON_W = 26, ICON_H = 17, UNIT = ICON_W / 48f, GAP = 5, ITEM_H = 29;
    private static final List<CampaignThreatAlert> ALERTS = new ArrayList<>();

    private CampaignThreatHud() {}

    /** Packet bits: zone codes are entry events; DET is a refresh while tracked. */
    public static void accept(int mask) {
        long now = Util.getMillis();
        for (int code = 0; code < CODES.length; code++) if ((mask & (1 << code)) != 0) show(code, now);
    }

    static void show(int code, long now) {
        for (CampaignThreatAlert a : ALERTS) {
            if (a.code != code) continue;
            if (!a.leaving(now)) {
                if (now >= a.armMs) a.endMs = Math.max(a.endMs, now + ARMED_MS);   // same threat again: restart its 5 s
                return;
            }
            ALERTS.remove(a);
            break;
        }
        CampaignThreatAlert fresh = new CampaignThreatAlert(code, now);
        // A new enemy-unit warning gets its dispatch voice line (ContestVoice spaces repeats of one kind 45 s apart).
        if (code == 3) ContestVoice.say(ContestVoice.AIR); else if (code == 4) ContestVoice.say(ContestVoice.TACTICAL);
        else if (code == 5) ContestVoice.say(ContestVoice.NAVAL); else if (code == 8) ContestVoice.say(ContestVoice.HELI);
        if (code == 0 || code == 7) ALERTS.add(0, fresh); else ALERTS.add(fresh);   // DET and LCK on top
    }

    public static void clear() { ALERTS.clear(); }

    public static void render(GuiGraphics g, int width, int height) {
        if (ALERTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        long now = Util.getMillis();
        ALERTS.removeIf(a -> now >= a.endMs);
        if (ALERTS.isEmpty()) return;
        float total = ALERTS.size() * ITEM_H + (ALERTS.size() - 1) * GAP;
        float cx = width - width * .06f - ICON_W / 2, y = height / 2f - total / 2;
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale());
        for (CampaignThreatAlert a : ALERTS) {
            drawAlert(g, mc.font, a, now, cx, y, minPx);
            y += ITEM_H + GAP;
        }
    }

    private static void drawAlert(GuiGraphics g, Font font, CampaignThreatAlert a, long now, float cx, float top, float minPx) {
        boolean det = a.code == 0 || a.code == 7;   // DET and LCK are red
        int base = det ? DET : WARN, hot = det ? DET_HOT : WARN_HOT;
        double t = (now - a.startMs) / 1000.0, armT = (now - a.armMs) / 1000.0;
        // whole-alert pop-in and fade-out
        double in = ThreatIcons.seg(t, 0, .22), pop = in < .55 ? .6 + .48 * in / .55 : 1.08 - .08 * (in - .55) / .45;
        float alpha = (float) (in < .55 ? in / .55 : in < .75 ? 1 - .45 * (in - .55) / .2 : .55 + .45 * (in - .75) / .25);
        double out = now >= a.endMs - FADE_MS ? (now - (a.endMs - FADE_MS)) / (double) FADE_MS : 0;
        alpha *= (float) (1 - out);
        if (alpha <= .02f) return;
        float ix = cx - ICON_W / 2 + (float) (out * 4), iy = top;
        float icx = ix + ICON_W / 2, icy = iy + ICON_H / 2;

        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.ink = hot;
        // phase 1: identify (brackets + scan, then the art revealed top-down; collapses at 3 s)
        if (t < IDENTIFY_MS / 1000.0 + .32) {
            double k = armT > 0 ? ThreatIcons.seg(armT, 0, .32) : 0;
            c.begin();
            c.push(); c.alpha = alpha * (float) (1 - k);
            c.translate(icx, icy); c.scale(pop * (1 - .82 * k)); c.translate(-icx, -icy);
            c.translate(ix, iy); c.scale(UNIT);
            ThreatIcons.frame(c, Math.min(t, 3));
            c.end();
            int reveal = (int) Math.ceil(ICON_H * Math.floor(ThreatIcons.seg(t, .2, 1.2) * 20) / 20.0) + (k > 0 ? 40 : 0);
            if (reveal > 0) {
                g.enableScissor((int) Math.floor(ix - 8), (int) Math.floor(iy - 8), (int) Math.ceil(ix + ICON_W + 8), (int) Math.floor(iy) + reveal + (reveal >= ICON_H ? 8 : 0));
                c.begin();
                ThreatIcons.draw(c, a.code, Math.min(t, 3));
                c.end();
                g.disableScissor();
            }
            c.pop();
        }
        // burst ring and triangle
        if (armT > 0) {
            c.begin();
            double b = ThreatIcons.seg(armT, .18, .73);
            if (b > 0 && b < 1) { c.push(); c.alpha = alpha; c.ring(icx, icy, 7 * (.2 + 1.7 * b), .6, (float) (1 - b)); c.pop(); }
            double p = ThreatIcons.seg(armT, 0, .3), ps = p < .55 ? .6 + .48 * p / .55 : 1.08 - .08 * (p - .55) / .45;
            float ta = (float) (p < .55 ? p / .55 : p < .75 ? 1 - .45 * (p - .55) / .2 : .55 + .45 * (p - .75) / .25);
            double beat = armT > .3 ? (armT - .3) % 1.0 : 0;
            if (det && armT > .3) ta *= (float) (.775 + .225 * Math.cos(2 * Math.PI * beat));
            c.push(); c.alpha = alpha * ta;
            c.translate(icx, icy); c.scale(ps); c.translate(-icx, -icy);
            c.translate(ix, iy); c.scale(UNIT);
            c.ink = base;
            double[] tri = {24, 2, 39, 28, 9, 28};
            c.fill(tri, base, .14f);
            c.stroke(tri, true, 2.2, base, 1f);
            c.ink = hot;
            double th = armT > .3 ? 1 + .07 * (1 - Math.cos(2 * Math.PI * beat)) : 1;
            c.push(); c.translate(24, 17.6); c.scale(th); c.translate(-24, -17.6);
            c.fill(new double[]{22.4, 10, 25.6, 10, 25.6, 20, 22.4, 20}, hot, 1f);
            c.fill(new double[]{22.4, 22, 25.6, 22, 25.6, 25.2, 22.4, 25.2}, hot, 1f);
            c.pop();
            c.pop();
            c.end();
        }
        // identify progress bar (fades with the collapse)
        double barA = alpha * (armT > 0 ? 1 - ThreatIcons.seg(armT, 0, .3) : 1);
        float barY = iy + ICON_H + 2, barX = cx - 11;
        if (barA > .02) {
            int ab = (int) (barA * 255) << 24;
            g.fill((int) barX, (int) barY, (int) (barX + 22), (int) barY + 1, ((int) (barA * 56) << 24) | hot);
            int fillW = (int) Math.round(22 * ThreatIcons.seg(t, .1, 2.9));
            if (fillW > 0) g.fill((int) barX, (int) barY, (int) barX + fillW, (int) barY + 1, ab | hot);
        }
        // code text
        int ta = (int) (alpha * 255);
        if (ta >= 8) {
            String code = CODES[a.code];
            g.pose().pushPose();
            g.pose().translate(cx + (float) (out * 4), barY + 3, 0);
            g.pose().scale(.8f, .8f, 1);
            g.drawString(font, code, -font.width(code) / 2, 0, (ta << 24) | hot, true);
            g.pose().popPose();
        }
    }
}
