package com.yourname.radaraddon.compat.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.resources.ResourceLocation;

/**
 * CTAB-1 card §3.7: tells JEI where the sub-category buttons are so its bookmark / item list overlays move out of
 * the way. Loaded only by JEI (compileOnly dependency, mods.toml unchanged); nothing else references this class.
 */
@JeiPlugin
public class CtabJeiPlugin implements IModPlugin {

	private static final ResourceLocation UID = new ResourceLocation("radaraddon", "ctab");

	@Override
	public ResourceLocation getPluginUid() {
		return UID;
	}

	@Override
	public void registerGuiHandlers(IGuiHandlerRegistration registration) {
		registration.addGuiContainerHandler(CreativeModeInventoryScreen.class, new CtabJeiGuiHandler());
	}
}
