package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.hmd.HudLayoutEditor;
import com.yourname.radaraddon.client.hmd.HudLayoutPrefs;
import com.yourname.radaraddon.client.hmd.HudFcrMapPanel;
import com.yourname.radaraddon.client.hmd.HudRadarScope;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * 机载 HUD 布局：点选元件拖动、改色、缩放。指令 {@code /hmdhud}。不暂停。
 */
public class HudScaleScreen extends Screen {

    private static final int PANEL_W = 236;
    private static final int SLIDER_H = 16;
    private static final int GAP = 2;
    private static final int[] PRESET = {
            0xFF3CFF6A, 0xFFE8A830, 0xFF40E0E0, 0xFFFFFFFF, 0xFFFF4040
    };
    private static final String[] PRESET_LAB = {"绿", "琥珀", "青", "白", "红"};

    private int left;
    private int top;
    private int panelH;
    private SizeSlider radarW;
    private SizeSlider radarH;
    private ChannelSlider chR;
    private ChannelSlider chG;
    private ChannelSlider chB;

    public HudScaleScreen() {
        super(Component.translatable("gui.radaraddon.hmdhud.title"));
    }

    public static boolean isOpen(Minecraft mc) {
        return mc != null && mc.screen instanceof HudScaleScreen;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        left = 8;
        top = 8;
        int y = top + 22;
        int x = left + 8;
        int w = PANEL_W - 16;
        HudLayoutPrefs.Piece sel = HudLayoutEditor.selected();

        addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            HudLayoutEditor.cycle(-1);
            rebuildWidgets();
        }).bounds(x, y, 18, 16).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> {
            HudLayoutEditor.cycle(1);
            rebuildWidgets();
        }).bounds(x + w - 18, y, 18, 16).build());
        y += 20;

        radarW = null;
        radarH = null;
        if (sel == HudLayoutPrefs.Piece.RADAR || sel == HudLayoutPrefs.Piece.WSOMAP) {
            boolean map = sel == HudLayoutPrefs.Piece.WSOMAP;
            radarW = addRenderableWidget(new SizeSlider(x, y, w, map ? "地图宽" : "雷达宽", true));
            y += SLIDER_H + GAP;
            radarH = addRenderableWidget(new SizeSlider(x, y, w, map ? "地图高" : "雷达高", false));
            y += SLIDER_H + GAP;
        } else if (sel.scaleId != null) {
            addRenderableWidget(new ScaleSlider(x, y, w, sel.label, sel.scaleId));
            y += SLIDER_H + GAP;
        }

        chR = addRenderableWidget(new ChannelSlider(x, y, w, 16, "R"));
        y += SLIDER_H + GAP;
        chG = addRenderableWidget(new ChannelSlider(x, y, w, 8, "G"));
        y += SLIDER_H + GAP;
        chB = addRenderableWidget(new ChannelSlider(x, y, w, 0, "B"));
        y += SLIDER_H + GAP + 2;

        int bw = (w - 8) / 5;
        for (int i = 0; i < PRESET.length; i++) {
            int col = PRESET[i];
            addRenderableWidget(Button.builder(Component.literal(PRESET_LAB[i]), b -> {
                HudLayoutPrefs.setColor(HudLayoutEditor.selected(), col);
                syncColorSliders();
            }).bounds(x + i * (bw + 2), y, bw, 16).build());
        }
        y += 20;

        addRenderableWidget(Button.builder(Component.translatable("gui.radaraddon.hmdhud.follow"), b -> {
            HudLayoutPrefs.clearPieceColor(HudLayoutEditor.selected());
            syncColorSliders();
        }).bounds(x, y, w, 16).build());
        y += 20;

        addRenderableWidget(Button.builder(Component.translatable("gui.radaraddon.hmdhud.reset"), b -> {
            HudLayoutPrefs.reset();
            HudLayoutPrefs.save();
            HudLayoutEditor.select(HudLayoutPrefs.Piece.MASTER);
            rebuildWidgets();
        }).bounds(x, y, 72, 16).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.radaraddon.hmdhud.close"), b -> onClose())
                .bounds(x + 76, y, 72, 16).build());
        y += 22;
        panelH = y - top + 16;
    }

    @Override
    public void renderBackground(GuiGraphics g) {
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        syncRadarSliders();
        syncColorSliders();
        RadarGuiTheme.drawWindow(g, left, top, PANEL_W, panelH);
        g.drawString(font, title, left + 8, top + 6, RadarGuiTheme.C_ACCENT, false);
        HudLayoutPrefs.Piece sel = HudLayoutEditor.selected();
        String sub = sel.label + (sel.movable ? "  可拖动" : "  改色/缩放");
        g.drawString(font, sub, left + 30, top + 24, RadarGuiTheme.C_ACCENT, false);
        super.render(g, mx, my, pt);
        int hy = top + panelH - 14;
        g.drawString(font, Component.translatable("gui.radaraddon.hmdhud.hint"),
                left + 8, hy, RadarGuiTheme.C_MUTED, false);
    }

    @Override
    public void removed() {
        HudLayoutPrefs.save();
        HudRadarScope.endResize();
        HudFcrMapPanel.endResize();
        HudLayoutEditor.endDrag();
        super.removed();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (inPanel(mx, my)) {
            return super.mouseClicked(mx, my, button);
        }
        if (button != 0) {
            return super.mouseClicked(mx, my, button);
        }
        int ix = (int) mx;
        int iy = (int) my;
        if (HudFcrMapPanel.hitCorner(ix, iy) >= 0 && HudFcrMapPanel.beginResize(ix, iy)) {
            selectPiece(HudLayoutPrefs.Piece.WSOMAP);
            return true;
        }
        if (HudRadarScope.hitCorner(ix, iy) >= 0 && HudRadarScope.beginResize(ix, iy)) {
            selectPiece(HudLayoutPrefs.Piece.RADAR);
            return true;
        }
        HudLayoutPrefs.Piece hit = HudLayoutEditor.hit(ix, iy);
        if (hit != null) {
            selectPiece(hit);
            if (hit.movable) {
                HudLayoutEditor.beginDrag(ix, iy);
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (minecraft == null) {
            return super.mouseDragged(mx, my, button, dx, dy);
        }
        int sw = minecraft.getWindow().getGuiScaledWidth();
        int sh = minecraft.getWindow().getGuiScaledHeight();
        if (HudFcrMapPanel.isResizing()) {
            HudFcrMapPanel.dragResize((int) mx, (int) my, sw, sh);
            return true;
        }
        if (HudRadarScope.isResizing()) {
            HudRadarScope.dragResize((int) mx, (int) my, sw, sh);
            return true;
        }
        if (HudLayoutEditor.isDragging()) {
            HudLayoutEditor.drag((int) mx, (int) my, sw, sh);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (HudFcrMapPanel.isResizing()) {
            HudFcrMapPanel.endResize();
            return true;
        }
        if (HudRadarScope.isResizing()) {
            HudRadarScope.endResize();
            return true;
        }
        if (HudLayoutEditor.isDragging()) {
            HudLayoutEditor.endDrag();
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private void selectPiece(HudLayoutPrefs.Piece p) {
        HudLayoutPrefs.Piece cur = HudLayoutEditor.selected();
        HudLayoutEditor.select(p);
        if (cur != p) {
            rebuildWidgets();
        }
    }

    private boolean inPanel(double mx, double my) {
        return mx >= left && mx < left + PANEL_W && my >= top && my < top + panelH;
    }

    private void syncRadarSliders() {
        if (radarW != null) radarW.syncFromPrefs();
        if (radarH != null) radarH.syncFromPrefs();
    }

    private void syncColorSliders() {
        if (chR != null) chR.syncFromPrefs();
        if (chG != null) chG.syncFromPrefs();
        if (chB != null) chB.syncFromPrefs();
    }

    private static double scaleToSlider(float scale) {
        return Mth.clamp((HudLayoutPrefs.clampScale(scale) - 0.50) / 1.50, 0.0, 1.0);
    }

    private static float sliderToScale(double v) {
        return HudLayoutPrefs.clampScale((float) (0.50 + v * 1.50));
    }

    private static int selectedArgb() {
        return HudLayoutPrefs.colorOf(HudLayoutEditor.selected());
    }

    private static final class ScaleSlider extends AbstractSliderButton {
        private final String label;
        private final String id;

        ScaleSlider(int x, int y, int w, String label, String id) {
            super(x, y, w, SLIDER_H, Component.empty(), scaleToSlider(read(id)));
            this.label = label;
            this.id = id;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label + "  " + Math.round(read(id) * 100f) + "%"));
        }

        @Override
        protected void applyValue() {
            HudLayoutPrefs.setScale(id, sliderToScale(this.value));
        }

        private static float read(String id) {
            HudLayoutPrefs.Data d = HudLayoutPrefs.get();
            return switch (id) {
                case "tape" -> d.tape;
                case "heading" -> d.heading;
                case "tdBox" -> d.tdBox;
                case "rwr" -> d.rwr;
                case "stores" -> d.stores;
                case "cross" -> d.cross;
                case "info" -> d.info;
                case "ladder" -> d.ladder;
                case "hmsGate" -> d.hmsGate;
                default -> 1f;
            };
        }
    }

    private static final class SizeSlider extends AbstractSliderButton {
        private final String label;
        private final boolean width;

        SizeSlider(int x, int y, int w, String label, boolean width) {
            super(x, y, w, SLIDER_H, Component.empty(), sizeToSlider(current(width), width));
            this.label = label;
            this.width = width;
            updateMessage();
        }

        void syncFromPrefs() {
            double want = sizeToSlider(current(width), width);
            if (Math.abs(want - this.value) > 0.002) {
                this.value = want;
                updateMessage();
            }
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label + "  " + current(width) + "px"));
        }

        @Override
        protected void applyValue() {
            int px = sliderToSize(this.value, width);
            if (mapSelected()) {
                if (width) HudLayoutPrefs.setWsoMapSize(px, current(false));
                else HudLayoutPrefs.setWsoMapSize(current(true), px);
            } else {
                if (width) HudLayoutPrefs.setRadarSize(px, current(false));
                else HudLayoutPrefs.setRadarSize(current(true), px);
            }
            updateMessage();
        }

        private static boolean mapSelected() {
            return HudLayoutEditor.selected() == HudLayoutPrefs.Piece.WSOMAP;
        }

        private static int current(boolean width) {
            HudLayoutPrefs.Data d = HudLayoutPrefs.get();
            Minecraft mc = Minecraft.getInstance();
            int sw = mc.getWindow().getGuiScaledWidth();
            int sh = mc.getWindow().getGuiScaledHeight();
            if (mapSelected()) {
                int defW = Mth.clamp((int) (sw * 0.24f), 140, 200);
                int defH = Mth.clamp((int) (sh * 0.34f), 130, 180);
                if (width) return d.wsoMapW > 0 ? d.wsoMapW : defW;
                return d.wsoMapH > 0 ? d.wsoMapH : defH;
            }
            int defW = Mth.clamp((int) (sw * 0.26f), 150, 220);
            int defH = Mth.clamp((int) (sh * 0.38f), 150, 200);
            if (width) return d.radarW > 0 ? d.radarW : defW;
            return d.radarH > 0 ? d.radarH : defH;
        }

        private static double sizeToSlider(int px, boolean width) {
            int min = width ? HudLayoutPrefs.MIN_RADAR_W : HudLayoutPrefs.MIN_RADAR_H;
            int max = width ? HudLayoutPrefs.MAX_RADAR_W : HudLayoutPrefs.MAX_RADAR_H;
            return Mth.clamp((px - min) / (double) Math.max(1, max - min), 0.0, 1.0);
        }

        private static int sliderToSize(double v, boolean width) {
            int min = width ? HudLayoutPrefs.MIN_RADAR_W : HudLayoutPrefs.MIN_RADAR_H;
            int max = width ? HudLayoutPrefs.MAX_RADAR_W : HudLayoutPrefs.MAX_RADAR_H;
            return min + (int) Math.round(Mth.clamp(v, 0.0, 1.0) * (max - min));
        }
    }

    private static final class ChannelSlider extends AbstractSliderButton {
        private final int shift;
        private final String label;

        ChannelSlider(int x, int y, int w, int shift, String label) {
            super(x, y, w, SLIDER_H, Component.empty(), channelToSlider(selectedArgb(), shift));
            this.shift = shift;
            this.label = label;
            updateMessage();
        }

        void syncFromPrefs() {
            double want = channelToSlider(selectedArgb(), shift);
            if (Math.abs(want - this.value) > 0.002) {
                this.value = want;
                updateMessage();
            }
        }

        @Override
        protected void updateMessage() {
            int v = (selectedArgb() >> shift) & 0xFF;
            setMessage(Component.literal(label + "  " + v));
        }

        @Override
        protected void applyValue() {
            int cur = selectedArgb();
            int ch = (int) Math.round(Mth.clamp(this.value, 0.0, 1.0) * 255.0);
            int mask = ~(0xFF << shift);
            int next = (cur & mask) | (ch << shift);
            HudLayoutPrefs.setColor(HudLayoutEditor.selected(), next);
            updateMessage();
        }

        private static double channelToSlider(int argb, int shift) {
            return Mth.clamp(((argb >> shift) & 0xFF) / 255.0, 0.0, 1.0);
        }
    }
}
