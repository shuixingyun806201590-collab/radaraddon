package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.aps.ApsMode;
import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.menu.CiwsMenu;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetIffCodePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.List;

/**
 * 近防炮火控台：磷光 CIC + 转管示意 + 弹链/母线动态反馈 + IFF。
 */
public class CiwsScreen extends AbstractContainerScreen<CiwsMenu> {

    private IffXpdrPanel iff;

    public CiwsScreen(CiwsMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 256;
        this.imageHeight = 226;
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        super.init();
        iff = new IffXpdrPanel().create(this.font, this::commitIff);
        this.addRenderableWidget(iff.box);
        this.addRenderableWidget(iff.setBtn);
        this.addRenderableWidget(iff.clrBtn);
        iff.layout(this.leftPos + 104, this.topPos + 4);
        iff.syncFrom(menu.iffCode());
    }

    private void commitIff() {
        if (iff == null) {
            return;
        }
        RadarAddonNetwork.sendToServer(new SetIffCodePacket(menu.getBlockPos(), iff.parseCode()));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (iff != null) {
            iff.syncFrom(menu.iffCode());
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (iff != null && iff.clickDigits(this, mouseX, mouseY)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        RadarGuiTheme.drawWindow(g, x, y, imageWidth, imageHeight);
        RadarGuiTheme.drawTitle(g, font, "PHALANX  CIWS", x, y, imageWidth);
        if (iff != null) {
            iff.draw(g, font, menu.iffCode());
        }

        int st = menu.status();
        boolean firing = (st & 1) != 0;
        boolean bus = (st & 2) != 0;
        boolean firePwr = (st & 4) != 0;
        boolean mag = (st & 8) != 0;
        boolean hold = (st & 16) != 0;
        boolean tgt = (st & 32) != 0;
        boolean beltFlash = (st & 512) != 0;
        boolean vsOn = (st & 2048) != 0;
        ApsMode ecs = ApsMode.fromOrdinal((st >> 6) & 7);
        long t = System.currentTimeMillis();
        float pulse = 0.5f + 0.5f * (float) Math.sin(t / 180.0);

        drawLamps(g, x + 8, y + 22, bus, mag, tgt, firing, hold, ecs, vsOn);

        int azX = x + 8;
        int azY = y + 38;
        int azS = 68;
        drawAzimuthWell(g, azX, azY, azS, menu.yawDeg(), menu.pitchDeg(), tgt, firing, menu.targetDist());

        int gunX = x + 92;
        int gunY = y + 38;
        drawGatling(g, gunX, gunY, 68, firing, menu.fireAge(), bus);

        int busX = x + 170;
        int busY = y + 38;
        drawEnergyBus(g, busX, busY, 76, 68, menu.energy(), menu.energyCap(), menu.demand(), firing, bus);

        drawBelt(g, x + 58, y + 114, 108, 22, menu.magazine(), menu.magazineMax(), firing, beltFlash, mag);
        drawHopperWells(g, x, y, firing || beltFlash);

        int invY = y + CiwsMenu.INV_Y;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int sx = x + CiwsMenu.INV_X + col * 18;
                int sy = invY + row * 18;
                drawSlotWell(g, sx, sy, 0xFF1A2228, 0xFF0C1218);
            }
        }
        for (int col = 0; col < 9; col++) {
            int sx = x + CiwsMenu.INV_X + col * 18;
            int sy = invY + 58;
            drawSlotWell(g, sx, sy, 0xFF1A2228, 0xFF0C1218);
        }

        drawReadouts(g, x + 168, y + 114, firing, tgt, hold, bus, mag, firePwr, pulse);

        if (!bus) {
            RadarGuiTheme.drawStamp(g, font, x + imageWidth / 2, y + 78, "BUS FAIL", RadarGuiTheme.C_WARN, 0);
        } else if (hold) {
            RadarGuiTheme.drawStamp(g, font, x + imageWidth / 2, y + 78, "HOLD", RadarGuiTheme.C_AMBER, 0);
        } else if (!mag && !firing) {
            RadarGuiTheme.drawStamp(g, font, x + 126, y + 78, "BELT EMPTY", RadarGuiTheme.C_AMBER, 0);
        }
    }

