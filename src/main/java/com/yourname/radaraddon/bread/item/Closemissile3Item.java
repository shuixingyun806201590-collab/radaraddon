package com.yourname.radaraddon.bread.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public final class Closemissile3Item extends Item {
    public Closemissile3Item() {
        super(new Item.Properties());
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, level, lines, flag);
        for (int i = 0; i < 5; i++) {
            lines.add(Component.translatable(getDescriptionId() + ".description_" + i));
        }
    }
}
