package com.yourname.radaraddon.bread.client.gui;

import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.GuiGraphics;

import com.yourname.radaraddon.bread.world.inventory.Rackcontrolterminalgui1newMenu;
import com.yourname.radaraddon.bread.procedures.RackcontrolterminalblockorderProcedure;
import com.yourname.radaraddon.bread.procedures.RackcontrolterminalblocknameProcedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalblockname9Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalblockname8Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalblockname7Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalblockname6Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalblockname5Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalblockname4Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalblockname3Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalblockname2Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalblockname1Procedure;
import com.yourname.radaraddon.bread.procedures.RackcontrolterminalblockZProcedure;
import com.yourname.radaraddon.bread.procedures.RackcontrolterminalblockYProcedure;
import com.yourname.radaraddon.bread.procedures.RackcontrolterminalblockXProcedure;
import com.yourname.radaraddon.bread.network.Rackcontrolterminalgui1newButtonMessage;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

import java.util.HashMap;

import com.mojang.blaze3d.systems.RenderSystem;

public class Rackcontrolterminalgui1newScreen extends AbstractContainerScreen<Rackcontrolterminalgui1newMenu> {
	private final static HashMap<String, Object> guistate = Rackcontrolterminalgui1newMenu.guistate;
	private final Level world;
	private final int x, y, z;
	private final Player entity;
	Button button_empty6;
	Button button_empty7;
	Button button_empty;
	Button button_empty2;
	Button button_empty3;
	Button button_empty1;
	Button button_empty4;
	Button button_empty5;
	Button button_empty8;
	Button button_empty9;
	Button button_reset;
	Button button_reset1;

