package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.client.screen.AntennaBindPanel;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.console.ConsoleCoreMenu;
import com.yourname.radaraddon.console.ConsoleMembers;
import com.yourname.radaraddon.network.AntennaDirectoryPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 核心面板（TK-007 1.3）：天线页（与搜索/火控/机载同一套 {@link AntennaBindPanel}）+ 诊断文本。
 * 不含任何雷达操作（用户拍板 5：不保留旧窗口入口）。模板按钮归 D6。
 */
public class ConsoleCoreScreen extends AbstractContainerScreen<ConsoleCoreMenu> {

    private static final int W = 236;
    private static final int H = 196;
    private static final int DIAG_H = 52;

    private AntennaBindPanel ant;

    public ConsoleCoreScreen(ConsoleCoreMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = W;
        this.imageHeight = H;
    }

    @Override
    protected void init() {
        super.init();
        ant = new AntennaBindPanel(this.font, menu.getBlockPos());
        addRenderableWidget(ant.input);
        addRenderableWidget(ant.set);
        addRenderableWidget(ant.share);
        addRenderableWidget(ant.excl);
        ant.layout(leftPos + 6, topPos + 18 + DIAG_H, W - 12);
        ant.setVisible(true);
    }

    public void updateAntennaDirectory(AntennaDirectoryPacket pkt) {
        if (ant != null) ant.update(pkt);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        g.fill(leftPos, topPos, leftPos + W, topPos + H, RadarWorkstationUi.MIL_BG);
        g.fill(leftPos + 1, topPos + 1, leftPos + W - 1, topPos + 14, RadarWorkstationUi.MIL_PANEL);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 6, 4, RadarWorkstationUi.MIL_PHOS, false);
        int y = 18;
        line(g, y, Component.translatable("console.radaraddon.diag_members",
                menu.panels, ConsoleMembers.MAX_PANELS, menu.frames, ConsoleMembers.MAX_FRAMES),
                RadarWorkstationUi.MIL_TEXT);
        line(g, y + 11, Component.translatable("console.radaraddon.diag_cables", menu.cables),
                RadarWorkstationUi.MIL_TEXT);
        line(g, y + 22, Component.translatable(menu.hasLayout
                        ? "console.radaraddon.diag_layout_yes" : "console.radaraddon.diag_layout_no"),
                RadarWorkstationUi.MIL_MUTED);
        if (menu.conflict) {
            line(g, y + 33, Component.translatable("console.limit.core"), RadarWorkstationUi.MIL_WARN);
        }
    }

    private void line(GuiGraphics g, int y, Component c, int color) {
        g.drawString(font, font.plainSubstrByWidth(c.getString(), W - 12), 6, y, color, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        super.render(g, mx, my, partial);
        if (ant != null) ant.draw(g, font, topPos + H - 6);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (ant != null && ant.click(mx, my, button, topPos + H - 6)) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        // 输入呼号时 E 不关界面
        if (ant != null && ant.input.isFocused() && key != 256) return ant.input.keyPressed(key, scan, mods);
        return super.keyPressed(key, scan, mods);
    }
}
