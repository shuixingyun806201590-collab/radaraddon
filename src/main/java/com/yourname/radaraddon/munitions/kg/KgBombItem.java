package com.yourname.radaraddon.munitions.kg;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** The bomb; right-click an empty bomb pylon or the large six-round bay with it (RackLoadMap). */
public class KgBombItem extends Item {
    public final KgBombType type;

    public KgBombItem(KgBombType type) {
        super(new Item.Properties().stacksTo(16));
        this.type = type;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tip, TooltipFlag flag) {
        if (type.rackKind == 23) tip.add(Component.translatable("item.radaraddon.kg_bomb.stats", type.tntKg, Math.round(type.power() * 10) / 10f).withStyle(ChatFormatting.GRAY));
        else tip.add(Component.translatable("item.radaraddon.special_bomb.mass", type.massClassKg).withStyle(ChatFormatting.GRAY));
        if (type.cluster()) tip.add(Component.translatable("item.radaraddon.special_bomb.cluster", com.yourname.radaraddon.munitions.ClusterSubOps.countForKg(type.massClassKg)).withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("item.radaraddon.kg_bomb.load").withStyle(ChatFormatting.DARK_GRAY));
    }
}
