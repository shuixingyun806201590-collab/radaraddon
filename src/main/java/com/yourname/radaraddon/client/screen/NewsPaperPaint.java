package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.newspaper.NewsPaperBlock;
import com.yourname.radaraddon.newspaper.NewsPaperBlockKind;
import com.yourname.radaraddon.newspaper.NewsPaperCatalog;
import com.yourname.radaraddon.newspaper.NewsPaperIssue;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.List;

/** 报纸版面绘制。顶层类，编辑器与阅读器共用。 */
public final class NewsPaperPaint {

    public static final int PAPER = 0xFFF4E6C4;
    public static final int PAPER_EDGE = 0xFFC9B48A;
    public static final int INK = 0xFF1A140C;
    public static final int INK_SOFT = 0xFF4A3A28;
    public static final int RULE = 0xFF2A2218;
    public static final int AD_BG = 0xFFE8D5A0;
    public static final int BOX_BG = 0xFFEFE0B8;
    public static final int SEL = 0x883C6AFF;
    public static final int MAST = 0xFF7A1A14;

    private NewsPaperPaint() {}

    public static void drawPaper(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x - 3, y - 3, x + w + 3, y + h + 3, 0xFF3A2A18);
        g.fill(x, y, x + w, y + h, PAPER);
        g.fill(x, y, x + w, y + 3, PAPER_EDGE);
        g.fill(x, y + h - 3, x + w, y + h, PAPER_EDGE);
        g.fill(x, y, x + 3, y + h, PAPER_EDGE);
        g.fill(x + w - 3, y, x + w, y + h, PAPER_EDGE);
        g.fill(x + 8, y + 8, x + w - 8, y + 9, 0x332A2218);
    }

    public static void drawMasthead(GuiGraphics g, Font font, NewsPaperIssue issue, int x, int y, int w) {
        String title = issue.title == null || issue.title.isBlank() ? "大冒险日报" : issue.title;
        int tw = font.width(title);
        float scale = tw + 8 > w ? Math.max(0.7f, (w - 8) / (float) Math.max(1, tw)) : 1.35f;
        g.pose().pushPose();
        g.pose().translate(x + w / 2.0, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, title, -font.width(title) / 2, 0, MAST, false);
        g.pose().popPose();
        int yy = y + Math.round(12 * scale) + 4;
        String sub = join(" · ", issue.volume, issue.dateLabel, issue.subtitle);
        if (!sub.isBlank()) {
            g.drawString(font, sub, x + (w - font.width(sub)) / 2, yy, INK_SOFT, false);
        }
        g.fill(x, yy + 12, x + w, yy + 14, RULE);
    }

    public static void drawIssue(GuiGraphics g, Font font, NewsPaperIssue issue, int page,
                                 int paperX, int paperY, int paperW, int paperH,
                                 String selectedId, boolean editor) {
        if (issue == null) return;
        drawPaper(g, paperX, paperY, paperW, paperH);
        g.enableScissor(paperX, paperY, paperX + paperW, paperY + paperH);
        try {
            drawMasthead(g, font, issue, paperX + 12, paperY + 10, paperW - 24);
            List<NewsPaperBlock> blocks = issue.ofPage(page);
            for (NewsPaperBlock b : blocks) {
                boolean sel = editor && selectedId != null && selectedId.equals(b.id);
                drawBlock(g, font, b, paperX, paperY, paperW, paperH, sel, editor);
            }
        } finally {
            g.disableScissor();
        }
    }

    public static void drawBlock(GuiGraphics g, Font font, NewsPaperBlock b,
                                 int paperX, int paperY, int paperW, int paperH,
                                 boolean selected, boolean editor) {
        int[] r = toPx(b, paperX, paperY, paperW, paperH);
        int x = r[0], y = r[1], w = r[2], h = r[3];
        if (selected) {
            g.fill(x - 1, y - 1, x + w + 1, y + h + 1, SEL);
        }
        switch (b.kind) {
            case RULE -> g.fill(x, y + Math.max(0, h / 2 - 1), x + w, y + Math.max(1, h / 2 + 1), RULE);
            case IMAGE -> drawImage(g, font, b, x, y, w, h, editor);
            case AD -> {
                g.fill(x, y, x + w, y + h, AD_BG);
                g.fill(x, y, x + w, y + 1, RULE);
                g.fill(x, y + h - 1, x + w, y + h, RULE);
                drawTextBlock(g, font, b, x + 6, y + 4, w - 12, h - 8, true);
            }
            case BOX -> {
                g.fill(x, y, x + w, y + h, BOX_BG);
                g.fill(x, y, x + w, y + 1, RULE);
                g.fill(x, y + h - 1, x + w, y + h, RULE);
                g.fill(x, y, x + 1, y + h, RULE);
                g.fill(x + w - 1, y, x + w, y + h, RULE);
                drawTextBlock(g, font, b, x + 6, y + 4, w - 12, h - 8, false);
            }
            case PULLQUOTE -> {
                g.fill(x, y, x + 3, y + h, MAST);
                drawTextBlock(g, font, b, x + 10, y + 4, w - 14, h - 8, false);
            }
            case TICKER -> {
                g.fill(x, y, x + w, y + h, 0xFF2A2218);
                String t = textOf(b);
                g.drawString(font, clip(t, font, w - 8), x + 4, y + Math.max(1, (h - 8) / 2), 0xFFF4E6C4, false);
            }
            case HEADLINE, SUBHEAD, BODY, BYLINE -> drawTextBlock(g, font, b, x, y, w, h, false);
        }
        if (editor && selected) {
            g.fill(x + w - 6, y + h - 6, x + w, y + h, 0xFF3C6AFF);
        }
    }

    public static int[] toPx(NewsPaperBlock b, int paperX, int paperY, int paperW, int paperH) {
        int x = paperX + b.x * paperW / NewsPaperCatalog.PAGE_U;
        int y = paperY + b.y * paperH / NewsPaperCatalog.PAGE_V;
        int w = Math.max(4, b.w * paperW / NewsPaperCatalog.PAGE_U);
        int h = Math.max(4, b.h * paperH / NewsPaperCatalog.PAGE_V);
        return new int[]{x, y, w, h};
    }

    public static int[] fromPx(int mx, int my, int paperX, int paperY, int paperW, int paperH) {
        int u = Mth.clamp((mx - paperX) * NewsPaperCatalog.PAGE_U / Math.max(1, paperW), 0, NewsPaperCatalog.PAGE_U);
        int v = Mth.clamp((my - paperY) * NewsPaperCatalog.PAGE_V / Math.max(1, paperH), 0, NewsPaperCatalog.PAGE_V);
        return new int[]{u, v};
    }

    private static void drawImage(GuiGraphics g, Font font, NewsPaperBlock b, int x, int y, int w, int h, boolean editor) {
        g.fill(x, y, x + w, y + h, 0xFFD8C49A);
        if (b.image != null && !b.image.isBlank()) {
            try {
                ResourceLocation rl = new ResourceLocation(b.image);
                g.blit(rl, x + 2, y + 2, 0, 0, w - 4, h - (b.title.isBlank() ? 4 : 16), w - 4, h - (b.title.isBlank() ? 4 : 16));
            } catch (Exception ignored) {
                g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF6A5A40);
            }
        } else if (editor) {
            String miss = "插图";
            g.drawString(font, miss, x + (w - font.width(miss)) / 2, y + h / 2 - 4, INK_SOFT, false);
        }
        if (b.title != null && !b.title.isBlank()) {
            g.drawString(font, clip(b.title, font, w - 8), x + 4, y + h - 12, INK_SOFT, false);
        }
    }

    private static void drawTextBlock(GuiGraphics g, Font font, NewsPaperBlock b, int x, int y, int w, int h, boolean ad) {
        float sc = b.scale <= 0 ? 1f : b.scale;
        if (b.kind == NewsPaperBlockKind.HEADLINE) sc = Math.max(sc, 1.35f);
        if (b.kind == NewsPaperBlockKind.SUBHEAD) sc = Math.max(sc, 1.1f);
        String title = b.title == null ? "" : b.title;
        String body = b.body == null ? "" : b.body;
        int color = ad ? INK_SOFT : INK;
        int cursor = y;
        if (!title.isBlank()) {
            g.pose().pushPose();
            g.pose().translate(x, cursor, 0);
            g.pose().scale(sc, sc, 1f);
            int tw = font.width(title);
            int tx = 0;
            if ("center".equals(b.align)) tx = Math.max(0, (int) ((w / sc - tw) / 2));
            else if ("right".equals(b.align)) tx = Math.max(0, (int) (w / sc - tw));
            g.drawString(font, title, tx, 0, color, false);
            g.pose().popPose();
            cursor += Math.round(10 * sc) + 2;
        }
        if (!body.isBlank() && cursor < y + h - 8) {
            g.drawWordWrap(font, Component.literal(body), x, cursor, Math.max(8, w), color);
        }
    }

    private static String textOf(NewsPaperBlock b) {
        if (b.title != null && !b.title.isBlank()) return b.title + "  " + (b.body == null ? "" : b.body);
        return b.body == null ? "" : b.body;
    }

    private static String clip(String s, Font font, int w) {
        if (s == null) return "";
        if (font.width(s) <= w) return s;
        String cut = s;
        while (cut.length() > 1 && font.width(cut + "…") > w) cut = cut.substring(0, cut.length() - 1);
        return cut + "…";
    }

    private static String join(String sep, String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isBlank()) continue;
            if (sb.length() > 0) sb.append(sep);
            sb.append(p);
        }
        return sb.toString();
    }

    public static final int TAOV_W = 450;
    public static final int TAOV_H = 300;
    public static final int TAOV_INK = 8352085;
    public static final int TAOV_HEAD = 7892052;
    public static final ResourceLocation TAOV_BG = new ResourceLocation("taov_core", "textures/gui/taov_daily.png");

    public static void drawTaovDailyPreview(GuiGraphics g, Font font,
                                            int x, int y, int w, int h,
                                            java.util.List<com.yourname.radaraddon.newspaper.TaovDailyLine> lines,
                                            String figure, int selected,
                                            int days, String eventKey,
                                            String tension, String abundance, String trade) {
        if (w < 8 || h < 8) return;
        float s = Math.min(w / (float) TAOV_W, h / (float) TAOV_H);
        int dw = Math.max(8, Math.round(TAOV_W * s));
        int dh = Math.max(8, Math.round(TAOV_H * s));
        int ox = x + (w - dw) / 2;
        int oy = y + (h - dh) / 2;
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0);
        g.pose().scale(s, s, 1f);
        try {
            g.blit(TAOV_BG, 0, 0, 0, 0, TAOV_W, TAOV_H, TAOV_W, TAOV_H);
        } catch (Throwable t) {
            g.fill(0, 0, TAOV_W, TAOV_H, PAPER);
        }
        ResourceLocation fig = com.yourname.radaraddon.client.NewsDailyTextures.overlayOrNull();
        if (fig == null && figure != null && !figure.isBlank()) {
            try {
                fig = new ResourceLocation(figure);
            } catch (Exception ignored) {
            }
        }
        if (fig != null) {
            g.blit(fig, 60, 110, 0, 0, 120, 60, 120, 60);
        } else {
            g.fill(60, 110, 180, 170, 0xFFD8C49A);
        }
        int color = TAOV_INK;
        g.drawString(font, Component.translatable("screen.taov_core.economy_daily.date", String.valueOf(days)),
                60, 45, color, false);
        String breaking = Component.translatable("screen.taov_core.economy_daily.breaking").getString();
        if (breaking.startsWith("screen.")) breaking = "重大新闻!";
        g.pose().pushPose();
        g.pose().translate(225, 80, 0);
        g.pose().scale(2.25f, 2.25f, 1f);
        g.drawString(font, breaking, -font.width(breaking) / 2, 0, TAOV_HEAD, false);
        g.pose().popPose();
        java.util.List<com.yourname.radaraddon.newspaper.TaovDailyLine> src =
                lines == null ? java.util.List.of() : lines;
        java.util.List<Component> main = new java.util.ArrayList<>();
        java.util.List<Component> side = new java.util.ArrayList<>();
        int n = Math.min(src.size(), com.yourname.radaraddon.newspaper.NewsPaperCatalog.MAX_DAILY_NEWS);
        for (int i = 0; i < n; i++) {
            String t = src.get(i).text == null ? "" : src.get(i).text;
            Component c = Component.literal(t);
            if (i < com.yourname.radaraddon.newspaper.NewsPaperCatalog.MAIN_BLOCK) main.add(c);
            else side.add(c);
        }
        if (selected >= 0 && selected < com.yourname.radaraddon.newspaper.NewsPaperCatalog.MAIN_BLOCK) {
            g.fill(188, 98, 312, 255, 0x332A6AFF);
        } else if (selected >= com.yourname.radaraddon.newspaper.NewsPaperCatalog.MAIN_BLOCK) {
            g.fill(58, 178, 182, 268, 0x332A6AFF);
        }
        drawTaovWrapped(g, font, main, 120, 190, 100, 7.25f, color, 155);
        drawTaovWrapped(g, font, side, 120, 60, 180, 7.25f, color, 88);
        int sy = 100;
        g.drawString(font, "预览 · 保存后写入大冒险日报", 325, sy, color, false);
        sy += 12;
        String ev = eventKey == null || eventKey.isBlank() ? "无事件" : eventKey;
        g.drawString(font, clip("事件 " + ev, font, 120), 325, sy, color, false);
        sy += 12;
        g.drawString(font, clip("紧张 " + nz(tension), font, 120), 325, sy, color, false);
        sy += 12;
        g.drawString(font, clip("丰饶 " + nz(abundance), font, 120), 325, sy, color, false);
        sy += 12;
        g.drawString(font, clip("贸易 " + nz(trade), font, 120), 325, sy, color, false);
        g.pose().popPose();
    }

    private static String nz(String s) {
        return s == null || s.isBlank() ? "—" : s;
    }

    private static void drawTaovWrapped(GuiGraphics g, Font font, java.util.List<Component> lines,
                                        int maxW, int x, int y, float fontSize, int color, int clipH) {
        if (lines == null || lines.isEmpty()) return;
        float scale = fontSize / 9f;
        int splitW = Math.max(8, (int) (maxW / scale));
        java.util.List<net.minecraft.util.FormattedCharSequence> wrapped = new java.util.ArrayList<>();
        for (Component line : lines) {
            wrapped.addAll(font.split(line, splitW));
        }
        int maxLines = Math.max(1, (int) (clipH / Math.max(0.01f, 10f * scale)));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        int cy = 0;
        int drawn = 0;
        for (net.minecraft.util.FormattedCharSequence seq : wrapped) {
            if (drawn++ >= maxLines) break;
            g.drawString(font, seq, 0, cy, color, false);
            cy += 10;
        }
        g.pose().popPose();
    }
}
