package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.menu.HeliRotorMenu;
import com.yourname.radaraddon.network.HeliRotorAdjustPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/**
 * 旋翼推力 / 倾角，对齐控制学喷气：推力 + 水平/垂直倾角。
 */
public class HeliRotorScreen extends AbstractContainerScreen<HeliRotorMenu> {

    private static final int W = 228;
    private static final int H = 176;

    private int dragBar = -1;
    private Float pendingPct = null;
    private long pendingUntil;

    public HeliRotorScreen(HeliRotorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = W;
        imageHeight = H;
    }

    @Override
    protected void init() {
        super.init();
        int row = topPos + 154;
        int bh = 16;
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                leftPos + 8, row, 32, bh, Component.literal("0%"),
                b -> sendMode(HeliRotorAdjustPacket.MODE_IDLE, 0)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                leftPos + 42, row, 32, bh, Component.literal("-10"),
                b -> sendMode(HeliRotorAdjustPacket.MODE_DELTA_OR_TOGGLE, -10)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                leftPos + 76, row, 32, bh, Component.literal("+10"),
                b -> sendMode(HeliRotorAdjustPacket.MODE_DELTA_OR_TOGGLE, +10)));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                leftPos + 110, row, 36, bh, Component.literal("100%"),
                b -> sendMode(HeliRotorAdjustPacket.MODE_FULL, 0)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                leftPos + 152, row, 32, bh, Component.literal("H0"),
                b -> sendMode(HeliRotorAdjustPacket.MODE_SET_H_TILT, 0)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                leftPos + 186, row, 34, bh, Component.literal("V0"),
                b -> sendMode(HeliRotorAdjustPacket.MODE_SET_V_TILT, 0)));
    }

    private void sendMode(int mode, int delta) {
        RadarAddonNetwork.INSTANCE.sendToServer(new HeliRotorAdjustPacket(menu.getBlockPos(), delta, mode));
    }

    private void sendPct(int pct) {
        pct = Mth.clamp(pct, 0, 100);
        pendingPct = (float) pct;
        pendingUntil = System.currentTimeMillis() + 400;
        sendMode(HeliRotorAdjustPacket.MODE_SET_PCT, pct);
    }

    private int barLeft() { return leftPos + 16; }
    private int barW() { return 196; }
    private int barH() { return 12; }

    private int thrustTop() { return topPos + 44; }
    private int hTop() { return topPos + 78; }
    private int vTop() { return topPos + 108; }

    private int whichBar(double mx, double my) {
        int x = barLeft(), w = barW(), h = barH();
        if (mx >= x && mx < x + w && my >= thrustTop() && my < thrustTop() + h) return 0;
        if (mx >= x && mx < x + w && my >= hTop() && my < hTop() + h) return 1;
        if (mx >= x && mx < x + w && my >= vTop() && my < vTop() + h) return 2;
        return -1;
    }

    private int mouseToPct(double mx) {
        double t = (mx - barLeft()) / (double) barW();
        return Mth.clamp((int) Math.round(t * 100.0), 0, 100);
    }

    private int mouseToTiltTenth(double mx) {
        double t = (mx - barLeft()) / (double) barW();
        int deg = (int) Math.round((t * 90.0) - 45.0);
        return Mth.clamp(deg, -45, 45) * 10;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int bar = whichBar(mx, my);
            if (bar >= 0) {
                dragBar = bar;
                applyBar(bar, mx);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragBar >= 0 && button == 0) {
            applyBar(dragBar, mx);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragBar = -1;
        return super.mouseReleased(mx, my, button);
    }

    private void applyBar(int bar, double mx) {
        if (bar == 0) sendPct(mouseToPct(mx));
        else if (bar == 1) sendMode(HeliRotorAdjustPacket.MODE_SET_H_TILT, mouseToTiltTenth(mx));
        else sendMode(HeliRotorAdjustPacket.MODE_SET_V_TILT, mouseToTiltTenth(mx));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        int bar = whichBar(mx, my);
        int step = hasShiftDown() ? 5 : 1;
        if (bar == 0 || bar < 0) {
            int cur = Math.round(displayTarget() * 100f);
            sendPct(cur + (delta > 0 ? step : -step));
            return true;
        }
        if (bar == 1) {
            sendMode(HeliRotorAdjustPacket.MODE_DELTA_H, delta > 0 ? step : -step);
            return true;
        }
        sendMode(HeliRotorAdjustPacket.MODE_DELTA_V, delta > 0 ? step : -step);
        return true;
    }

    private float displayTarget() {
        if (pendingPct != null && System.currentTimeMillis() < pendingUntil) {
            return pendingPct / 100f;
        }
        pendingPct = null;
        return menu.getTargetThrottle();
    }

    private void drawBar(GuiGraphics g, int by, float fill01, float marker01, int fillColor) {
        int bx = barLeft(), bw = barW(), bh = barH();
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xFF000000);
        g.fill(bx, by, bx + bw, by + bh, 0xFF1A1A1A);
        int fill = Math.round(bw * Mth.clamp(fill01, 0f, 1f));
        if (fill > 0) g.fill(bx, by, bx + fill, by + bh, fillColor);
        int tx = bx + Math.round(bw * Mth.clamp(marker01, 0f, 1f));
        g.fill(tx - 1, by - 2, tx + 2, by + bh + 2, 0xFFFFCC44);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + W, y + H, 0xF0121820);
        g.fill(x + 1, y + 1, x + W - 1, y + H - 1, 0xF01A2430);
        g.fill(x, y, x + W, y + 18, 0xFF0E141C);

        drawBar(g, thrustTop(), menu.getThrottle(), displayTarget(), 0xFF2E8B57);
        float h01 = (menu.getHorizontalTiltDeg() + 45f) / 90f;
        float v01 = (menu.getVerticalTiltDeg() + 45f) / 90f;
        drawBar(g, hTop(), h01, h01, 0xFF3A6EA5);
        drawBar(g, vTop(), v01, v01, 0xFF6B4C9A);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 8, 6, 0xFFE8F0FF, false);
        String link = menu.isConnected() ? "§a已挂船" : "§c未在船上";
        String over = menu.isOverstressed() ? "  §c应力过载" : "";
        g.drawString(font, link + over, 8, 22, 0xFFAABBCC, false);

        int pctT = Math.round(displayTarget() * 100);
        int pctA = Math.round(menu.getThrottle() * 100);
        g.drawString(font, String.format("推力 %d%%→%d%%  %.0f / %d N",
                pctT, pctA, (float) menu.getDeliveredNewtons(), menu.getMaxNewtons()),
                8, 32, 0xFFCCDDEE, false);
        g.drawString(font, String.format("转速 %.0f RPM  动能 %.0f%%",
                menu.getRpm(), menu.getKineticFactor() * 100f),
                8, 60, 0xFFAABBCC, false);
        g.drawString(font, String.format("水平倾角 %.1f°", menu.getHorizontalTiltDeg()),
                8, 94, 0xFFAABBCC, false);
        g.drawString(font, String.format("垂直倾角 %.1f°", menu.getVerticalTiltDeg()),
                8, 124, 0xFFAABBCC, false);
        g.drawString(font, "底部接轴  侧面红石=推力  飞控=喷气端口", 8, 140, 0xFF778899, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }
}