    private void drawLamps(GuiGraphics g, int x, int y, boolean bus, boolean mag, boolean tgt,
                           boolean firing, boolean hold, ApsMode ecs, boolean vsOn) {
        int lx = x;
        lx += lamp(g, lx, y, "BUS", bus ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN, bus);
        lx += lamp(g, lx, y, "BELT", mag ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER, mag);
        lx += lamp(g, lx, y, "TRK", tgt ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_MUTED, tgt);
        lx += lamp(g, lx, y, "GUN", firing ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_MUTED, firing);
        lx += lamp(g, lx, y, hold ? "HOLD" : ecs.label(), hold ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_ACCENT, !hold);
        lamp(g, lx, y, "VS", vsOn ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_MUTED, vsOn);
    }

    private int lamp(GuiGraphics g, int x, int y, String text, int color, boolean on) {
        int w = font.width(text) + 16;
        RadarGuiTheme.drawLamp(g, x, y, 8, color, on);
        g.drawString(font, text, x + 10, y, on ? color : RadarGuiTheme.C_MUTED, false);
        return w + 6;
    }

    private void drawAzimuthWell(GuiGraphics g, int x, int y, int size, float yawDeg, float pitchDeg,
                                 boolean tgt, boolean firing, float dist) {
        RadarGuiTheme.drawScopeWell(g, x, y, size);
        int cx = x + size / 2;
        int cy = y + size / 2;
        int r = size / 2 - 6;
        RadarGuiTheme.drawCircle(g, cx, cy, r, 0x553CFF6A);
        RadarGuiTheme.drawCircle(g, cx, cy, r / 2, 0x333CFF6A);
        RadarGuiTheme.drawCompassTicks(g, cx, cy, r, RadarGuiTheme.C_ACCENT, 0x443CFF6A);
        RadarGuiTheme.drawCompassRose(g, font, cx, cy, r - 2);

        // MC yaw 0 = south; GUI 0° = up = north → screen angle = yaw + 180
        double a = Math.toRadians(yawDeg + 180.0);
        int gx = cx + (int) (Math.sin(a) * (r - 10));
        int gy = cy - (int) (Math.cos(a) * (r - 10));
        int col = firing ? RadarGuiTheme.C_WARN : (tgt ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_ACCENT);
        RadarGuiTheme.drawLine(g, cx, cy, gx, gy, col);
        RadarGuiTheme.drawLine(g, cx + 1, cy, gx + 1, gy, 0x663CFF6A);
        g.fill(gx - 2, gy - 2, gx + 3, gy + 3, col);
        if (tgt) {
            RadarGuiTheme.drawPulseRings(g, gx, gy, 3, col, System.currentTimeMillis());
            RadarGuiTheme.drawCornerBox(g, gx, gy, 10, 3, 1, col);
        }
        RadarGuiTheme.drawOwnship(g, cx, cy, RadarGuiTheme.C_TEXT);

        drawPitchLadder(g, x + size - 15, y + 6, size - 20, pitchDeg);
        String az = String.format("AZ %03.0f", (yawDeg + 360f) % 360f);
        g.drawString(font, az, x + 4, y + size - 11, RadarGuiTheme.C_TEXT, false);
        if (tgt && dist > 0) {
            g.drawString(font, String.format("%.0fm", dist), x + 4, y + 3, RadarGuiTheme.C_AMBER, false);
        }
    }

    private void drawPitchLadder(GuiGraphics g, int x, int y, int h, float pitchDeg) {
        g.fill(x, y, x + 14, y + h, 0xAA050C08);
        RadarGuiTheme.drawBorder(g, x, y, 14, h, 0x443CFF6A);
        float t = Mth.clamp((pitchDeg + 85f) / 120f, 0f, 1f);
        int py = y + h - 3 - (int) ((h - 6) * t);
        g.fill(x + 1, py, x + 13, py + 2, RadarGuiTheme.C_AMBER);
        g.drawString(font, String.format("%+02.0f", pitchDeg), x - 1, y + h + 1, RadarGuiTheme.C_MUTED, false);
    }

