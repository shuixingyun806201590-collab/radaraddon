package com.yourname.radaraddon.mixin.perf;

import org.spongepowered.asm.mixin.Mixin;

/** Exact-shape transform in the Mixin plugin avoids allocating a callback on every empty dispatch. */
@Mixin(targets="com.seibel.distanthorizons.coreapi.DependencyInjection.ApiEventInjector",remap=false)
public abstract class MixinDhEmptyEventDispatch {}