	public Rackcontrolterminalgui1newScreen(Rackcontrolterminalgui1newMenu container, Inventory inventory, Component text) {
		super(container, inventory, text);
		this.world = container.world;
		this.x = container.x;
		this.y = container.y;
		this.z = container.z;
		this.entity = container.entity;
		this.imageWidth = 350;
		this.imageHeight = 200;
	}

	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/screens/rackcontrolterminalgui_1new.png");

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

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 39, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 55, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 71, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 87, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 103, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 39, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 55, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 71, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 87, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 103, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 39, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 55, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 71, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 87, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 103, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 39, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 55, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 71, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 87, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 103, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 39, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 55, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 71, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 87, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 103, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 32, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 48, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 64, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 80, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 113, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 129, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 145, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 161, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 197, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 213, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 229, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 245, this.topPos + 23, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 163, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 179, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 195, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 211, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 227, this.topPos + 47, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 163, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 179, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 195, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 211, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 227, this.topPos + 74, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 163, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 179, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 195, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 211, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 227, this.topPos + 101, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 163, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 179, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 195, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 211, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 227, this.topPos + 128, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 163, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 179, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 195, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 211, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 227, this.topPos + 157, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 279, this.topPos + 73, 0, 0, 16, 16, 16, 16);

		guiGraphics.blit(new ResourceLocation("radaraddon:textures/screens/hei_se_bei_jing_.png"), this.leftPos + 295, this.topPos + 73, 0, 0, 16, 16, 16, 16);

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
		guiGraphics.drawString(this.font,

				RackcontrolterminalblocknameProcedure.execute(world, x, y, z), 40, 51, -1, false);
		guiGraphics.drawString(this.font,

				Rackcontrolterminalblockname1Procedure.execute(world, x, y, z), 40, 78, -1, false);
		guiGraphics.drawString(this.font,

				Rackcontrolterminalblockname2Procedure.execute(world, x, y, z), 39, 105, -1, false);
		guiGraphics.drawString(this.font,

				Rackcontrolterminalblockname3Procedure.execute(world, x, y, z), 40, 132, -1, false);
		guiGraphics.drawString(this.font,

				Rackcontrolterminalblockname4Procedure.execute(world, x, y, z), 40, 161, -1, false);
		guiGraphics.drawString(this.font, Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.label_x"), 20, 26, -12829636, false);
		guiGraphics.drawString(this.font, Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.label_y"), 102, 26, -12829636, false);
		guiGraphics.drawString(this.font, Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.label_z"), 184, 26, -12829636, false);
		guiGraphics.drawString(this.font, Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.label_serial_number"), 264, 59, -12829636, false);
		guiGraphics.drawString(this.font, Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.label_coordinate"), 14, 8, -12829636, false);
		guiGraphics.drawString(this.font,

				Rackcontrolterminalblockname5Procedure.execute(world, x, y, z), 164, 51, -1, false);
		guiGraphics.drawString(this.font,

				Rackcontrolterminalblockname6Procedure.execute(world, x, y, z), 164, 78, -1, false);
		guiGraphics.drawString(this.font,

				Rackcontrolterminalblockname7Procedure.execute(world, x, y, z), 164, 105, -1, false);
		guiGraphics.drawString(this.font,

				Rackcontrolterminalblockname8Procedure.execute(world, x, y, z), 164, 132, -1, false);
		guiGraphics.drawString(this.font,

				Rackcontrolterminalblockname9Procedure.execute(world, x, y, z), 164, 161, -1, false);
		guiGraphics.drawString(this.font,

				RackcontrolterminalblockXProcedure.execute(world, x, y, z), 33, 27, -1, false);
		guiGraphics.drawString(this.font,

				RackcontrolterminalblockYProcedure.execute(world, x, y, z), 114, 27, -1, false);
		guiGraphics.drawString(this.font,

				RackcontrolterminalblockZProcedure.execute(world, x, y, z), 198, 27, -1, false);
		guiGraphics.drawString(this.font,

				RackcontrolterminalblockorderProcedure.execute(world, x, y, z), 280, 77, -1, false);
	}

	@Override
	public void init() {
		super.init();
		button_empty6 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty6"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(0, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 0, x, y, z);
			}
		}).bounds(this.leftPos + 9, this.topPos + 45, 25, 20).build();
		guistate.put("button:button_empty6", button_empty6);
		this.addRenderableWidget(button_empty6);
		button_empty7 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty7"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(1, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 1, x, y, z);
			}
		}).bounds(this.leftPos + 9, this.topPos + 72, 25, 20).build();
		guistate.put("button:button_empty7", button_empty7);
		this.addRenderableWidget(button_empty7);
		button_empty = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(2, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 2, x, y, z);
			}
		}).bounds(this.leftPos + 9, this.topPos + 99, 25, 20).build();
		guistate.put("button:button_empty", button_empty);
		this.addRenderableWidget(button_empty);
		button_empty2 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty2"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(3, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 3, x, y, z);
			}
		}).bounds(this.leftPos + 9, this.topPos + 126, 25, 20).build();
		guistate.put("button:button_empty2", button_empty2);
		this.addRenderableWidget(button_empty2);
		button_empty3 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty3"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(4, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 4, x, y, z);
			}
		}).bounds(this.leftPos + 9, this.topPos + 155, 25, 20).build();
		guistate.put("button:button_empty3", button_empty3);
		this.addRenderableWidget(button_empty3);
		button_empty1 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty1"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(5, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 5, x, y, z);
			}
		}).bounds(this.leftPos + 132, this.topPos + 45, 25, 20).build();
		guistate.put("button:button_empty1", button_empty1);
		this.addRenderableWidget(button_empty1);
		button_empty4 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty4"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(6, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 6, x, y, z);
			}
		}).bounds(this.leftPos + 132, this.topPos + 72, 25, 20).build();
		guistate.put("button:button_empty4", button_empty4);
		this.addRenderableWidget(button_empty4);
		button_empty5 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty5"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(7, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 7, x, y, z);
			}
		}).bounds(this.leftPos + 132, this.topPos + 99, 25, 20).build();
		guistate.put("button:button_empty5", button_empty5);
		this.addRenderableWidget(button_empty5);
		button_empty8 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty8"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(8, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 8, x, y, z);
			}
		}).bounds(this.leftPos + 132, this.topPos + 126, 25, 20).build();
		guistate.put("button:button_empty8", button_empty8);
		this.addRenderableWidget(button_empty8);
		button_empty9 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_empty9"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(9, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 9, x, y, z);
			}
		}).bounds(this.leftPos + 132, this.topPos + 155, 25, 20).build();
		guistate.put("button:button_empty9", button_empty9);
		this.addRenderableWidget(button_empty9);
		button_reset = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_reset"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(10, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 10, x, y, z);
			}
		}).bounds(this.leftPos + 271, this.topPos + 130, 51, 20).build();
		guistate.put("button:button_reset", button_reset);
		this.addRenderableWidget(button_reset);
		button_reset1 = Button.builder(Component.translatable("gui.radaraddon.rackcontrolterminalgui_1new.button_reset1"), e -> {
			if (true) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new Rackcontrolterminalgui1newButtonMessage(11, x, y, z));
				Rackcontrolterminalgui1newButtonMessage.handleButtonAction(entity, 11, x, y, z);
			}
		}).bounds(this.leftPos + 271, this.topPos + 99, 51, 20).build();
		guistate.put("button:button_reset1", button_reset1);
		this.addRenderableWidget(button_reset1);
	}
}
