/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.getitemfromblock.create_tweaked_controllers.controller.TweakedControlsUtil
 *  com.getitemfromblock.create_tweaked_controllers.controller.TweakedLinkedControllerClientHandler
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Unique
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 */
package com.verr1.controlcraft.mixin.tweak;

import com.getitemfromblock.create_tweaked_controllers.controller.TweakedControlsUtil;
import com.getitemfromblock.create_tweaked_controllers.controller.TweakedLinkedControllerClientHandler;
import com.verr1.controlcraft.foundation.network.packets.specific.tweak.TweakControllerFullAxisPacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value={TweakedLinkedControllerClientHandler.class})
public class MixinTweakedControllerClientHandler {
    @Inject(method={"tick"}, at={@At(value="INVOKE", target="Lcom/getitemfromblock/create_tweaked_controllers/controller/ControllerRedstoneOutput;EncodeAxis()I")}, remap=false)
    private static void sendFullPrecision(CallbackInfo ci) {
        ControlCraftPackets.getChannel().sendToServer((Object)new TweakControllerFullAxisPacket(MixinTweakedControllerClientHandler.controlCraft$collectFullAxis()));
    }

    @Unique
    private static float[] controlCraft$collectFullAxis() {
        float[] fullAxis = new float[6];
        for (int i = 0; i < fullAxis.length; ++i) {
            float axisValue = TweakedControlsUtil.profile.GetAxis(i);
            fullAxis[i] = i >= 4 ? Math.max(0.0f, Math.min((axisValue + 1.0f) * 0.5f, 1.0f)) : Math.max(-1.0f, Math.min(axisValue, 1.0f));
        }
        return fullAxis;
    }
}

