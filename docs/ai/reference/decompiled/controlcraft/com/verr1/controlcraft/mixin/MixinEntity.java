/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.phys.Vec3
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Shadow
 *  org.spongepowered.asm.mixin.Unique
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable
 */
package com.verr1.controlcraft.mixin;

import com.verr1.controlcraft.mixinducks.IEntityDuck;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value={Entity.class})
public abstract class MixinEntity
implements IEntityDuck {
    @Unique
    private Vec3 controlCraftOldVS$velocity = new Vec3(0.0, 0.0, 0.0);
    @Unique
    private int controlCraft$clientGlowingTick = 0;
    @Unique
    private Vec3 controlCraft$positionOld = Vec3.f_82478_;

    @Shadow
    public abstract Vec3 m_20182_();

    @Inject(method={"isCurrentlyGlowing"}, at={@At(value="HEAD")}, cancellable=true)
    void shouldAppearGlowing(CallbackInfoReturnable<Boolean> cir) {
        if (this.controlCraft$clientGlowingTick > 0) {
            cir.setReturnValue((Object)true);
            cir.cancel();
        }
    }

    @Inject(method={"tick"}, at={@At(value="HEAD")})
    void tick(CallbackInfo ci) {
        this.controlCraftOldVS$tickObserver();
    }

    @Override
    public void controlCraft$setClientGlowing(int duration) {
        this.controlCraft$clientGlowingTick = duration;
    }

    @Override
    public Vec3 controlCraft$velocityObserver() {
        return this.controlCraftOldVS$velocity;
    }

    @Override
    public void controlCraftOldVS$tickObserver() {
        if (this.controlCraft$clientGlowingTick > 0) {
            --this.controlCraft$clientGlowingTick;
        }
        this.controlCraftOldVS$velocity = this.m_20182_().m_82546_(this.controlCraft$positionOld).m_82490_(20.0);
        this.controlCraft$positionOld = new Vec3(this.m_20182_().m_7096_(), this.m_20182_().m_7098_(), this.m_20182_().m_7094_());
    }
}

