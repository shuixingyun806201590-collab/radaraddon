package com.yourname.radaraddon.bread.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public final class Lmur305Item extends Item {
    public Lmur305Item() {
        super(new Item.Properties());
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.radaraddon.lmur_305.loading"));
        lines.add(Component.translatable("item.radaraddon.lmur_305.modes"));
    }
}
