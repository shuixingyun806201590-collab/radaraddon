package com.yourname.radaraddon.client;

import com.yourname.radaraddon.company.strike.StrikeHit;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/** STRIKE-1：在界面上画一张侦察照片（米色相纸边框 + 照片 + 可选弹着点）。照片屏与电台合同页共用。 */
public final class ReconPhotoDraw {

    public static final int PAPER = 0xFFEDE5D0, PAPER_EDGE = 0xFFB9AE92, INK = 0xFF3A2E22;

    private ReconPhotoDraw() {}

    /**
     * @param side 照片边长（像素，不含边框）
     * @return 是否画出了照片（false = 没有字节或解码失败，已画占位）
     */
    public static boolean draw(GuiGraphics g, Font font, UUID key, StrikeTarget t, byte[] packed, int x, int y, int side,
                               List<StrikeHit> hits) {
        return draw(g, font, key, t, packed, x, y, side, hits, "照片冲洗中…");
    }

    /** @param waiting 没有照片时占位上写的字 */
    public static boolean draw(GuiGraphics g, Font font, UUID key, StrikeTarget t, byte[] packed, int x, int y, int side,
                               List<StrikeHit> hits, String waiting) {
        int pad = Math.max(4, side / 24), foot = Math.max(pad * 3, 26);
        g.fill(x - pad + 2, y - pad + 2, x + side + pad + 2, y + side + foot + 2, 0x66000000);
        g.fill(x - pad, y - pad, x + side + pad, y + side + foot, PAPER);
        g.fill(x - pad, y - pad, x + side + pad, y - pad + 1, PAPER_EDGE);
        ResourceLocation tex = t == null ? null : ReconPhotoTextures.texture(key, packed, t.seed);
        if (tex == null) {
            g.fill(x, y, x + side, y + side, 0xFF2A2219);
            g.drawCenteredString(font, waiting, x + side / 2, y + side / 2 - 4, 0xFFD8CCB0);
            return false;
        }
        int size = t.frameSize;
        g.blit(tex, x, y, side, side, 0f, 0f, size, size, size, size);
        if (hits != null && !hits.isEmpty()) {
            double k = side / (double) size;
            for (StrikeHit h : hits) {
                int hx = x + (int) Math.round((h.x - t.frameX0) * k), hy = y + (int) Math.round((h.z - t.frameZ0) * k);
                if (hx < x || hy < y || hx >= x + side || hy >= y + side) continue;
                int r = Math.max(1, (int) Math.round(Math.sqrt(Math.max(1, h.power)) * k * 0.6));
                g.fill(hx - r, hy - r, hx + r + 1, hy + r + 1, 0xFF15100B);
                g.fill(hx - r + 1, hy - r + 1, hx + r, hy + r, 0xFFE8DCC0);
            }
        }
        return true;
    }
}
