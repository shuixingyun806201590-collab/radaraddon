/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  javax.annotation.Nullable
 *  net.minecraft.ChatFormatting
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.item.BlockItem
 *  net.minecraft.world.item.Item$Properties
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.TooltipFlag
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.Block
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.items;

import com.verr1.controlcraft.foundation.type.descriptive.MiscDescription;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.NotNull;

public class KinematicDeviceBlockItem
extends BlockItem {
    public KinematicDeviceBlockItem(Block p_40565_, Item.Properties p_40566_) {
        super(p_40565_, p_40566_);
    }

    public void m_7373_(@NotNull ItemStack stack, @Nullable Level level, @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
        super.m_7373_(stack, level, tooltip, flag);
        tooltip.addAll(MiscDescription.KINEMATIC_TOOLTIP_MOTTO.specific().stream().map(c -> c.m_6881_().m_130940_(ChatFormatting.GOLD).m_130940_(ChatFormatting.BOLD)).toList());
        tooltip.addAll(MiscDescription.CAUTION.specific().stream().map(c -> c.m_6881_().m_130940_(ChatFormatting.RED).m_130940_(ChatFormatting.BOLD)).toList());
        tooltip.addAll(MiscDescription.KINEMATIC_TOOLTIP_CAUTION.specific().stream().map(c -> c.m_6881_().m_130940_(ChatFormatting.RED)).toList());
    }
}

