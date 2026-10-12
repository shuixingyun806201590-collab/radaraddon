package com.yourname.radaraddon.mixin.vs;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VS Addition {@code ExtendedEntityDragger.doDragEntityWithShip} 是 Kotlin 非空参数。
 * tick 末尾拖船时列表里会混进已移除实体留下的 null，直接 Linkage/NPE 崩服。
 * 织进 vs_addition，禁止硬引用 radaraddon 类。
 */
@Pseudo
@Mixin(targets = "io.github.xiewuzhiying.vs_addition.context.ExtendedEntityDragger", remap = false)
public abstract class MixinVsAdditionEntityDragger {

	@Inject(
			method = "doDragEntityWithShip",
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private static void radaraddon$skipNullDrag(Entity entity, CallbackInfo ci) {
		if (entity == null) {
			ci.cancel();
		}
	}
}
