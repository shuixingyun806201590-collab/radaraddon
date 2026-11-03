package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.menu.OrdinanceTelMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 转台伺服设定。必须顶层类，禁止内部 record。
 */
public class OrdinanceTelScreen extends AbstractContainerScreen<OrdinanceTelMenu> {

	private EditBox targetBox;
	private EditBox speedBox;
	private EditBox minBox;
	private EditBox maxBox;

	public OrdinanceTelScreen(OrdinanceTelMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
		this.imageWidth = 248;
		this.imageHeight = 168;
		this.inventoryLabelY = 10000;
		this.titleLabelY = 10000;
	}

	@Override
	protected void init() {
		super.init();
		targetBox = box(88, 40, String.format("%.1f", menu.targetAngle()));
		speedBox = box(88, 62, String.format("%.1f", menu.slewDps()));
		minBox = box(88, 84, String.format("%.1f", menu.minAngle()));
		maxBox = box(88, 106, String.format("%.1f", menu.maxAngle()));

		addRenderableWidget(new RadarGuiTheme.PrimaryButton(leftPos + 178, topPos + 40, 54, 18,
				Component.translatable("gui.radaraddon.ordinance_tel.apply"), b -> apply()));
		addRenderableWidget(new RadarGuiTheme.StyledButton(leftPos + 14, topPos + 132, 70, 20,
				Component.translatable("gui.radaraddon.ordinance_tel.assemble"),
				b -> click(OrdinanceTelMenu.BTN_ASSEMBLE)));
		addRenderableWidget(new RadarGuiTheme.StyledButton(leftPos + 90, topPos + 132, 70, 20,
				Component.translatable("gui.radaraddon.ordinance_tel.disassemble"),
				b -> click(OrdinanceTelMenu.BTN_DISASSEMBLE)));
		addRenderableWidget(new RadarGuiTheme.StyledButton(leftPos + 166, topPos + 132, 68, 20,
				Component.translatable("gui.radaraddon.ordinance_tel.fire"),
				b -> click(OrdinanceTelMenu.BTN_FIRE)));
	}

	private EditBox box(int x, int y, String value) {
		EditBox box = new EditBox(this.font, this.leftPos + x, this.topPos + y, 80, 16, Component.empty());
		box.setMaxLength(8);
		box.setFilter(s -> s.matches("-?[0-9]*\\.?[0-9]*") || s.isEmpty());
		box.setValue(value);
		this.addRenderableWidget(box);
		return box;
	}

	private void apply() {
		click(OrdinanceTelMenu.packAngle(OrdinanceTelMenu.PACK_TARGET, parse(targetBox, menu.targetAngle())));
		click(OrdinanceTelMenu.packSlew(parse(speedBox, menu.slewDps())));
		click(OrdinanceTelMenu.packAngle(OrdinanceTelMenu.PACK_MIN, parse(minBox, menu.minAngle())));
		click(OrdinanceTelMenu.packAngle(OrdinanceTelMenu.PACK_MAX, parse(maxBox, menu.maxAngle())));
	}

	private static float parse(EditBox box, float fallback) {
		if (box == null) {
			return fallback;
		}
		try {
			return Float.parseFloat(box.getValue());
		} catch (Exception ignored) {
			return fallback;
		}
	}

	private void click(int id) {
		if (minecraft != null && minecraft.gameMode != null) {
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
		}
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		this.renderBackground(g);
		RadarWorkstationUi.drawMilFrame(g, leftPos, topPos, imageWidth, imageHeight);
		boolean boom = menu.boom();
		g.drawCenteredString(font, Component.translatable(boom ? "block.radaraddon.telescopic_boom"
						: menu.luff() ? "block.radaraddon.boom_luff_hinge" : "block.radaraddon.ordinance_tel"),
				leftPos + imageWidth / 2, topPos + 6, RadarWorkstationUi.MIL_PHOS);
		if (boom) {
			// PL-011: the same servo, in blocks
			g.drawString(font, Component.translatable("gui.radaraddon.telescopic_boom.current",
							String.format("%.2f", menu.currentAngle())),
					leftPos + 14, topPos + 22, RadarWorkstationUi.MIL_TEXT, false);
		} else {
			String axis = menu.luff() ? Component.translatable("gui.radaraddon.boom_luff_hinge.axis").getString()
					: menu.yawAxis()
					? Component.translatable("gui.radaraddon.ordinance_tel.axis_yaw").getString()
					: Component.translatable("gui.radaraddon.ordinance_tel.axis_pitch").getString();
			g.drawString(font, Component.translatable("gui.radaraddon.ordinance_tel.current",
							String.format("%.1f", menu.currentAngle()), axis),
					leftPos + 14, topPos + 22, RadarWorkstationUi.MIL_TEXT, false);
		}
		String unit = boom ? "gui.radaraddon.telescopic_boom." : "gui.radaraddon.ordinance_tel.";
		label(g, unit + "target", 14, 44);
		label(g, unit + "speed", 14, 66);
		label(g, unit + "min", 14, 88);
		label(g, unit + "max", 14, 110);
		String st = menu.assembled()
				? Component.translatable("gui.radaraddon.ordinance_tel.assembled").getString()
				: Component.translatable("gui.radaraddon.ordinance_tel.idle").getString();
		g.drawString(font, st, leftPos + 178, topPos + 22, RadarWorkstationUi.MIL_AMBER, false);
		super.render(g, mx, my, pt);
	}

	private void label(GuiGraphics g, String key, int x, int y) {
		g.drawString(font, Component.translatable(key), leftPos + x, topPos + y, RadarWorkstationUi.MIL_MUTED, false);
	}

	@Override
	protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
	}

	@Override
	protected void renderLabels(GuiGraphics g, int mx, int my) {
	}
}
