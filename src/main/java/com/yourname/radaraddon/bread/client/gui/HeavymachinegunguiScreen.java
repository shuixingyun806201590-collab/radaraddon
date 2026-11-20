package com.yourname.radaraddon.bread.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.network.BreadHmgNetwork;
import com.yourname.radaraddon.bread.world.inventory.HeavymachinegunguiMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/** Original layout: ammo slot, FIRING FLASH button, and the two black squares beside the state text. */
public class HeavymachinegunguiScreen extends AbstractContainerScreen<HeavymachinegunguiMenu> {
	private static final ResourceLocation BACKGROUND = new ResourceLocation("radaraddon", "textures/screens/heavymachinegungui.png");
	private static final ResourceLocation BLACK = new ResourceLocation("radaraddon", "textures/screens/hei_se_bei_jing_.png");

	public HeavymachinegunguiScreen(HeavymachinegunguiMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
		imageWidth = 176;
		imageHeight = 166;
	}

	@Override protected void init() {
		super.init();
		addRenderableWidget(Button.builder(Component.translatable("gui.radaraddon.heavymachinegungui.button_firing"), b -> {
			if (menu.block != null) {
				MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new BreadHmgNetwork.HeavymachinegunguiButtonMessage(menu.block.getBlockPos()));
			}
		}).bounds(leftPos + 69, topPos + 48, 56, 20).build());
	}

	@Override protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
		RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		graphics.blit(BACKGROUND, leftPos, topPos, 0.0F, 0.0F, imageWidth, imageHeight, imageWidth, imageHeight);
		graphics.blit(BLACK, leftPos + 127, topPos + 50, 0.0F, 0.0F, 16, 16, 16, 16);
		graphics.blit(BLACK, leftPos + 143, topPos + 50, 0.0F, 0.0F, 16, 16, 16, 16);
		RenderSystem.disableBlend();
	}

	@Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
		graphics.drawString(font, Component.translatable("gui.radaraddon.heavymachinegungui.label_ammo"), 23, 34, 0x3C3C3C, false);
		String state = menu.block instanceof BreadHmgGun gun && gun.firingFlash() ? "ON" : "OFF";
		graphics.drawString(font, state, 129, 54, 0xFFFFFF, false);
	}

	@Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, partial);
		renderTooltip(graphics, mouseX, mouseY);
	}
}