    private void drawGatling(GuiGraphics g, int x, int y, int size, boolean firing, int fireAge, boolean bus) {
        RadarGuiTheme.drawFloatingWell(g, x, y, size, firing);
        int cx = x + size / 2;
        int cy = y + size / 2;
        int r = 22;
        RadarGuiTheme.drawCircleThick(g, cx, cy, r + 8, firing ? 0xAAFF6040 : 0x553CFF6A);
        RadarGuiTheme.drawCircle(g, cx, cy, 6, 0xFF1A2228);
        float spin = firing ? fireAge * 28f : fireAge * 4f;
        long t = System.currentTimeMillis();
        if (firing) spin += (t % 90) * 0.4f;
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(spin + i * 60.0);
            int x0 = cx + (int) (Math.cos(a) * 7);
            int y0 = cy + (int) (Math.sin(a) * 7);
            int x1 = cx + (int) (Math.cos(a) * (r + 2));
            int y1 = cy + (int) (Math.sin(a) * (r + 2));
            int c = firing ? 0xFFFFE8A0 : (bus ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED);
            RadarGuiTheme.drawLine(g, x0, y0, x1, y1, c);
            g.fill(x1 - 1, y1 - 1, x1 + 2, y1 + 2, c);
        }
        if (firing) {
            int flash = 4 + (fireAge & 3);
            g.fill(cx - flash, cy - flash, cx + flash, cy + flash, 0xAAFFE8A0);
            RadarGuiTheme.drawPulseRings(g, cx, cy, r, 0xFFFF6040, t);
        }
        String rpm = firing ? "1200 RPM" : (bus ? "IDLE" : "DEAD");
        int rc = firing ? RadarGuiTheme.C_WARN : (bus ? RadarGuiTheme.C_MUTED : RadarGuiTheme.C_WARN);
        g.drawString(font, rpm, cx - font.width(rpm) / 2, y + size - 12, rc, false);
        g.drawString(font, "GATLING", cx - font.width("GATLING") / 2, y + 3, RadarGuiTheme.C_MUTED, false);
    }

    private void drawEnergyBus(GuiGraphics g, int x, int y, int w, int h, int energy, int cap,
                               int demand, boolean firing, boolean bus) {
        RadarGuiTheme.drawInsetPanel(g, x, y, w, h);
        g.drawString(font, "BUS", x + 6, y + 4, RadarGuiTheme.C_MUTED, false);
        int barX = x + 8;
        int barY = y + 16;
        int barW = 12;
        int barH = h - 36;
        g.fill(barX, barY, barX + barW, barY + barH, 0xFF0C141C);
        RadarGuiTheme.drawBorder(g, barX, barY, barW, barH, 0x662A6078);
        float p = cap <= 0 ? 0f : Mth.clamp(energy / (float) cap, 0f, 1f);
        int fillH = (int) (barH * p);
        int fillCol = firing ? 0xFFFF6040 : (p < 0.18f ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT);
        if (fillH > 0) {
            g.fillGradient(barX + 1, barY + barH - fillH, barX + barW - 1, barY + barH - 1,
                    fillCol, 0xFF145828);
            g.fill(barX + 1, barY + barH - fillH, barX + 3, barY + barH - 1, 0x66FFFFFF);
        }
        long t = System.currentTimeMillis();
        if (bus && fillH > 4) {
            int spark = (int) ((t / (firing ? 18 : 40)) % Math.max(1, fillH));
            int sy = barY + barH - 1 - spark;
            g.fill(barX + 1, sy - 1, barX + barW - 1, sy + 1, 0xCCFFFFFF);
        }
        int segs = 12;
        for (int i = 1; i < segs; i++) {
            int ly = barY + (barH * i) / segs;
            g.fill(barX, ly, barX + barW, ly + 1, 0x33000000);
        }
        String fe = formatFe(energy);
        g.drawString(font, fe, x + 24, y + 18, fillCol, false);
        g.drawString(font, formatFe(cap), x + 24, y + 30, RadarGuiTheme.C_MUTED, false);
        String dr = demand > 0 ? demand + " FE/t" : "0 FE/t";
        g.drawString(font, dr, x + 24, y + 48, demand >= CiwsBlockEntity.ENERGY_FIRE
                ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_AMBER, false);
        g.drawString(font, "DRAW", x + 24, y + 58, RadarGuiTheme.C_MUTED, false);
    }

    private static String formatFe(int v) {
        if (v >= 10_000) return String.format("%.0fkFE", v / 1000.0);
        return v + "FE";
    }

    private void drawBelt(GuiGraphics g, int x, int y, int w, int h, int mag, int max,
                          boolean firing, boolean flash, boolean magOk) {
        RadarGuiTheme.drawInsetPanel(g, x, y, w, h);
        g.drawString(font, "BELT", x + 4, y + 2, RadarGuiTheme.C_MUTED, false);
        int barX = x + 32;
        int barY = y + 7;
        int barW = Math.max(24, w - 68);
        float p = max <= 0 ? 0f : mag / (float) max;
        int col = magOk ? (firing ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_ACCENT) : RadarGuiTheme.C_WARN;
        RadarGuiTheme.drawProgressBar(g, barX, barY, barW, 8, col, p);
        long t = System.currentTimeMillis();
        int chev = (int) ((t / (firing ? 30 : 90)) % 10);
        if (firing || flash) {
            for (int i = 0; i < 8; i++) {
                int cx = barX + 4 + ((i * 12 + chev * 2) % Math.max(8, barW - 8));
                g.fill(cx, barY + 1, cx + 6, barY + 2, 0x88FFFFFF);
                g.fill(cx + 6, barY + 2, cx + 8, barY + 6, 0x44FFFFFF);
            }
        }
        String n = mag + "/" + max;
        g.drawString(font, n, x + w - 40, y + 7, col, false);
        if (flash) {
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x33E8A830);
        }
    }

    private void drawHopperWells(GuiGraphics g, int x, int y, boolean hot) {
        int ix = x + CiwsMenu.SLOT_IRON_X;
        int iy = y + CiwsMenu.SLOT_IRON_Y;
        int px = x + CiwsMenu.SLOT_POWDER_X;
        int py = y + CiwsMenu.SLOT_POWDER_Y;
        int edge = hot ? RadarGuiTheme.C_AMBER : 0xFF1A2228;
        drawSlotWell(g, ix, iy, edge, 0xFF0C1218);
        drawSlotWell(g, px, py, edge, 0xFF0C1218);
        if (!menu.getSlot(0).hasItem()) {
            g.renderItem(new ItemStack(Items.IRON_BLOCK), ix, iy);
            g.fill(ix, iy, ix + 16, iy + 16, 0xAA0C1218);
        }
        if (!menu.getSlot(1).hasItem()) {
            g.renderItem(new ItemStack(Items.GUNPOWDER), px, py);
            g.fill(px, py, px + 16, py + 16, 0xAA0C1218);
        }
    }

    private static void drawSlotWell(GuiGraphics g, int sx, int sy, int edge, int inner) {
        g.fill(sx - 1, sy - 1, sx + 17, sy + 17, edge);
        g.fill(sx, sy, sx + 16, sy + 16, inner);
    }

    private void drawReadouts(GuiGraphics g, int x, int y, boolean firing, boolean tgt, boolean hold,
                              boolean bus, boolean mag, boolean firePwr, float pulse) {
        String mode;
        int col;
        if (hold) {
            mode = "SAFE HOLD";
            col = RadarGuiTheme.C_AMBER;
        } else if (!bus) {
            mode = "NO POWER";
            col = RadarGuiTheme.C_WARN;
        } else if (firing) {
            mode = "ENGAGE";
            col = RadarGuiTheme.C_WARN;
        } else if (tgt) {
            mode = firePwr && mag ? "TRACK" : "TRACK / HOLD FIRE";
            col = RadarGuiTheme.C_AMBER;
        } else {
            mode = mag ? "SEARCH" : "SEARCH / DRY";
            col = RadarGuiTheme.C_TEXT;
        }
        g.drawString(font, mode, x, y + 2, col, false);
        String load = "Fe+GP → " + CiwsBlockEntity.ROUNDS_PER_BELT + "rd";
        g.drawString(font, load, x, y + 12, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "AIR 125m", x, y + 22, RadarGuiTheme.C_MUTED, false);
        int iff = menu.iffCode();
        g.drawString(font, iff > 0 ? String.format("IFF %04d", iff) : "IFF ----", x, y + 32,
                iff > 0 ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_MUTED, false);
        if (firing) {
            int a = (int) (0x40 + 0x50 * pulse) << 24;
            g.fill(x, y + 42, x + 78, y + 43, a | 0xFF6040);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);

        int x = leftPos;
        int y = topPos;
        if (mouseX >= x + 170 && mouseX <= x + 246 && mouseY >= y + 38 && mouseY <= y + 110) {
            g.renderComponentTooltip(font, List.of(
                    Component.literal("母线 " + menu.energy() + " / " + menu.energyCap() + " FE"),
                    Component.literal("待机/锁定 " + CiwsBlockEntity.ENERGY_STANDBY
                            + " · 开火 " + CiwsBlockEntity.ENERGY_FIRE + " FE/t")
            ), mouseX, mouseY);
        } else if (mouseX >= x + 58 && mouseX <= x + 166 && mouseY >= y + 114 && mouseY <= y + 136) {
            g.renderComponentTooltip(font, List.of(
                    Component.literal("弹链 " + menu.magazine() + " / " + menu.magazineMax()),
                    Component.literal("铁块 + 火药 → " + CiwsBlockEntity.ROUNDS_PER_BELT + " 发"),
                    Component.literal("机械臂可装填")
            ), mouseX, mouseY);
        }
    }
}
