package com.yourname.radaraddon.antimissile;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/** SeaRAM block item; the icon is the turret mesh (client/SeaRamItemRenderer). */
public class SeaRamItem extends BlockItem {
    public SeaRamItem(Block block, Properties properties) { super(block, properties); }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("block.radaraddon.searam.tooltip").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c) {
        c.accept(new com.yourname.radaraddon.antimissile.client.SeaRamItemExtension());
    }
}
