package com.yourname.radaraddon.bread.block;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;

import java.util.List;

/**
 * Bread 2.5.0 ATGM mixed launcher skins. Same inventory/fire as {@link AGMmissilemixedRACKBlock}.
 */
public class AtgmMixedLauncherBlock extends AGMmissilemixedRACKBlock {
	private final String tooltipId;

	public AtgmMixedLauncherBlock(String tooltipId) {
		this.tooltipId = tooltipId;
	}

	@Override
	public void appendHoverText(ItemStack itemstack, BlockGetter level, List<Component> list, TooltipFlag flag) {
		list.add(Component.translatable("block.radaraddon." + tooltipId + ".description_0"));
		list.add(Component.translatable("block.radaraddon." + tooltipId + ".description_1"));
	}
}
