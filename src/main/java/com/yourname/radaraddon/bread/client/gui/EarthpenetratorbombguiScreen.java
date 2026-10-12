package com.yourname.radaraddon.bread.client.gui;

import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.GuiGraphics;

import com.yourname.radaraddon.bread.world.inventory.EarthpenetratorbombguiMenu;
import com.yourname.radaraddon.bread.procedures.EarthpenetratorbombrangeProcedure;
import com.yourname.radaraddon.bread.network.EarthpenetratorbombguiButtonMessage;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

import java.util.HashMap;

import com.mojang.blaze3d.systems.RenderSystem;

public class EarthpenetratorbombguiScreen extends AbstractContainerScreen<EarthpenetratorbombguiMenu> {
	private final static HashMap<String, Object> guistate = EarthpenetratorbombguiMenu.guistate;
	private final Level world;
	private final int x, y, z;
	private final Player entity;
	Button button_empty;
	Button button_0;
	Button button_empty1;

	public EarthpenetratorbombguiScreen(EarthpenetratorbombguiMenu container, Inventory inventory, Component text) {
		super(container, inventory, text);
		this.world = container.world;
		this.x = container.x;
		this.y = container.y;
		this.z = container.z;
		this.entity = container.entity;
		this.imageWidth = 176;
		this.imageHeight = 166;
	}

	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/screens/earthpenetratorbombgui.png");

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks) {
		this.renderBackground(guiGraphics);
		super.render(guiGraphics, mouseX, mouseY, partialTicks);
		this.renderTooltip(guiGraphics, mouseX, mouseY);
	}

	@Override
	protected void renderBg(GuiGraphics guiGraphics, float partialTicks, int gx, int gy) {
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		guiGraphics.blit(texture, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight, this.imageWidth, this.imageHeight);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 35, this.topPos + 30, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 51, this.topPos + 30, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 67, this.topPos + 30, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 83, this.topPos + 30, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 99, this.topPos + 30, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 115, this.topPos + 30, 0, 0, 16, 16, 16, 16);

		RenderSystem.disableBlend();
	}

	@Override
	public boolean keyPressed(int key, int b, int c) {
		if (key == 256) {
			this.minecraft.player.closeContainer();
			return true;
		}
		return super.keyPressed(key, b, c);
	}

	@Override
	protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {
		guiGraphics.drawString(this.font, Component.translatable("gui.radaraddon.earthpenetratorbombgui.label_depth"), 68, 16, -12829636, false);
		guiGraphics.drawString(this.font, Component.translatable("gui.radaraddon.earthpenetratorbombgui.label_block"), 136, 33, -12829636, false);
		guiGraphics.drawString(this.font,

				EarthpenetratorbombrangeProcedure.execute(world, x, y, z), 38, 33, -1, false);
	}

	@Override
	public void init() {
		super.init();
		button_empty = Button.builder(Component.translatable("gui.radaraddon.earthpenetratorbombgui.button_empty"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new EarthpenetratorbombguiButtonMessage(0, x, y, z));
				EarthpenetratorbombguiButtonMessage.handleButtonAction(entity, 0, x, y, z);
			}
		}).bounds(this.leftPos + 26, this.topPos + 55, 30, 20).build();
		guistate.put("button:button_empty", button_empty);
		this.addRenderableWidget(button_empty);
		button_0 = Button.builder(Component.translatable("gui.radaraddon.earthpenetratorbombgui.button_0"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new EarthpenetratorbombguiButtonMessage(1, x, y, z));
				EarthpenetratorbombguiButtonMessage.handleButtonAction(entity, 1, x, y, z);
			}
		}).bounds(this.leftPos + 68, this.topPos + 55, 30, 20).build();
		guistate.put("button:button_0", button_0);
		this.addRenderableWidget(button_0);
		button_empty1 = Button.builder(Component.translatable("gui.radaraddon.earthpenetratorbombgui.button_empty1"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new EarthpenetratorbombguiButtonMessage(2, x, y, z));
				EarthpenetratorbombguiButtonMessage.handleButtonAction(entity, 2, x, y, z);
			}
		}).bounds(this.leftPos + 110, this.topPos + 55, 30, 20).build();
		guistate.put("button:button_empty1", button_empty1);
		this.addRenderableWidget(button_empty1);
	}
}
