package com.yourname.radaraddon.crane;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Crane boom head (PL-011 "吊臂头", user 11-03 reference picture): the block at the very front of a boom - two heavy
 * side plates, a big rope drum between them under a curved hood, a small guide pulley behind. It is a cable sheave
 * too: in a structure it links itself to the nearest sheave on a level above (the mast top) like any sheave. Placed
 * facing along the boom (FACING = forward). Must stay a top-level class.
 */
public class CraneBoomHeadBlock extends CraneCableSheaveBlock {

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_boom_head.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
