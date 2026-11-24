package com.yourname.radaraddon.bread.rpg;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Anti-tank rocket ammo (portableantitankrocket / _2), stacks to 6 as in bread 2.7.0. */
public class BreadRpgRocketItem extends Item {
	private final BreadRpgLoad load;
	private final String key;

	public BreadRpgRocketItem(BreadRpgLoad load, String registryName) {
		super(new Item.Properties().stacksTo(6));
		this.load = load;
		this.key = "item.radaraddon." + registryName;
	}

	public BreadRpgLoad load() {
		return load;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(stack, level, list, flag);
		list.add(Component.translatable(key + ".description_0"));
		if (load == BreadRpgLoad.HEAT) {
			list.add(Component.translatable(key + ".description_1"));
		}
	}
}
