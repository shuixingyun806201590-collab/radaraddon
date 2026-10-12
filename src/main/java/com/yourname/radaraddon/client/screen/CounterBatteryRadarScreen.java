package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.menu.CounterBatteryRadarMenu;
import com.yourname.radaraddon.navalfc.NavalFcBoard;
import com.yourname.radaraddon.network.CbrSyncPacket;
import com.yourname.radaraddon.network.NavalFcActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.TogglePowerPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import com.yourname.radaraddon.network.CbrSyncBattery;

public class CounterBatteryRadarScreen extends AbstractContainerScreen<CounterBatteryRadarMenu> {

    public static CbrSyncPacket last = null;
    private int selected = -1;
    private int plotX, plotY, plotS, listX, listW, bodyY, bodyH;

    public CounterBatteryRadarScreen(CounterBatteryRadarMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.96f, 520, 280);
        this.imageWidth = wh[0];
        this.imageHeight = wh[1];
        super.init();
        int pad = 7;
        bodyY = this.topPos + 22;
        bodyH = this.imageHeight - 48;
        listW = 168;
        listX = this.leftPos + this.imageWidth - pad - listW;
        int plotAvail = listX - this.leftPos - pad - 8;
        plotS = Math.min(plotAvail, bodyH - 2);
        plotX = this.leftPos + pad + Math.max(0, (plotAvail - plotS) / 2);
        plotY = bodyY + Math.max(0, (bodyH - plotS) / 2);

        int by = this.topPos + this.imageHeight - 22;
        this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(this.leftPos + 8, by, 44, 16,
                Component.literal("PWR"), b -> {
                    boolean on = last != null && last.powered;
                    RadarAddonNetwork.sendToServer(new TogglePowerPacket(menu.getBlockPos(), !on));
                }, () -> last != null && last.powered));
        this.addRenderableWidget(new RadarGuiTheme.PrimaryButton(this.leftPos + 56, by, 84, 16,
                Component.literal("TO COMP"), b -> toComp()));
    }

    private void toComp() {
        CbrSyncPacket p = last;
        if (p == null || selected < 0 || selected >= p.batteries.size()) return;
        CbrSyncBattery b = p.batteries.get(selected);
        BlockPos pos = menu.getBlockPos();
        if (b.shipId() != 0L) {
            RadarAddonNetwork.sendToServer(NavalFcActionPacket.ship(pos, NavalFcBoard.SET_CUE_SHIP, (byte) 0, b.shipId()));
        } else {
            RadarAddonNetwork.sendToServer(NavalFcActionPacket.point(pos, NavalFcBoard.SET_CUE_POINT, (byte) 0,
                    new Vec3(b.x(), b.y(), b.z())));
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        CbrSyncPacket p = last;
        if (p != null) {
            int row = bodyY + 16;
            for (int i = 0; i < p.batteries.size(); i++) {
                if (mx >= listX && mx <= listX + listW && my >= row - 1 && my <= row + 28) {
                    selected = i;
                    return true;
                }
                row += 30;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        NavalFcCicPainter.chassis(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
        CbrSyncPacket p = last;
        boolean live = p != null && p.powered && p.antOk;
        String cue = p == null ? "" : (p.footer == null ? "" : p.footer);
        int n = p == null || p.batteries == null ? 0 : p.batteries.size();
        int infl = 0;
        if (p != null && p.tracks != null) infl = p.tracks.size();
        NavalFcCicPainter.masthead(g, this.font, this.leftPos, this.topPos, this.imageWidth,
                "CBR  反炮兵雷达", live ? "LIVE" : "STBY", cue, infl, 8, live);

        if (p == null) {
            g.drawString(this.font, "NO FEED", this.leftPos + 16, bodyY + 20, NavalFcCicPainter.MUTED, false);
            return;
        }
        NavalFcCicPainter.drawCbrPlot(g, this.font, plotX, plotY, plotS, p, selected);
        NavalFcCicPainter.drawCbrTickets(g, this.font, listX, bodyY, listW, bodyH, p, selected);
        if (n == 0 && p.antOk) {
            g.drawString(this.font, "等待敌炮开火", listX + 10, bodyY + 48, NavalFcCicPainter.MUTED, false);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        this.renderBackground(g);
        super.render(g, mx, my, partial);
        this.renderTooltip(g, mx, my);
    }
}
