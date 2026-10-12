package com.yourname.radaraddon.minefield;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

public final class MineDispenserBombItem extends Item {
    public final GhostMineKind kind;

    public MineDispenserBombItem(GhostMineKind kind) {
        super(new Item.Properties().stacksTo(64).rarity(Rarity.COMMON));
        this.kind = kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> list, TooltipFlag flag) {
        super.appendHoverText(stack, level, list, flag);
        list.add(Component.translatable("item.radaraddon.airmine_item.hint"));
    }
}
