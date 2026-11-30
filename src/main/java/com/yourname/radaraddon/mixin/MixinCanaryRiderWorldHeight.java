package com.yourname.radaraddon.mixin;

import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

/** RadarMixinPlugin checks the merged Canary reader before applying the optional height guard. */
@Mixin(value = Level.class, priority = 900)
public abstract class MixinCanaryRiderWorldHeight {}
