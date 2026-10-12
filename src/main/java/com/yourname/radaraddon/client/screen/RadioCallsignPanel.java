package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.radionet.RadioNetOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 电台代号井格：和 {@link IffXpdrPanel} 同一套 squawk 条，可点格、滚轮拨字、SET/CLR。
 * 顶层类，禁止内部 record。
 */
public final class RadioCallsignPanel {

    public static final int CELLS = 8;
    public static final int W = 196;
    public static final int H = 16;

    private static final int NATO = 0xFF3D8BFF;
    private static final int NATO_DIM = 0xFF2450A0;
    private static final int WELL = 0xFF02040A;
    private static final String DIAL = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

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

    public RadioCallsignPanel create(Font font, Runnable onCommit) {
        this.box = new GhostBox(font, 0, 0, 56, 12, Component.literal("CS"));
        this.box.setMaxLength(CELLS);
        this.box.setFilter(s -> s != null && RadioNetOps.sanitizeCallsign(s).equals(s));
        this.box.setBordered(false);
        this.box.setHint(Component.empty());
        this.box.setTextColor(0x00FFFFFF);
        this.box.setTextColorUneditable(0x00FFFFFF);
        this.box.setCanLoseFocus(true);
        this.setBtn = new CsKey(0, 0, 24, 12, Component.literal("SET"), b -> onCommit.run(), false);
        this.clrBtn = new CsKey(0, 0, 24, 12, Component.literal("CLR"), b -> {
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
        int cells = cellW * CELLS + cellGap * (CELLS - 1);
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

    public void syncFrom(String bound) {
        if (box == null || box.isFocused()) return;
        String want = bound == null ? "" : RadioNetOps.sanitizeCallsign(bound);
        if (want.length() > CELLS) want = want.substring(0, CELLS);
        if (!box.getValue().equals(want)) box.setValue(want);
    }

    public String value() {
        return box == null ? "" : RadioNetOps.sanitizeCallsign(box.getValue());
    }

    public void draw(GuiGraphics g, Font font, String bound) {
        if (box != null && !box.visible) return;
        String live = bound == null ? "" : RadioNetOps.sanitizeCallsign(bound);
        boolean has = !live.isEmpty();
        boolean focused = box != null && box.isFocused();
        int accent = has || focused ? NATO : NATO_DIM;
        g.fill(x, y, x + W, y + H, 0xE0050A14);
        g.fill(x, y, x + W, y + 1, accent);
        g.fill(x, y + H - 1, x + W, y + H, 0xFF1A3060);
        g.fill(x + 3, y + 6, x + 6, y + 10, accent);
        g.fill(x + 4, y + 5, x + 5, y + 11, accent);
        g.drawString(font, "CS", x + 8, y + 4, accent, false);
        String raw = box != null ? box.getValue() : "";
        long ms = System.currentTimeMillis();
        int caret = focused && box != null ? Math.min(CELLS, box.getCursorPosition()) : -1;
        for (int i = 0; i < CELLS; i++) {
            int cx0 = cellX + i * (cellW + cellGap);
            boolean hi = caret == i;
            g.fill(cx0, cellY, cx0 + cellW, cellY + cellH, hi ? 0xFF081828 : WELL);
            g.fill(cx0, cellY + cellH - 1, cx0 + cellW, cellY + cellH, accent);
            char ch = '-';
            if (i < raw.length()) ch = raw.charAt(i);
            else if (!focused && has && i < live.length()) ch = live.charAt(i);
            int col = (ch == '-') ? 0xFF2A4068 : 0xFFB8D8FF;
            String s = String.valueOf(ch);
            int tw = font.width(s);
            g.drawString(font, s, cx0 + Math.max(0, (cellW - tw) / 2), cellY + 2, col, false);
            if (hi && (ms / 400L) % 2L == 0L) {
                g.fill(cx0 + 2, cellY + cellH - 3, cx0 + cellW - 2, cellY + cellH - 2, NATO);
            }
        }
        if (has) {
            g.fill(x + W - 5, y + 2, x + W - 2, y + 5, NATO);
        }
    }

    public boolean clickCells(Screen screen, double mx, double my) {
        if (box == null || !box.visible) return false;
        int cells = cellW * CELLS + cellGap * (CELLS - 1);
        if (mx < cellX || mx >= cellX + cells || my < cellY || my >= cellY + cellH) return false;
        int i = (int) ((mx - cellX) / (cellW + cellGap));
        i = Math.max(0, Math.min(CELLS - 1, i));
        box.setFocused(true);
        if (screen != null) screen.setFocused(box);
        int len = box.getValue().length();
        box.setCursorPosition(Math.min(len, i));
        box.setHighlightPos(box.getCursorPosition());
        return true;
    }

    public boolean scroll(double mx, double my, double delta) {
        if (box == null || !box.visible || delta == 0) return false;
        int cells = cellW * CELLS + cellGap * (CELLS - 1);
        if (mx < cellX || mx >= cellX + cells || my < cellY || my >= cellY + cellH) return false;
        int i = (int) ((mx - cellX) / (cellW + cellGap));
        i = Math.max(0, Math.min(CELLS - 1, i));
        String raw = box.getValue() == null ? "" : box.getValue();
        String next = dial(raw, i, delta > 0 ? 1 : -1);
        if (next.equals(raw)) return true;
        box.setValue(next);
        box.setCursorPosition(Math.min(next.length(), i + 1));
        box.setHighlightPos(box.getCursorPosition());
        return true;
    }

    private static String dial(String raw, int index, int dir) {
        if (index < 0 || index >= CELLS) return raw == null ? "" : raw;
        String v = raw == null ? "" : raw;
        if (index > v.length()) return v;
        if (index == v.length()) {
            if (dir < 0 || v.length() >= CELLS) return v;
            return v + DIAL.charAt(0);
        }
        char cur = v.charAt(index);
        if (cur >= 0x4E00 && cur <= 0x9FFF) return v;
        int at = DIAL.indexOf(Character.toUpperCase(cur));
        if (at < 0) at = -1;
        int n = DIAL.length();
        int ni = Math.floorMod(at + dir, n);
        char put = DIAL.charAt(ni);
        return v.substring(0, index) + put + v.substring(index + 1);
    }

    private static final class GhostBox extends EditBox {
        GhostBox(Font font, int x, int y, int w, int h, Component title) {
            super(font, x, y, w, h, title);
        }

        @Override
        public void renderWidget(GuiGraphics g, int mx, int my, float pt) {
        }
    }

    private static final class CsKey extends Button {
        private final boolean warn;

        CsKey(int x, int y, int w, int h, Component msg, OnPress onPress, boolean warn) {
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
