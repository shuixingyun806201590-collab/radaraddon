package com.yourname.radaraddon.bread.client.gui;

import com.yourname.radaraddon.bread.world.inventory.PortableantiairmissilelaunchermodeMenu;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 肩射防空选弹。必须顶层类，禁止内部 record。
 */
public class PortableantiairmissilelaunchermodeScreen extends AbstractContainerScreen<PortableantiairmissilelaunchermodeMenu> {

	public PortableantiairmissilelaunchermodeScreen(PortableantiairmissilelaunchermodeMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
		this.imageWidth = 176;
		this.imageHeight = 120;
		this.inventoryLabelY = 10000;
		this.titleLabelY = 10000;
	}

	@Override
	protected void init() {
		super.init();
		addRenderableWidget(new RadarGuiTheme.PrimaryButton(leftPos + 18, topPos + 48, 140, 20,
				Component.translatable("gui.radaraddon.portableantiairmissilelaunchermode.button_missile_1low_speed"),
				b -> click(PortableantiairmissilelaunchermodeMenu.BTN_MISSILE_1)));
		addRenderableWidget(new RadarGuiTheme.StyledButton(leftPos + 18, topPos + 74, 140, 20,
				Component.translatable("gui.radaraddon.portableantiairmissilelaunchermode.button_missile_2high_speed"),
				b -> click(PortableantiairmissilelaunchermodeMenu.BTN_MISSILE_2)));
	}

	private void click(int id) {
		if (minecraft != null && minecraft.gameMode != null) {
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
		}
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		this.renderBackground(g);
		super.render(g, mx, my, pt);
		this.renderTooltip(g, mx, my);
	}

	@Override
	protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
		RadarWorkstationUi.drawMilFrame(g, leftPos, topPos, imageWidth, imageHeight);
		g.drawCenteredString(font, Component.translatable("item.radaraddon.portableantiairmissilelauncher"),
				leftPos + imageWidth / 2, topPos + 6, RadarWorkstationUi.MIL_PHOS);
		g.drawString(font, Component.translatable("gui.radaraddon.portableantiairmissilelaunchermode.label_mode"),
				leftPos + 18, topPos + 28, RadarWorkstationUi.MIL_MUTED, false);
		String mode = menu.modeText();
		if (mode == null || mode.isEmpty()) {
			mode = "MISSILE 1";
		}
		g.drawString(font, mode, leftPos + 58, topPos + 28, RadarWorkstationUi.MIL_PHOS, false);
	}
}
