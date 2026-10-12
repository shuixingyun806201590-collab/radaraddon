package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.HangarBlockEntity;
import com.yourname.radaraddon.menu.HangarMenu;
import com.yourname.radaraddon.network.HangarResourcePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 机库GUI——显示资源状态+空间检测+补充资源+组建中队按钮
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/client/screen/HangarScreen.java
 */
public class HangarScreen extends AbstractContainerScreen<HangarMenu> {

    private Button refillButton;
    private Button createSquadronButton;

    public HangarScreen(HangarMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 200;
        this.imageHeight = 240;
    }

    @Override
    protected void init() {
        super.init();

        // 补充资源按钮
        refillButton = Button.builder(
                Component.literal("§a补充资源"),
                btn -> RadarAddonNetwork.sendToServer(
                        new HangarResourcePacket(getMenu().getBlockPos())
                )
        ).bounds(this.leftPos + 50, this.topPos + 135, 100, 20).build();

        // 组建中队已停用 → 引导去新系统
        createSquadronButton = Button.builder(
                Component.literal("§7已停用→用航母指挥台"),
                btn -> {}
        ).bounds(this.leftPos + 50, this.topPos + 160, 100, 20).build();
        createSquadronButton.active = false;

        this.addRenderableWidget(refillButton);
        this.addRenderableWidget(createSquadronButton);
    }

    @Override
    protected void renderBg(GuiGraphics gui, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        gui.fill(x, y, x + this.imageWidth, y + this.imageHeight, 0xDD111111);
        gui.renderOutline(x, y, this.imageWidth, this.imageHeight, 0xFF666666);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gui);
        super.render(gui, mouseX, mouseY, partialTick);
        this.renderTooltip(gui, mouseX, mouseY);

        int x = this.leftPos;
        int y = this.topPos;

        gui.drawCenteredString(this.font, "§l飞机机库", x + this.imageWidth / 2, y + 6, 0xFFFFFF);

        // 空间状态
        boolean spaceOk = getMenu().isSpaceValid();
        gui.drawString(this.font,
                spaceOk ? "§a机库空间: 有效 (15×8×4)" : "§c机库空间: 无效/存在阻挡",
                x + 10, y + 28, 0xFFFFFF, false);

        // 资源数量
        int planes = getMenu().getPlaneCount();
        int fuel = getMenu().getFuelCount();
        int ammo = getMenu().getAmmoCount();

        gui.drawString(this.font,
                "§f飞机(白): " + planes + "/" + HangarBlockEntity.PLANES_WOOL_COUNT,
                x + 10, y + 48, 0xFFFFFF, false);
        gui.drawString(this.font,
                "§8燃料(黑): " + fuel + "/" + HangarBlockEntity.FUEL_WOOL_COUNT,
                x + 10, y + 62, 0xFFFFFF, false);
        gui.drawString(this.font,
                "§e弹药(黄): " + ammo + "/" + HangarBlockEntity.AMMO_WOOL_COUNT,
                x + 10, y + 76, 0xFFFFFF, false);

        // 准备状态
        boolean ready = getMenu().isReadyForLaunch();
        boolean hasSquadron = getMenu().hasBoundSquadron();

        gui.drawString(this.font,
                ready ? "§a✔ 满足起飞条件" : "§c✘ 资源不足/空间无效",
                x + 10, y + 96, 0xFFFFFF, false);

        // 绑定状态
        gui.drawString(this.font,
                hasSquadron ? "§e旧中队仍存档（不再驱动）" : "§7请用航母指挥台 / 飞机库坞",
                x + 10, y + 110, 0xFFFFFF, false);

        // 提示
        gui.drawString(this.font, "§7羊毛中队演出已停用", x + 10, y + 205, 0xAAAAAA, false);
        gui.drawString(this.font, "§7Shift+右键方块: 检测空间", x + 10, y + 220, 0xAAAAAA, false);
    }

    @Override
    protected void renderLabels(GuiGraphics gui, int mouseX, int mouseY) {
    }
}
