package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.menu.OrdinanceEngineMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/**
 * 发动机推力：磷光面板 + 滑块。禁止内部类。
 */
public class OrdinanceEngineScreen extends AbstractContainerScreen<OrdinanceEngineMenu> {

	private OrdinanceTuneSlider mid;
	private OrdinanceTuneSlider term;

	public OrdinanceEngineScreen(OrdinanceEngineMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
		this.imageWidth = 248;
		this.imageHeight = 148;
		this.inventoryLabelY = 1000;
		this.titleLabelY = 1000;
	}

	@Override
	protected void init() {
		super.init();
		int x = leftPos + 14;
		int w = imageWidth - 28;
		mid = addRenderableWidget(new OrdinanceTuneSlider(x, topPos + 78, w, 16, 15, 0xFF3CFF6A, this::clickMid));
		term = addRenderableWidget(new OrdinanceTuneSlider(x, topPos + 114, w, 16, 15, 0xFFE8A830, this::clickTerm));
		syncSliders();
	}

	private void clickMid(int step) {
		click(80 + step);
	}

	private void clickTerm(int step) {
		click(96 + step);
	}

	private void click(int id) {
		if (minecraft != null && minecraft.gameMode != null) {
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
		}
	}

	private void syncSliders() {
		if (mid != null && !mid.dragging()) {
			mid.syncStep(accelToStep(menu.midAccel()));
		}
		if (term != null && !term.dragging()) {
			term.syncStep(accelToStep(menu.termAccel()));
		}
	}

	private static int accelToStep(float a) {
		return Mth.clamp(Math.round((a - 0.25F) / 0.25F), 0, 15);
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
		RadarWorkstationUi.drawGroupBox(g, font, x, y, imageWidth - 20, 48, "THRUST PROFILE");
		float m = menu.midAccel();
		float t = menu.termAccel();
		int gx = x + 10;
		int gy = y + 12;
		int gw = imageWidth - 40;
		int gh = 28;
		g.fill(gx - 1, gy - 1, gx + gw + 1, gy + gh + 1, RadarWorkstationUi.MIL_PHOS_DIM);
		g.fill(gx, gy, gx + gw, gy + gh, 0xFF08140C);
		for (int i = 1; i < 4; i++) {
			int ly = gy + (gh * i) / 4;
			g.fill(gx, ly, gx + gw, ly + 1, 0x331A8038);
		}
		int split = gx + (int) (gw * 0.62F);
		g.fill(split, gy, split + 1, gy + gh, RadarWorkstationUi.MIL_AMBER);
		int n = 48;
		int prevX = gx;
		int prevY = gy + gh - 2;
		for (int i = 0; i <= n; i++) {
			float u = i / (float) n;
			float thrust = u < 0.62F ? m : Mth.lerp((u - 0.62F) / 0.38F, m, t);
			int px = gx + (gw * i) / n;
			int py = gy + gh - 2 - (int) (Mth.clamp(thrust / 4.0F, 0.0F, 1.0F) * (gh - 4));
			int x0 = Math.min(prevX, px);
			int y0 = Math.min(prevY, py);
			int x1 = Math.max(prevX, px) + 1;
			int y1 = Math.max(prevY, py) + 1;
			g.fill(x0, y0, x1, y1, RadarWorkstationUi.MIL_PHOS);
			g.fill(px, py, px + 1, gy + gh - 1, 0x223CFF6A);
			prevX = px;
			prevY = py;
		}
		g.drawString(font, "MID", gx + 2, gy + 2, 0xFF9AD4FF, false);
		g.drawString(font, "TERM", split + 3, gy + 2, RadarWorkstationUi.MIL_AMBER, false);
	}

	@Override
	protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
		g.drawString(font, title, 10, 5, RadarWorkstationUi.MIL_PHOS, false);
		g.drawString(font, Component.translatable("block.radaraddon.ordinance_engine.mid",
				String.format(java.util.Locale.ROOT, "%.2f", menu.midAccel())), 14, 70, 0xFF9AD4FF, false);
		g.drawString(font, Component.translatable("block.radaraddon.ordinance_engine.term",
				String.format(java.util.Locale.ROOT, "%.2f", menu.termAccel())), 14, 106, 0xFFFFB080, false);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		renderBackground(g);
		super.render(g, mouseX, mouseY, partial);
		renderTooltip(g, mouseX, mouseY);
	}
}
