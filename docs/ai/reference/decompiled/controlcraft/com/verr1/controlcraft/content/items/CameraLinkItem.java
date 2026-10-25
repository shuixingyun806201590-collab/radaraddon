/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.InteractionHand
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.InteractionResultHolder
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.Item$Properties
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.context.UseOnContext
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.Block
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.items;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.screens.CameraCreateLinkScreen;
import com.verr1.controlcraft.content.gui.screens.CameraLinkScreen;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class CameraLinkItem
extends Item {
    public CameraLinkItem(Item.Properties p_41383_) {
        super(p_41383_);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void displayCreateLinkScreen(BlockPos pos) {
        ScreenOpener.open((Screen)new CameraCreateLinkScreen(pos));
    }

    @OnlyIn(value=Dist.CLIENT)
    public void displayLinkScreen() {
        ScreenOpener.open((Screen)new CameraLinkScreen((Component)Component.m_237113_((String)"Camera Link")));
    }

    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (!context.m_43725_().f_46443_) {
            return InteractionResult.SUCCESS;
        }
        if (context.m_43724_() != InteractionHand.MAIN_HAND) {
            return InteractionResult.SUCCESS;
        }
        if (context.m_43725_().m_8055_(context.m_8083_()).m_60713_((Block)ControlCraftBlocks.CAMERA_BLOCK.get())) {
            this.displayCreateLinkScreen(context.m_8083_());
        } else {
            this.displayLinkScreen();
        }
        return InteractionResult.SUCCESS;
    }

    public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
        if (!level.f_46443_) {
            return super.m_7203_(level, player, hand);
        }
        if (hand != InteractionHand.MAIN_HAND) {
            return super.m_7203_(level, player, hand);
        }
        this.displayLinkScreen();
        return InteractionResultHolder.m_19098_((Object)player.m_21120_(hand));
    }
}

