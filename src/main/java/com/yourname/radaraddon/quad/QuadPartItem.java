package com.yourname.radaraddon.quad;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import java.util.List;

public final class QuadPartItem extends Item {
    public final QuadPart part;
    public QuadPartItem(QuadPart part) {
        super(new Properties());
        this.part = part;
    }
    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("quad.radaraddon.load"));
        if (part == QuadPart.GPS || part == QuadPart.ENGINE || part == QuadPart.CHARGE)
            lines.add(Component.translatable("quad.radaraddon.help." + part.id));
    }
}
