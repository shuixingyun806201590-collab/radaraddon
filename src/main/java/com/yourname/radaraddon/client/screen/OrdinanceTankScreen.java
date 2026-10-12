package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.menu.OrdinanceTankMenu;
import com.yourname.radaraddon.ordnance.OrdinanceBuild;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/**
 * 油箱配比：磷光面板 + 滑块。禁止内部类。
 */
public class OrdinanceTankScreen extends AbstractContainerScreen<OrdinanceTankMenu> {

	private OrdinanceTuneSlider diesel;
	private OrdinanceTuneSlider he;

	public OrdinanceTankScreen(OrdinanceTankMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
		this.imageWidth = 248;
		this.imageHeight = 168;
		this.inventoryLabelY = 1000;
		this.titleLabelY = 1000;
	}

	@Override
	protected void init() {
		super.init();
		int x = leftPos + 14;
		int y = topPos + 86;
		int w = imageWidth - 28;
		diesel = addRenderableWidget(new OrdinanceTuneSlider(x, y, w, 16, 20, 0xFF3AA0E8, this::clickDiesel));
		he = addRenderableWidget(new OrdinanceTuneSlider(x, y + 38, w, 16, 20, 0xFFE07040, this::clickHe));
		syncSliders();
	}

	private void clickDiesel(int step) {
		click(step);
	}

	private void clickHe(int step) {
		click(40 + step);
	}

	private void click(int id) {
		if (minecraft != null && minecraft.gameMode != null) {
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
		}
	}

	private void syncSliders() {
		if (diesel != null && !diesel.dragging()) {
			diesel.syncStep(Mth.clamp(menu.dieselQuota() / 500, 0, 20));
		}
		if (he != null && !he.dragging()) {
			he.syncStep(Mth.clamp(menu.heQuota() / 500, 0, 20));
		}
	}

	@Override
	protected void containerTick() {
		syncSliders();
	}

	@Override
	protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
		RadarWorkstationUi.drawMilFrame(g, leftPos, topPos, imageWidth, imageHeight);
		for (int i = 18; i < imageHeight - 2; i += 3) {
			g.fill(leftPos + 2, topPos + i, leftPos + imageWidth - 2, topPos + i + 1, 0x123CFF6A);
		}
		int x = leftPos + 10;
		int y = topPos + 20;
		RadarWorkstationUi.drawGroupBox(g, font, x, y, imageWidth - 20, 68, "LOADOUT");
		int cap = OrdinanceBuild.TANK_CAP;
		int d = Mth.clamp(menu.dieselQuota(), 0, cap);
		int h = Mth.clamp(menu.heQuota(), 0, cap);
		int filled = Mth.clamp(menu.dieselFilled(), 0, Math.max(1, d));
		int barX = x + 8;
		int barY = y + 14;
		int barW = imageWidth - 36;
		int barH = 16;
		g.fill(barX - 1, barY - 1, barX + barW + 1, barY + barH + 1, RadarWorkstationUi.MIL_PHOS_DIM);
		g.fill(barX, barY, barX + barW, barY + barH, 0xFF08140C);
		int dw = (int) Math.round(barW * (d / (double) cap));
		int hw = (int) Math.round(barW * (h / (double) cap));
		g.fill(barX, barY, barX + dw, barY + barH, 0xFF1A5A88);
		g.fill(barX + dw, barY, barX + dw + hw, barY + barH, 0xFF8A3A18);
		if (d > 0) {
			int fw = (int) Math.round(dw * (filled / (double) Math.max(1, d)));
			g.fill(barX, barY + 3, barX + fw, barY + barH - 3, 0xFF3AA0E8);
			for (int t = 1; t < 5; t++) {
				int tx = barX + (dw * t) / 5;
				g.fill(tx, barY + 2, tx + 1, barY + barH - 2, 0x6620C0FF);
			}
		}
		for (int t = 1; t < 10; t++) {
			int tx = barX + (barW * t) / 10;
			g.fill(tx, barY, tx + 1, barY + 3, RadarWorkstationUi.MIL_PHOS_DIM);
		}
		int range = d <= 0 ? 20000 : Math.min(20000, (int) Math.round(filled * OrdinanceBuild.RANGE_PER_FUEL));
		int dPct = (int) Math.round(100.0 * d / cap);
		int hPct = (int) Math.round(100.0 * h / cap);
		g.drawString(font, Component.translatable("block.radaraddon.ordinance_tank.split", dPct, hPct),
				barX, barY + 20, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(font, Component.translatable("block.radaraddon.ordinance_tank.range", range),
				barX + 118, barY + 20, RadarWorkstationUi.MIL_PHOS, false);
		g.drawString(font, Component.translatable("block.radaraddon.ordinance_tank.live", filled, d),
				barX, barY + 32, RadarWorkstationUi.MIL_PHOS, false);
		if (!menu.configured()) {
			g.drawString(font, Component.translatable("block.radaraddon.ordinance_tank.legacy"),
					barX, barY + 44, RadarWorkstationUi.MIL_AMBER, false);
		}
	}

	@Override
	protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
		g.drawString(font, title, 10, 5, RadarWorkstationUi.MIL_PHOS, false);
		g.drawString(font, Component.translatable("block.radaraddon.ordinance_tank.diesel",
				menu.dieselQuota(), menu.dieselFilled()), 14, 78, 0xFF9AD4FF, false);
		g.drawString(font, Component.translatable("block.radaraddon.ordinance_tank.he", menu.heQuota()),
				14, 116, 0xFFFFB080, false);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		renderBackground(g);
		super.render(g, mouseX, mouseY, partial);
		renderTooltip(g, mouseX, mouseY);
	}
}
