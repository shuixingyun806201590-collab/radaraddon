package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * PL-016 S2 HUD (preview signed off 11-06, docs/ai/previews/pl016-city-siege-hud.html; user: "敌方就红色 玩家就蓝色"): the town's
 * name, a row of sector tokens (ring = progress, blue players / red enemy, the player's sector marked), the summary line; while the
 * player stands in a sector, the capture panel (state words, a bar centred on neutral, heads on each side, a warning); a banner
 * when a sector changes hands. Only red and blue as state colours. Client only; top-level (render path).
 */
public final class SiegeHud {
    static final int OURS = 0xFF62B6FF, FOE = 0xFFFF5A4A, TEXT = 0xFFE9E4DC, MUTED = 0xFF98A0AA, INK = 0x9E0A0C0F;
    static final String[] GLYPH = {"场", "机", "站", "港", ""};
    static final String[] NAME = {"广场", "机场", "火车站", "港口", "居民区"};
    static final int TOKEN = 18, GAP = 5;

    private SiegeHud() {}

    static String sectorName(CompoundTag r) {
        int k = r.getByte("kind");
        String letter = r.getString("letter");
        return k >= 0 && k < NAME.length ? NAME[k] + (letter.isEmpty() ? "" : " " + letter) : "区块";
    }

    static int sideColor(double v) {
        return v < 0 ? FOE : OURS;
    }

    public static void render(GuiGraphics g, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        CompoundTag t = SiegeClient.siege;
        if (t == null || mc.options.hideGui || mc.player == null) return;
        Font font = mc.font;
        ListTag rows = t.getList("sectors", Tag.TAG_COMPOUND);
        int n = rows.size();
        if (n == 0) return;
        int here = t.contains("here") ? t.getInt("here") : -1;
        boolean blink = (System.currentTimeMillis() / 450) % 2 == 0;

        // name line
        String title = t.getString("name") + (t.getBoolean("paused") ? "  暂停" : "  攻城中");
        g.drawCenteredString(font, title, w / 2, 4, TEXT);

        // tokens
        int total = n * TOKEN + (n - 1) * GAP, x0 = (w - total) / 2, y0 = 16;
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale());
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        for (int i = 0; i < n; i++) {
            CompoundTag r = rows.getCompound(i);
            double v = r.getShort("v") / 1000.0;
            double cx = x0 + i * (TOKEN + GAP) + TOKEN / 2.0, cy = y0 + TOKEN / 2.0, rad = TOKEN / 2.0 - 1;
            int col = sideColor(v) & 0xFFFFFF;
            c.fill(circle(cx, cy, rad), 0x0A0C0F, .6f);
            c.stroke(circle(cx, cy, rad), true, 1.2, 0xE9E4DC, .18f);
            boolean contested = r.getByte("status") == SiegeCapture.CONTESTED;
            float al = contested && !blink ? .3f : 1f;
            double frac = Math.min(1, Math.abs(v));
            if (frac > 0.005) c.stroke(arc(cx, cy, rad, frac, v < 0), false, 1.6, col, al);
            if (Math.abs(v) >= 1) c.fill(circle(cx, cy, rad - 2.5), col, .18f);
        }
        c.end();
        for (int i = 0; i < n; i++) {
            CompoundTag r = rows.getCompound(i);
            int k = r.getByte("kind");
            int col = sideColor(r.getShort("v") / 1000.0);
            String glyph = k == SiegeZone.HOME ? r.getString("letter") : k >= 0 && k < GLYPH.length ? GLYPH[k] : "?";
            int cx = x0 + i * (TOKEN + GAP) + TOKEN / 2;
            g.drawString(font, glyph, cx - font.width(glyph) / 2, y0 + TOKEN / 2 - 4, col, false);
            if (i == here) g.fill(cx - 2, y0 + TOKEN + 2, cx + 3, y0 + TOKEN + 3, TEXT);
        }

        // summary
        String sum = "已占 " + t.getInt("held") + "/" + n + " · 持续收益 " + t.getInt("paid") + "/" + t.getInt("cap") + " 券";
        g.drawCenteredString(font, sum, w / 2, y0 + TOKEN + 6, MUTED);

        // capture panel
        if (here >= 0 && here < n) panel(g, font, w, h, rows.getCompound(here), t.getInt("hp"), t.getInt("he"), blink);

        // banner
        long now = System.currentTimeMillis();
        if (now < SiegeClient.bannerUntil && !SiegeClient.banner.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(w / 2.0, h * 0.30, 0);
            g.pose().scale(2f, 2f, 1f);
            g.drawCenteredString(font, SiegeClient.banner, 0, 0, SiegeClient.bannerColor);
            g.pose().popPose();
        }
    }

    private static void panel(GuiGraphics g, Font font, int w, int h, CompoundTag r, int players, int enemies, boolean blink) {
        double v = r.getShort("v") / 1000.0;
        int status = r.getByte("status"), holder = r.getByte("holder");
        String words;
        int col;
        switch (status) {
            case SiegeCapture.BLOCKED: words = "敌军过多"; col = FOE; break;
            case SiegeCapture.CONTESTED: words = "争夺中"; col = blink ? sideColor(v) : TEXT; break;
            case SiegeCapture.LOSING: words = "正在失守"; col = FOE; break;
            case SiegeCapture.CAPTURING: words = v < 0 ? "正在压制" : "正在占领"; col = OURS; break;
            default: words = holder == SiegeCapture.OURS ? "已占领" : holder == SiegeCapture.FOE ? "敌占" : "中立"; col = holder == SiegeCapture.FOE ? FOE : OURS;
        }
        int bw = 150, bx = (w - bw) / 2, by = (int) (h * 0.66);
        g.pose().pushPose();
        g.pose().translate(w / 2.0, by - 22, 0);
        g.pose().scale(1.5f, 1.5f, 1f);
        g.drawCenteredString(font, words, 0, 0, col);
        g.pose().popPose();
        g.drawCenteredString(font, sectorName(r) + " 区块", w / 2, by - 10, MUTED);
        g.fill(bx - 1, by - 1, bx + bw + 1, by + 5, 0x80E9E4DC);
        g.fill(bx, by, bx + bw, by + 4, INK);
        int mid = bx + bw / 2, len = (int) Math.round(Math.min(1, Math.abs(v)) * bw / 2);
        if (v >= 0) g.fill(mid, by, mid + len, by + 4, OURS);
        else g.fill(mid - len, by, mid, by + 4, FOE);
        g.fill(mid, by - 2, mid + 1, by + 6, TEXT);
        String heads = "我方 " + players + "   VS   " + enemies + " 敌方";
        int hx = w / 2 - font.width(heads) / 2;
        String left = "我方 " + players;
        g.drawString(font, left, hx, by + 9, OURS, false);
        g.drawString(font, "   VS   ", hx + font.width(left), by + 9, MUTED, false);
        g.drawString(font, enemies + " 敌方", hx + font.width(left + "   VS   "), by + 9, FOE, false);
        String warn = status == SiegeCapture.BLOCKED ? "区块内敌军 5 个及以上，先清掉守备才能拉点"
                : status == SiegeCapture.CONTESTED ? "双方人数相同，进度不动"
                : status == SiegeCapture.LOSING ? "区块内敌方占优，正在夺回" : "";
        if (!warn.isEmpty()) g.drawCenteredString(font, warn, w / 2, by + 21, TEXT);
    }

    static double[] circle(double cx, double cy, double r) {
        int n = 24;
        double[] p = new double[2 * n];
        for (int i = 0; i < n; i++) { double a = 2 * Math.PI * i / n; p[2 * i] = cx + Math.cos(a) * r; p[2 * i + 1] = cy + Math.sin(a) * r; }
        return p;
    }

    /** An arc from 12 o'clock covering frac of the circle, clockwise (players) or anticlockwise (enemy). */
    static double[] arc(double cx, double cy, double r, double frac, boolean anticlockwise) {
        int n = Math.max(2, (int) Math.ceil(32 * frac) + 1);
        double[] p = new double[2 * n];
        for (int i = 0; i < n; i++) {
            double a = -Math.PI / 2 + (anticlockwise ? -1 : 1) * 2 * Math.PI * frac * i / (n - 1);
            p[2 * i] = cx + Math.cos(a) * r;
            p[2 * i + 1] = cy + Math.sin(a) * r;
        }
        return p;
    }
}
