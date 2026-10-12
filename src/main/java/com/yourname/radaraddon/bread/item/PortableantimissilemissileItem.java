
package com.yourname.radaraddon.bread.item;

import net.minecraft.world.level.Level;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.network.chat.Component;

import java.util.List;

public class PortableantimissilemissileItem extends Item {
	public PortableantimissilemissileItem() {
		super(new Item.Properties().stacksTo(64).rarity(Rarity.COMMON));
	}

	@Override
	public void appendHoverText(ItemStack itemstack, Level level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(itemstack, level, list, flag);
		list.add(Component.translatable("item.radaraddon.portableantimissilemissile.description_0"));
		list.add(Component.translatable("item.radaraddon.portableantimissilemissile.description_1"));
		list.add(Component.translatable("item.radaraddon.portableantimissilemissile.description_2"));
		list.add(Component.translatable("item.radaraddon.portableantimissilemissile.description_3"));
		list.add(Component.translatable("item.radaraddon.portableantimissilemissile.description_4"));
	}
}
