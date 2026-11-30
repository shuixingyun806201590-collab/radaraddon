package com.yourname.radaraddon.item;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Independent ammunition; flight and seeker behaviour use the existing close-range IR family. */
public final class ImportedIrRoundItem extends Item {
    public ImportedIrRoundItem() { super(new Properties().stacksTo(64)); }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> text, TooltipFlag flag) {
        text.add(Component.translatable("item.radaraddon.light_ir_c.help"));
    }
}
