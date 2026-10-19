package com.yourname.radaraddon.fleet;

import net.minecraft.world.item.*;
import java.util.function.Consumer;

/** Authored empty canisters and chassis are visible crafting components. */
public final class SamComponentItem extends Item {
 public final String model;
 public SamComponentItem(String model){super(new Properties().stacksTo(16));this.model=model;}
 @Override public void initializeClient(Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c){c.accept(new com.yourname.radaraddon.fleet.client.FleetItemExtension());}
 @Override public void appendHoverText(ItemStack stack,net.minecraft.world.level.Level level,java.util.List<net.minecraft.network.chat.Component> lines,TooltipFlag flag){lines.add(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.sam_component"));}
}
