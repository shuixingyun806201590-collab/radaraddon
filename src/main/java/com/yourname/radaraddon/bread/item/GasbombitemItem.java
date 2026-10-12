package com.yourname.radaraddon.bread.item;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public class GasbombitemItem extends Item {
	public GasbombitemItem() {
		super(new Item.Properties().stacksTo(64).rarity(Rarity.COMMON));
	}
}
