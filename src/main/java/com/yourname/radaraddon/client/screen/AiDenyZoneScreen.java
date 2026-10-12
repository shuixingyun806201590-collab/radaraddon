package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.menu.AiDenyZoneMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class AiDenyZoneScreen extends AbstractContainerScreen<AiDenyZoneMenu> {

	private EditBox radiusBox;
	private Button toggleBtn;

	public AiDenyZoneScreen(AiDenyZoneMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
		this.imageWidth = 220;
		this.imageHeight = 120;
		this.inventoryLabelY = 10000;
		this.titleLabelY = 10000;
	}

	@Override
	protected void init() {
		super.init();
		radiusBox = new EditBox(this.font, this.leftPos + 88, this.topPos + 38, 70, 18, Component.literal(""));
		radiusBox.setMaxLength(4);
		radiusBox.setFilter(s -> s.matches("[0-9]*") || s.isEmpty());
		radiusBox.setValue(String.valueOf(menu.getRadius()));
		this.addRenderableWidget(radiusBox);

		this.addRenderableWidget(Button.builder(Component.translatable("gui.radaraddon.ai_deny_zone.apply"), btn -> {
			try {
				int r = Integer.parseInt(radiusBox.getValue());
				if (r < 1) return;
				this.minecraft.gameMode.handleInventoryButtonClick(menu.containerId, r);
			} catch (Exception ignored) {}
		}).bounds(this.leftPos + 164, this.topPos + 36, 40, 20).build());

		toggleBtn = Button.builder(toggleLabel(), btn -> {
			this.minecraft.gameMode.handleInventoryButtonClick(menu.containerId, AiDenyZoneMenu.BTN_TOGGLE);
			btn.setMessage(toggleLabel());
		}).bounds(this.leftPos + 20, this.topPos + 70, 180, 22).build();
		this.addRenderableWidget(toggleBtn);
	}

	private Component toggleLabel() {
		return menu.isEnabled()
				? Component.translatable("gui.radaraddon.ai_deny_zone.on")
				: Component.translatable("gui.radaraddon.ai_deny_zone.off");
	}

	@Override
	public void containerTick() {
		super.containerTick();
		if (toggleBtn != null) {
			toggleBtn.setMessage(toggleLabel());
		}
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		this.renderBackground(g);
		g.fill(this.leftPos, this.topPos, this.leftPos + imageWidth, this.topPos + imageHeight, 0xDD111111);
		g.drawCenteredString(this.font, Component.translatable("block.radaraddon.ai_deny_zone"),
				this.leftPos + imageWidth / 2, this.topPos + 10, 0x7EC8E3);
		g.drawString(this.font, Component.translatable("gui.radaraddon.ai_deny_zone.radius"),
				this.leftPos + 20, this.topPos + 42, 0xAAAAAA, false);
		super.render(g, mx, my, pt);
	}

	@Override
	protected void renderBg(GuiGraphics g, float pt, int mx, int my) {}

	@Override
	protected void renderLabels(GuiGraphics g, int mx, int my) {}
}
