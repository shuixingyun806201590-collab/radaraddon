package com.yourname.radaraddon.antimissile.client;

import com.yourname.radaraddon.antimissile.SeaRamMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * RAM-1 SeaRAM panel. Paint is SeaRamPanel; a mode button is a vanilla container button click (id = SeaRamMode code),
 * checked on the server by SeaRamMenu.clickMenuButton. No inventory, no slots. Top-level (Screen path).
 */
public class SeaRamScreen extends AbstractContainerScreen<SeaRamMenu> {
    private int hover = -1;

    public SeaRamScreen(SeaRamMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = SeaRamPanel.W;
        this.imageHeight = SeaRamPanel.H;
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    SeaRamView view() {
        return SeaRamView.of(menu::get);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        hover = SeaRamPanel.modeAt(mouseX - leftPos, mouseY - topPos);
        SeaRamPanel.paint(g, font, leftPos, topPos, view(), System.currentTimeMillis(), hover);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int i = button == 0 ? SeaRamPanel.modeAt(mouseX - leftPos, mouseY - topPos) : -1;
        if (i >= 0 && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, i);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
