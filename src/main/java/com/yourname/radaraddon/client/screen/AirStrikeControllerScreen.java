package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.menu.AirStrikeControllerMenu;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * RTS空袭控制器传统GUI——显示中队状态
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/client/screen/AirStrikeControllerScreen.java
 */
public class AirStrikeControllerScreen extends AbstractContainerScreen<AirStrikeControllerMenu> {

    public AirStrikeControllerScreen(AirStrikeControllerMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 200;
        this.imageHeight = 180;
    }

    @Override
    protected void renderBg(GuiGraphics gui, float partialTick, int mouseX, int mouseY) {
        // 纯色背景，不依赖外部纹理文件
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        gui.fill(this.leftPos, this.topPos, this.leftPos + this.imageWidth, this.topPos + this.imageHeight, 0xDD222222);
        gui.renderOutline(this.leftPos, this.topPos, this.imageWidth, this.imageHeight, 0xFF555555);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gui);
        super.render(gui, mouseX, mouseY, partialTick);
        this.renderTooltip(gui, mouseX, mouseY);

        int x = this.leftPos;
        int y = this.topPos;

        // 标题
        gui.drawCenteredString(this.font, "§l§a空袭指挥", x + this.imageWidth / 2, y + 8, 0xFFFFFF);

        // 状态信息
        int squadronCount = getMenu().getSquadronCount();
        int availableSlots = 6 - squadronCount;

        gui.drawString(this.font, "§7中队: " + squadronCount + "/6", x + 10, y + 35, 0xFFFFFF, false);
        gui.drawString(this.font, "§7可用槽位: " + availableSlots, x + 10, y + 52, 0xAAAAAA, false);

        // 操作提示
        gui.drawString(this.font, "§eShift+右键方块进入RTS视角", x + 10, y + 155, 0xFFFF55, false);
    }

    @Override
    protected void renderLabels(GuiGraphics gui, int mouseX, int mouseY) {
    }
}