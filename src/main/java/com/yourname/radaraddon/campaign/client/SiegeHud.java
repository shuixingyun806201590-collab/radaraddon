package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.joml.Matrix4f;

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
    /**
     * User 11-06 spark (the HUD 2.5 % of the render thread in a siege, nearly all the token rings rebuilt and ear-clipped every
     * frame): the rings are recorded and uploaded once per rebuild, then drawn from a VBO. Rebuild when the snapshot or the blink
     * changes, at most every REBUILD_MS, or at once when the screen width, the GUI scale or the number of sectors change. Nothing is drawn away from the
     * besieged town: only in one of its sectors or within NEAR of a sector's centre (the server sends the siege to everyone).
     */
    static final long REBUILD_MS = 250;
    static final double NEAR = 600;
    static ThreatRecording rings;
    private static VertexBuffer ringBuffer;
    private static final Matrix4f RING_MODEL_VIEW = new Matrix4f();
    static CompoundTag ringsFor;
    static boolean ringsBlink;
    static int ringsW = -1, ringsN = -1;
    static float ringsPx = -1;
    static long ringsAt;
    /** Ring rebuilds so far (tools/ai/test_siege_hud_cache.py). */
    static int builds;

    private SiegeHud() {}

    static void clearRings() {
        if (ringBuffer != null) ringBuffer.close();
        ringBuffer = null;
        rings = null;
        ringsFor = null;
    }

    private static void uploadRings(ThreatRecording r) {
        if (ringBuffer == null) ringBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < r.n; i++) {
            buf.vertex(r.xy[2 * i], r.xy[2 * i + 1], 0).color(r.argb[i]).endVertex();
        }
        ringBuffer.bind();
        try {
            ringBuffer.upload(buf.end());
        } finally {
            VertexBuffer.unbind();
        }
    }

    private static void drawRings(Matrix4f pose) {
        // Previously vertex(pose, ...) applied the GUI transform before BufferUploader's model view.
        RenderSystem.getModelViewMatrix().mul(pose, RING_MODEL_VIEW);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        try {
            ringBuffer.bind();
            ringBuffer.drawWithShader(RING_MODEL_VIEW, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorShader());
        } finally {
            VertexBuffer.unbind();
            RenderSystem.enableCull();
        }
    }

    /** The player is in the besieged town: in one of its sectors, or within NEAR of a sector's centre. */
    static boolean inTown(CompoundTag t, ListTag rows, double px, double pz) {
        if (t.contains("here") && t.getInt("here") >= 0) return true;
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag r = rows.getCompound(i);
            double dx = r.getInt("x") + .5 - px, dz = r.getInt("z") + .5 - pz;
            if (dx * dx + dz * dz <= NEAR * NEAR) return true;
        }
        return false;
    }

    /** Whether the recorded rings must be rebuilt now. */
    static boolean stale(CompoundTag t, int n, boolean blink, int w, float px, long now) {
        if (rings == null || ringsW != w || ringsPx != px || ringsN != n) return true;
        return (ringsFor != t || ringsBlink != blink) && now - ringsAt >= REBUILD_MS;
    }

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
        if (t == null || mc.player == null) {
            if (ringBuffer != null) clearRings();
            return;
        }
        if (mc.options.hideGui) return;
        Font font = mc.font;
        ListTag rows = t.getList("sectors", Tag.TAG_COMPOUND);
        int n = rows.size();
        if (n == 0) { clearRings(); return; }
        if (!inTown(t, rows, mc.player.getX(), mc.player.getZ())) return;
        int here = t.contains("here") ? t.getInt("here") : -1;
        boolean blink = (System.currentTimeMillis() / 450) % 2 == 0;

        // name line
        String title = t.getString("name") + (t.getBoolean("paused") ? "  暂停" : "  攻城中");
        g.drawCenteredString(font, title, w / 2, 4, TEXT);

        // tokens
        int total = n * TOKEN + (n - 1) * GAP, x0 = (w - total) / 2, y0 = 16;
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale());
        long nowMs = System.currentTimeMillis();
        if (stale(t, n, blink, w, minPx, nowMs)) {
            ThreatRecording next = rings(rows, n, x0, y0, minPx, blink);
            uploadRings(next);
            rings = next;
            ringsFor = t;
            ringsBlink = blink;
            ringsW = w;
            ringsN = n;
            ringsPx = minPx;
            ringsAt = nowMs;
        }
        drawRings(g.pose().last().pose());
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

    /** The token rings (fill, outline, progress arc, the full disc of a held sector), recorded. */
    static ThreatRecording rings(ListTag rows, int n, int x0, int y0, float minPx, boolean blink) {
        builds++;
        ThreatCanvas c = ThreatCanvas.recorder(minPx);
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
        return c.recording();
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
        String warn = status == SiegeCapture.BLOCKED ? "区块内敌军至少 5 人，我方人数超过敌军即可夺点"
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
