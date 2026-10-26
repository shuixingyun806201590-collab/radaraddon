package com.yourname.radaraddon.linecharge;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** One UR-77 reload (tow rocket + 200 m rope, 25-200 m charged); right-click an empty bay. */
public class LineChargeAmmoItem extends Item {
    public LineChargeAmmoItem(){super(new Item.Properties().stacksTo(4));}
    @Override public void appendHoverText(ItemStack stack,@Nullable Level level,List<Component> tip,TooltipFlag flag){
        tip.add(Component.translatable("item.radaraddon.ur77_line_charge.help"));
    }
    @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c){c.accept(new com.yourname.radaraddon.linecharge.client.LineChargeItemExtension());}
}
