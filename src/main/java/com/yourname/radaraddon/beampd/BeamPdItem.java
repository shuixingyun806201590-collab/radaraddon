package com.yourname.radaraddon.beampd;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** LZ-1 block item; the icon is the turret mesh (client/BeamPdItemRenderer). */
public class BeamPdItem extends BlockItem {
    public BeamPdItem(Block block, Properties p) { super(block, p); }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("block.radaraddon.beam_pd.tooltip").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c) {
        c.accept(new com.yourname.radaraddon.beampd.client.BeamPdItemExtension());
    }
}
