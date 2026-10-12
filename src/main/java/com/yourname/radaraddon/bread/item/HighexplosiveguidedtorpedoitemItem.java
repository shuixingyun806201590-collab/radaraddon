package com.yourname.radaraddon.bread.item;

import java.util.List;

import com.yourname.radaraddon.torpedo.TorpedoOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public class HighexplosiveguidedtorpedoitemItem
extends Item {
    public HighexplosiveguidedtorpedoitemItem() {
        super(new Item.Properties().stacksTo(64).rarity(Rarity.COMMON));
    }

    public void appendHoverText(ItemStack itemstack, Level level, List<Component> list, TooltipFlag flag) {
        super.appendHoverText(itemstack, level, list, flag);
        list.add((Component)Component.translatable((String)"item.radaraddon.highexplosiveguidedtorpedoitem.description_0"));
        list.add((Component)Component.translatable((String)"item.radaraddon.highexplosiveguidedtorpedoitem.description_1"));
        list.add((Component)Component.translatable((String)"item.radaraddon.highexplosiveguidedtorpedoitem.description_2"));
    }

    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getPlayer() == null) return InteractionResult.PASS;
        if (TorpedoOps.isGuidedTube(ctx.getLevel().getBlockState(ctx.getClickedPos()))) {
            return TorpedoOps.insertIntoTube(ctx.getLevel(), ctx.getClickedPos(), ctx.getPlayer(), ctx.getHand())
                    ? InteractionResult.sidedSuccess(ctx.getLevel().isClientSide())
                    : InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (TorpedoOps.tryHandheld(level, player, hand, true)) {
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        return InteractionResultHolder.pass(stack);
    }
}
