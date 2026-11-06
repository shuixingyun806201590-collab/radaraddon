package com.yourname.radaraddon.beampd.client;

import com.yourname.radaraddon.beampd.BeamPdMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** LZ-1 panel. Paint = BeamPdPanel; buttons = vanilla container button clicks (0..3 modes, 4 mobs). Top-level (Screen). */
public class BeamPdScreen extends AbstractContainerScreen<BeamPdMenu> {
    private int hover = -1;

    public BeamPdScreen(BeamPdMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = BeamPdPanel.W;
        this.imageHeight = BeamPdPanel.H;
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        hover = BeamPdPanel.buttonAt(mouseX - leftPos, mouseY - topPos);
        BeamPdPanel.paint(g, font, leftPos, topPos, BeamPdView.of(menu::get), System.currentTimeMillis(), hover);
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
        int i = button == 0 ? BeamPdPanel.buttonAt(mouseX - leftPos, mouseY - topPos) : -1;
        if (i >= 0 && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, i);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
