/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  javax.annotation.ParametersAreNonnullByDefault
 *  net.minecraft.MethodsReturnNonnullByDefault
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.Item$Properties
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.UseAnim
 */
package com.verr1.controlcraft.content.items;

import javax.annotation.ParametersAreNonnullByDefault;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;

@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class AweInWandItem
extends Item {
    public AweInWandItem(Item.Properties p_41383_) {
        super(p_41383_);
    }

    public UseAnim m_6164_(ItemStack p_41452_) {
        return UseAnim.NONE;
    }
}

