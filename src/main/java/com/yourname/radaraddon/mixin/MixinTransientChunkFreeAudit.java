package com.yourname.radaraddon.mixin;

import net.minecraft.world.level.entity.TransientEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;

/** Inspect the transformed client section manager, without altering its methods. */
@Mixin(TransientEntitySectionManager.class)
public abstract class MixinTransientChunkFreeAudit {}
