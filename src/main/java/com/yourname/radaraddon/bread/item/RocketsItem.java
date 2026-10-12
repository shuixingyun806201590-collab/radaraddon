
package com.yourname.radaraddon.bread.item;

import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.Item;

public class RocketsItem extends Item {
	public RocketsItem() {
		super(new Item.Properties().stacksTo(64).rarity(Rarity.COMMON));
	}
}
