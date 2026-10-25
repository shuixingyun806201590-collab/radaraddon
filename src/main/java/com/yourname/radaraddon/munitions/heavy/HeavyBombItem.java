package com.yourname.radaraddon.munitions.heavy;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** The bomb itself; load it by right-clicking an empty rack. The icon is the bomb mesh (HeavyBombItemRenderer). */
public class HeavyBombItem extends Item {
    public final HeavyBombType type;

    public HeavyBombItem(HeavyBombType type) {
        super(new Item.Properties().stacksTo(1));
        this.type = type;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.radaraddon.heavy_bomb.stats", type.massKg, type.fillKg, Math.round(type.power())).withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("item.radaraddon.heavy_bomb.load").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c) {
        c.accept(new com.yourname.radaraddon.munitions.heavy.client.HeavyBombItemExtension());
    }
}
