package com.yourname.radaraddon.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 单行 squawk 条：IFF [d][d][d][d] SET CLR。输入盒不自己画字，避免叠数字。
 */
public final class IffXpdrPanel {

    public static final int W = 148;
    public static final int H = 16;

    private static final int NATO = 0xFF3D8BFF;
    private static final int NATO_DIM = 0xFF2450A0;
    private static final int WELL = 0xFF02040A;

    public EditBox box;
    public Button setBtn;
    public Button clrBtn;

    private int x;
    private int y;
    private int cellX;
    private int cellY;
    private int cellW = 12;
    private int cellH = 12;
    private int cellGap = 2;

    public IffXpdrPanel create(Font font, Runnable onCommit) {
        this.box = new GhostBox(font, 0, 0, 56, 12, Component.literal("IFF"));
        this.box.setMaxLength(4);
        this.box.setFilter(s -> s.matches("\\d*"));
        this.box.setBordered(false);
        this.box.setHint(Component.empty());
        this.box.setTextColor(0x00FFFFFF);
        this.box.setTextColorUneditable(0x00FFFFFF);
        this.box.setCanLoseFocus(true);
        this.setBtn = new IffKey(0, 0, 24, 12, Component.literal("SET"), b -> onCommit.run(), false);
        this.clrBtn = new IffKey(0, 0, 24, 12, Component.literal("CLR"), b -> {
            this.box.setValue("");
            onCommit.run();
        }, true);
        return this;
    }

    public void layout(int x, int y) {
        this.x = x;
        this.y = y;
        int px = x + 3;
        px += 22;
        this.cellX = px;
        this.cellY = y + 2;
        int cells = cellW * 4 + cellGap * 3;
        if (box != null) {
            box.setX(cellX);
            box.setY(cellY);
            box.setWidth(cells);
            box.setHeight(cellH);
        }
        px += cells + 4;
        int ky = y + 2;
        if (setBtn != null) {
            setBtn.setX(px);
            setBtn.setY(ky);
            setBtn.setWidth(24);
            setBtn.setHeight(12);
        }
        if (clrBtn != null) {
            clrBtn.setX(px + 26);
            clrBtn.setY(ky);
            clrBtn.setWidth(24);
            clrBtn.setHeight(12);
        }
    }

    public int width() {
        return W;
    }

    public int height() {
        return H;
    }

    public void setVisible(boolean v) {
        if (box != null) {
            box.visible = v;
            box.active = v;
        }
        if (setBtn != null) setBtn.visible = v;
        if (clrBtn != null) clrBtn.visible = v;
    }

    public void syncFrom(int boundCode) {
        if (box == null || box.isFocused()) return;
        String want = boundCode > 0 ? String.format("%04d", boundCode) : "";
        if (!box.getValue().equals(want)) box.setValue(want);
    }

    public int parseCode() {
        try {
            String v = box != null ? box.getValue().trim() : "";
            if (v.isEmpty()) return 0;
            return Integer.parseInt(v);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    public void draw(GuiGraphics g, Font font, int boundCode) {
        if (box != null && !box.visible) return;
        boolean live = boundCode > 0;
        boolean focused = box != null && box.isFocused();
        int accent = live || focused ? NATO : NATO_DIM;
        g.fill(x, y, x + W, y + H, 0xE0050A14);
        g.fill(x, y, x + W, y + 1, accent);
        g.fill(x, y + H - 1, x + W, y + H, 0xFF1A3060);
        g.fill(x + 3, y + 6, x + 6, y + 10, accent);
        g.fill(x + 4, y + 5, x + 5, y + 11, accent);
        g.drawString(font, "IFF", x + 8, y + 4, accent, false);
        String raw = box != null ? box.getValue() : "";
        long ms = System.currentTimeMillis();
        int caret = focused ? Math.min(4, raw.length()) : -1;
        for (int i = 0; i < 4; i++) {
            int cx0 = cellX + i * (cellW + cellGap);
            g.fill(cx0, cellY, cx0 + cellW, cellY + cellH, WELL);
            g.fill(cx0, cellY + cellH - 1, cx0 + cellW, cellY + cellH, accent);
            char ch = '-';
            if (i < raw.length()) ch = raw.charAt(i);
            else if (!focused && live) ch = String.format("%04d", boundCode).charAt(i);
            int col = (ch == '-') ? 0xFF2A4068 : 0xFFB8D8FF;
            int tw = font.width(String.valueOf(ch));
            g.drawString(font, String.valueOf(ch), cx0 + (cellW - tw) / 2, cellY + 2, col, false);
            if (caret == i && (ms / 400L) % 2L == 0L) {
                g.fill(cx0 + 2, cellY + cellH - 3, cx0 + cellW - 2, cellY + cellH - 2, NATO);
            }
        }
        if (live) {
            g.fill(x + W - 5, y + 2, x + W - 2, y + 5, NATO);
        }
    }

    /** 点四格聚焦输入。 */
    public boolean clickDigits(Screen screen, double mx, double my) {
        if (box == null || !box.visible) return false;
        int cells = cellW * 4 + cellGap * 3;
        if (mx >= cellX && mx < cellX + cells && my >= cellY && my < cellY + cellH) {
            int i = (int) ((mx - cellX) / (cellW + cellGap));
            i = Math.max(0, Math.min(3, i));
            box.setFocused(true);
            if (screen != null) screen.setFocused(box);
            int len = box.getValue().length();
            box.setCursorPosition(Math.min(len, i));
            box.setHighlightPos(box.getCursorPosition());
            return true;
        }
        return false;
    }

    private static final class GhostBox extends EditBox {
        GhostBox(Font font, int x, int y, int w, int h, Component title) {
            super(font, x, y, w, h, title);
        }

        @Override
        public void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            // 面板自己画四格，这里绝不再画字符串。
        }
    }

    private static final class IffKey extends Button {
        private final boolean warn;

        IffKey(int x, int y, int w, int h, Component msg, OnPress onPress, boolean warn) {
            super(x, y, w, h, msg, onPress, DEFAULT_NARRATION);
            this.warn = warn;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            if (!this.visible) return;
            boolean hover = this.isHoveredOrFocused();
            int border = warn ? (hover ? 0xFFE8A830 : 0xFFA07020) : (hover ? 0xFF8EC0FF : NATO);
            int fill = hover ? 0xFF122038 : 0xFF081018;
            int x0 = this.getX(), y0 = this.getY(), x1 = x0 + this.getWidth(), y1 = y0 + this.getHeight();
            g.fill(x0, y0, x1, y1, fill);
            g.fill(x0, y0, x1, y0 + 1, border);
            g.fill(x0, y1 - 1, x1, y1, border);
            g.fill(x0, y0, x0 + 1, y1, border);
            g.fill(x1 - 1, y0, x1, y1, border);
            Font font = Minecraft.getInstance().font;
            int tx = x0 + (this.getWidth() - font.width(this.getMessage())) / 2;
            g.drawString(font, this.getMessage(), tx, y0 + 2,
                    hover ? 0xFFFFFFFF : (warn ? 0xFFE8A830 : 0xFF9EC8FF), false);
        }
    }
}
