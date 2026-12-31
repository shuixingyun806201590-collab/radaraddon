package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignKind;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.yourname.radaraddon.campaign.client.ThreatIcons.ease;
import static com.yourname.radaraddon.campaign.client.ThreatIcons.seg;

/**
 * Campaign kill notice. The
 * unit's silhouette dies its own way ({@link KillFx}), "摧毁敌方单位" / "协助摧毁" wipes in, then the unit name and the
 * player's reward share count up. Newest on top, older ones shrink and slide down, at most 4. Kills within 8 s stack
 * a 双杀/三杀 badge; assists never count toward a streak.
 */
public final class CampaignKillHud {
    private static final long FADE_MS = 450, STREAK_MS = 8000;
    private static final int MAX = 4;
    /** White scheme (preview "白金"): title white, art warm white, names grey, reward gold. */
    private static final int TITLE = 0xFFFFFF, INK = 0xF2EEE6, FLAME = 0xFFFFFF, SUB = 0xC4CAD1, ASSIST = 0xC4CAD1, REWARD = 0xFFD25C;
    private static final int WARNING = 0xD98A2B;
    private static final float ICON_W = 24f, UNIT = ICON_W / 48f, ICON_H = 30 * UNIT, TX = 29f, ROW = 24f, ROW_SMALL = 19f;
    private static final float TITLE_SCALE = .95f, TITLE_ASSIST = .88f, SMALL = .72f, BADGE = .68f;
    private static final String[] STREAK = {"", "", "双杀", "三杀", "四杀"};
    private static final List<CampaignKillEntry> ENTRIES = new ArrayList<>();
    private static final List<CampaignKillEntry> WARNINGS = new ArrayList<>(2);
    private static final Random RNG = new Random();
    private static long lastKill = Long.MIN_VALUE / 2, lastFrame;
    private static int streak;

    private CampaignKillHud() {}

    public static void accept(int kindOrdinal, int visual, boolean assist, int money, int rp) {
        long now = Util.getMillis();
        CampaignKind[] kinds = CampaignKind.values();
        int v = visual >= 0 && visual < KillFx.COUNT ? visual : KillFx.GROUND;
        String name = com.yourname.radaraddon.campaign.CampaignTargetNotice.label(kindOrdinal);
        if (name == null) name = kindOrdinal >= 0 && kindOrdinal < kinds.length ? label(kinds[kindOrdinal], v) : label(v);
        if (!assist) { streak = now - lastKill <= STREAK_MS ? streak + 1 : 1; lastKill = now; }
        push(new CampaignKillEntry(v, assist, name, money, rp, assist ? 0 : streak, now, RNG.nextBoolean() ? 1 : -1, RNG.nextDouble() * 6.28));
    }

    public static void friendly(String unitName) {
        if (WARNINGS.size() == 2) WARNINGS.remove(1);
        WARNINGS.add(0, new CampaignKillEntry(unitName.isBlank() ? "友方单位" : unitName, Util.getMillis()));
    }

    private static void push(CampaignKillEntry entry) {
        ENTRIES.add(0, entry);
        if (ENTRIES.size() > MAX) ENTRIES.remove(MAX);
    }

    static String label(CampaignKind k, int visual) {
        return switch (k) {
            case FIGHTER -> "敌方战斗机";
            case BOMBER -> "敌方轰炸机";
            case HELI -> "敌方武装直升机";
            case SHIP -> visual == KillFx.BATTLESHIP ? "敌方战列舰" : "敌方舰船";
            case RADAR -> "敌方雷达站";
            case PAC2, PAC3 -> "敌方远程防空阵地";
            case COMMAND -> "敌方指挥所";
            case SUPPLY -> "敌方补给站";
            case ASM -> "敌方岸舰导弹车";
            case ENGINEER -> "敌方工程车";
            case CIWS -> "敌方近防炮";
            case TOR -> "敌方近程防空车";
            case GEPARD -> "敌方自行高炮";
            case ARMOR, T72 -> "敌方装甲车辆";
            case SMERCH -> "敌方远程火箭炮";
            case TRUCK -> "敌方卡车";
        };
    }

    /** Name by animation class, for AI kills outside the campaign. */
    static String label(int visual) {
        return switch (visual) {
            case KillFx.JET -> "敌方战斗机";
            case KillFx.BOMBER -> "敌方轰炸机";
            case KillFx.HELI -> "敌方直升机";
            case KillFx.SHIP -> "敌方舰船";
            case KillFx.BATTLESHIP -> "敌方战列舰";
            case KillFx.TANK -> "敌方坦克";
            default -> "敌方地面单位";
        };
    }

    public static void clear() { ENTRIES.clear(); WARNINGS.clear(); streak = 0; lastKill = Long.MIN_VALUE / 2; }

    /** Set when the overlay layer drew this frame; full-screen views (EO pod, periscope, ...) cancel every overlay. */
    private static boolean overlayDrew;

