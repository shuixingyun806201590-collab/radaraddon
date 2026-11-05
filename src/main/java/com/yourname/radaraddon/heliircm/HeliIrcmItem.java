package com.yourname.radaraddon.heliircm;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/** Plain block placement and the shared game-effect tooltip. */
public class HeliIrcmItem extends BlockItem {
    public HeliIrcmItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tip, flag);
        tip.add(Component.translatable("block.radaraddon.heli_ircm_pod.effect").withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable(getBlock() instanceof HeliIrcmPodBlock
                ? "block.radaraddon.heli_ircm_pod.coverage" : "block.radaraddon.heli_ircm_wingtip.coverage").withStyle(ChatFormatting.GRAY));
    }

}
