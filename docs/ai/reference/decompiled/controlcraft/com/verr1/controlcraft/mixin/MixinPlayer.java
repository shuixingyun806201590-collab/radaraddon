/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.phys.AABB
 *  net.minecraftforge.common.util.FakePlayer
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable
 */
package com.verr1.controlcraft.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.FakePlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value={Entity.class})
public class MixinPlayer {
    @Inject(method={"getBoundingBox"}, at={@At(value="HEAD")}, cancellable=true)
    void nonCollision(CallbackInfoReturnable<AABB> cir) {
        Entity self = (Entity)Entity.class.cast(this);
        if (self instanceof FakePlayer) {
            cir.setReturnValue((Object)new AABB(0.0, 0.0, 0.0, 0.0, 0.0, 0.0));
        }
    }
}

