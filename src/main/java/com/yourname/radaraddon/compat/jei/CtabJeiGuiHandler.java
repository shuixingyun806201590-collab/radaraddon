package com.yourname.radaraddon.compat.jei;

import com.yourname.radaraddon.client.ctab.CreativeSubTabState;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.Rect2i;

import java.util.List;

/** CTAB-1: JEI exclusion area = the visible sub-category buttons, computed fresh on every call (never cached). */
public class CtabJeiGuiHandler implements IGuiContainerHandler<CreativeModeInventoryScreen> {

	@Override
	public List<Rect2i> getGuiExtraAreas(CreativeModeInventoryScreen screen) {
		return CreativeSubTabState.visibleButtonRects();
	}
}
