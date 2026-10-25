/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.shared.CommonHooks
 *  net.minecraft.server.MinecraftServer
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 */
package com.verr1.controlcraft.mixin;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.cctweaked.delegation.ComputerCraftDelegation;
import dan200.computercraft.shared.CommonHooks;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value={CommonHooks.class})
abstract class MixinCommonHooks {
    MixinCommonHooks() {
    }

    @Inject(method={"onServerTickStart"}, at={@At(value="HEAD")}, remap=false, cancellable=true)
    private static void ControlCraft$delegateToPhysicsTick(CallbackInfo ci) {
        if (!BlockPropertyConfig._CC_OVERCLOCKING) {
            return;
        }
        ci.cancel();
    }

    @Inject(method={"onServerTickEnd"}, at={@At(value="HEAD")}, remap=false, cancellable=true)
    private static void ControlCraft$delegateToPhysicsTickEnd(CallbackInfo ci) {
        if (!BlockPropertyConfig._CC_OVERCLOCKING) {
            return;
        }
        ci.cancel();
    }

    @Inject(method={"onServerStarting"}, at={@At(value="TAIL")}, remap=false)
    private static void ControlCraft$onServerStarting(MinecraftServer server, CallbackInfo ci) {
        if (!BlockPropertyConfig._CC_OVERCLOCKING) {
            return;
        }
        ComputerCraftDelegation.setServer(server);
        ControlCraftServer.SERVER_EXECUTOR.executeLater(ComputerCraftDelegation::delegateThreadStart, 10);
    }

    @Inject(method={"onServerStopped"}, at={@At(value="HEAD")}, remap=false)
    private static void ControlCraft$onServerStopped(CallbackInfo ci) {
        if (!BlockPropertyConfig._CC_OVERCLOCKING) {
            return;
        }
        ComputerCraftDelegation.delegateThreadKill();
    }
}

