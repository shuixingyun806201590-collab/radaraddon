/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  com.verr1.gearwork.content.landinggear.LandingGearBlock
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 */
package com.verr1.controlcraft.mixin.qol;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.gearwork.content.landinggear.LandingGearBlock;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value={LandingGearBlock.class})
public class MixinGearBlock {
    @Inject(method={"displayScreen"}, at={@At(value="HEAD")}, remap=false)
    void openScreen(BlockPos p, CallbackInfo ci) {
        ScreenOpener.open((Screen)CimulinkUIFactory.createNameOnlyScreen(p));
    }
}

