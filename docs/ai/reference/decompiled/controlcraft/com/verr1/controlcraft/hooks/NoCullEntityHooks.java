/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.world.entity.Entity
 *  org.spongepowered.asm.mixin.Unique
 */
package com.verr1.controlcraft.hooks;

import com.verr1.controlcraft.registry.ControlCraftEntities;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Unique;

public class NoCullEntityHooks {
    @Unique
    public static boolean shouldNoCull(Entity entity) {
        return entity.m_6095_().equals(ControlCraftEntities.FLAP.get());
    }
}