    /** Overlay layer (campaign_kill). */
    public static void render(GuiGraphics g, int width, int height) {
        overlayDrew = true;
        draw(g, width, height);
    }

    /**
     * After the whole GUI (CampaignKillHudLate): a view that cancelled the overlay layer, such as the EO pod, still shows
     * the notice, drawn over that view's own HUD (user 10-22: "击杀提示好像在光电吊舱看不见").
     */
    static void late(GuiGraphics g, int width, int height) {
        if (!overlayDrew) draw(g, width, height);
        overlayDrew = false;
    }

    private static void draw(GuiGraphics g, int width, int height) {
        if (ENTRIES.isEmpty() && WARNINGS.isEmpty()) { lastFrame = 0; return; }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        long now = Util.getMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        ENTRIES.removeIf(e -> now >= e.end);
        WARNINGS.removeIf(e -> now >= e.end);
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale()), y = Math.max(height * .12f, CampaignFrontHud.bottom + 8), k = Math.min(1, dt * 12);   // top of the screen, below the stronghold panel
        for (int i = 0; i < ENTRIES.size(); i++) {   // newest at the anchor, older ones shrink and slide down
            CampaignKillEntry e = ENTRIES.get(i);
            float sc = i == 0 ? 1 : .75f;
            if (Float.isNaN(e.y)) { e.y = y; e.sc = sc; }
            e.y += (y - e.y) * k; e.sc += (sc - e.sc) * k;
            y += i == 0 ? ROW : ROW_SMALL;
        }
        for (int i = ENTRIES.size() - 1; i >= 0; i--) draw(g, mc.font, ENTRIES.get(i), now, width / 2f, minPx);
        // Keep warnings below the reticle even when the upper notice stack is full.
        float top = Math.max(height * .5f + 16, Math.min(height * .66f, height - 96));
        for (int i = 0; i < WARNINGS.size(); i++) {
            CampaignKillEntry e = WARNINGS.get(i);
            e.y = top + i * ROW;
            warning(g, mc.font, e, now, width / 2f, minPx);
        }
    }

    private static double popScale(double p) { return p < .55 ? .6 + .48 * p / .55 : 1.08 - .08 * (p - .55) / .45; }
    private static double popAlpha(double p) { return p < .55 ? p / .55 : p < .75 ? 1 - .45 * (p - .55) / .2 : .55 + .45 * (p - .75) / .25; }
    private static String reward(CampaignKillEntry e, double r) { return "+" + Math.round(e.money * r) + " 券  +" + Math.round(e.rp * r) + " 研发点"; }
    /** AI kills outside the campaign pay nothing here: no reward line. */
    private static boolean hasReward(CampaignKillEntry e) { return e.money > 0 || e.rp > 0; }
    private static String badge(int n) { return n < STREAK.length ? STREAK[n] : n + " 连杀"; }

    private static void draw(GuiGraphics g, Font font, CampaignKillEntry e, long now, float cx, float minPx) {
        double t = (now - e.start) / 1000.0, life = (e.end - e.start) / 1000.0;
        double in = seg(t, 0, .22), out = seg(t, life - FADE_MS / 1000.0, life);
        float alpha = (float) (popAlpha(in) * (1 - out));
        if (alpha <= .02f) return;
        float ts = e.assist ? TITLE_ASSIST : TITLE_SCALE, th = font.lineHeight * ts;
        float tw = font.width(e.title) * ts, nw = font.width(e.name) * SMALL, rw = hasReward(e) ? font.width(reward(e, 1)) * SMALL + 6 : 0;
        String label = e.streak > 1 ? badge(e.streak) : "";
        float bw = label.isEmpty() ? 0 : font.width(label) * BADGE + 6;
        float gw = TX + Math.max(tw + (bw > 0 ? bw + 5 : 0), nw + rw);
        float ox = cx - gw * e.sc / 2, oy = e.y - (float) (out * 4);
        int ink = e.assist ? ASSIST : INK;
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0);
        g.pose().scale(e.sc, e.sc, 1);
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx / Math.max(.1f, e.sc));
        c.begin();
        c.push(); c.alpha = alpha;
        c.translate(ICON_W / 2, ICON_H / 2); c.scale(popScale(in)); c.translate(-ICON_W / 2, -ICON_H / 2); c.scale(UNIT);
        KillFx.icon(c, e, t, ink, FLAME);
        c.pop();
        c.end();
        texts(g, font, c, e, t - (e.hitT - KillFx.DEFAULT_HIT), alpha, ink, ts, th, tw, nw, bw, gw, label, ox, oy);
        g.pose().popPose();
    }

    /** Show the warning immediately, without a destruction animation or reward counter. */
    private static void warning(GuiGraphics g, Font font, CampaignKillEntry e, long now, float cx, float minPx) {
        float alpha = Math.min(1f, (e.end - now) / (float) FADE_MS);
        float width = TX + Math.max(font.width(e.title) * TITLE_SCALE, font.width(e.name) * SMALL);
        float scale = Math.min(e.sc, (cx * 2 - 8) / width);
        g.pose().pushPose();
        g.pose().translate(cx - width * scale / 2, e.y, 0);
        g.pose().scale(scale, scale, 1);
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx / scale);
        c.begin();
        c.alpha = alpha;
        c.stroke(new double[]{12, 1, 22, 18, 2, 18}, true, 1.25, WARNING, 1f);
        c.line(12, 6, 12, 12, 1.6, WARNING, 1f);
        c.line(12, 14, 12, 15.5, 1.6, WARNING, 1f);
        c.end();
        text(g, font, e.title, TX, 0, TITLE_SCALE, WARNING, alpha);
        text(g, font, e.name, TX, 12, SMALL, WARNING, alpha);
        g.pose().popPose();
    }

    /** t is shifted so the title always follows the hit. */
    private static void texts(GuiGraphics g, Font font, ThreatCanvas c, CampaignKillEntry e, double t, float alpha, int ink,
                              float ts, float th, float tw, float nw, float bw, float gw, String label, float ox, float oy) {
        int titleCol = e.assist ? ASSIST : TITLE;
        double w = seg(t, .42, .78), we = ease(w);
        float ta = alpha * (float) popAlpha(seg(t, .42, .6)), sc = e.sc;
        // title wipes in left to right behind a bright edge (scissor is in GUI space, outside the pose)
        if (w > 0) {
            g.enableScissor((int) Math.floor(ox + (TX - 2) * sc), (int) Math.floor(oy - 3 * sc), (int) Math.ceil(ox + (TX + 1 + tw * we) * sc), (int) Math.ceil(oy + (th + 6) * sc));
            text(g, font, e.title, TX, 0, ts, titleCol, ta);
            g.disableScissor();
        }
        double u = ease(seg(t, .6, .95)), bp = seg(t, .85, 1.05);
        boolean edge = w > 0 && w < 1, badge = bw > 0 && bp > 0;
        if (edge || u > 0 || badge) {
            c.begin();
            c.push(); c.alpha = alpha;
            if (edge) c.line(TX + tw * we, -1, TX + tw * we, th + 1, .8, FLAME, 1f);
            if (u > 0) {
                c.fill(new double[]{TX, th + 2.2, TX + (gw - TX) * u, th + 2.2, TX + (gw - TX) * u, th + 2.7, TX, th + 2.7}, ink, .55f);
                c.fill(new double[]{TX, th + 1.4, TX + 3 * u, th + 1.4, TX + 3 * u, th + 2.7, TX, th + 2.7}, ink, .55f);
            }
            c.pop();
            if (badge) {
                double ps = popScale(bp), bx = TX + tw + 5, by = 1.2, bh = th - 1.8, bcx = bx + bw / 2, bcy = by + bh / 2;
                double[] r = {bx, by, bx + bw, by, bx + bw, by + bh, bx, by + bh};
                c.push(); c.alpha = alpha * (float) popAlpha(bp);
                c.translate(bcx, bcy); c.scale(ps); c.translate(-bcx, -bcy);
                c.fill(r, ink, .22f); c.stroke(r, true, .6, ink, 1f);
                c.pop();
            }
            c.end();
            if (badge) {
                double ps = popScale(bp);
                float bx = TX + tw + 5, by = 1.2f, bh = th - 1.8f;
                g.pose().pushPose();
                g.pose().translate(bx + bw / 2, by + bh / 2, 0); g.pose().scale((float) ps, (float) ps, 1); g.pose().translate(-(bx + bw / 2), -(by + bh / 2), 0);
                text(g, font, label, bx + 3, by + (bh - font.lineHeight * BADGE) / 2 + .4f, BADGE, FLAME, alpha * (float) popAlpha(bp));
                g.pose().popPose();
            }
        }
        // unit name, then the reward counting up and flaring once when it lands
        double a2 = seg(t, .75, .95);
        if (a2 <= 0) return;
        float x = TX - 4 * (float) (1 - ease(a2)), y = th + 4.6f;
        text(g, font, e.name, x, y, SMALL, SUB, alpha * (float) a2);
        double r = ease(seg(t, .95, 1.5));
        if (r > 0 && hasReward(e)) {
            double glow = t > 1.5 ? 1 - seg(t, 1.5, 1.95) : 0;
            text(g, font, reward(e, r), x + nw + 6, y, SMALL, mix(REWARD, 0xFFFFFF, glow), alpha * (float) seg(t, .95, 1.1));
        }
    }

    private static int mix(int a, int b, double k) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * k);
        int gg = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * k);
        int bb = (int) ((a & 255) + ((b & 255) - (a & 255)) * k);
        return (r << 16) | (gg << 8) | bb;
    }

    private static void text(GuiGraphics g, Font font, String s, float x, float y, float scale, int rgb, float al) {
        int a = (int) (Math.min(1, al) * 255);
        if (a < 8) return;   // the font turns alpha < 4 opaque
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, s, 0, 0, (a << 24) | rgb, true);
        g.pose().popPose();
    }
}
