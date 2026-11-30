package com.yourname.radaraddon.mixin;

import net.minecraft.world.level.material.FlowingFluid;
import org.spongepowered.asm.mixin.Mixin;

/** Apply the optional key constructor replacement after the other fluid mixins have merged. */
@Mixin(value = FlowingFluid.class, priority = 900)
public abstract class MixinFluidFaceKeys {}
