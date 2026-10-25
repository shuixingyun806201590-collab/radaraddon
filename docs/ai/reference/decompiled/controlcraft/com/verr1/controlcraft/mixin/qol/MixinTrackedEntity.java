/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.server.level.ChunkMap$TrackedEntity
 *  net.minecraft.world.entity.Entity
 *  org.spongepowered.asm.mixin.Final
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Mutable
 *  org.spongepowered.asm.mixin.Shadow
 *  org.spongepowered.asm.mixin.Unique
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.Redirect
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 *  org.valkyrienskies.core.impl.config.VSCoreConfig
 */
package com.verr1.controlcraft.mixin.qol;

import com.verr1.controlcraft.hooks.NoCullEntityHooks;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.impl.config.VSCoreConfig;

@Mixin(value={ChunkMap.TrackedEntity.class})
public class MixinTrackedEntity {
    @Mutable
    @Final
    @Shadow
    private int f_140473_;
    @Unique
    private boolean controlCraft$shouldNoCull;

    @Inject(method={"<init>(Lnet/minecraft/world/entity/Entity;IIZ)V"}, at={@At(value="TAIL")})
    private void adjustTrackingRangeForContraption(Entity entity, int range, int updateInterval, boolean trackDeltas, CallbackInfo ci) {
        if (!NoCullEntityHooks.shouldNoCull(entity)) {
            return;
        }
        this.controlCraft$shouldNoCull = true;
        this.f_140473_ = MixinTrackedEntity.controlCraft$getDynamicTargetRange();
    }

    @Redirect(method={"updatePlayer"}, at=@At(value="INVOKE", target="Ljava/lang/Math;min(II)I"))
    private int overrideMinForContraption(int eff, int viewRange) {
        if (this.controlCraft$shouldNoCull) {
            return Math.max(eff, viewRange);
        }
        return Math.min(eff, viewRange);
    }

    @Unique
    private static int controlCraft$getDynamicTargetRange() {
        return (int)VSCoreConfig.SERVER.getShipUnloadDistance() + 16;
    }
}

