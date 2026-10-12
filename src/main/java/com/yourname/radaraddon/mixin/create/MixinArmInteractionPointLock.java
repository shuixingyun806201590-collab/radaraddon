package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Forge 并行构造模组。Create 的 {@code register} 对普通 ArrayList 排序，
 * 另一个模组同时 register 会 ConcurrentModificationException，CONSTRUCT 失败，
 * 红屏就停在 dispatching CONSTRUCT。
 * 织进 Create 后不要再引用 radaraddon 的其它类。
 */
@Mixin(value = ArmInteractionPointType.class, remap = false)
public abstract class MixinArmInteractionPointLock {

	@Unique
	private static final Object radar$armLock = new Object();

	@Unique
	private static final ThreadLocal<Boolean> radar$inside = new ThreadLocal<>();

	@Inject(method = "register", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$lockRegister(ArmInteractionPointType type, CallbackInfo ci) {
		if (radar$inside.get() == Boolean.TRUE) {
			return;
		}
		radar$inside.set(Boolean.TRUE);
		try {
			synchronized (radar$armLock) {
				ArmInteractionPointType.register(type);
			}
		} finally {
			radar$inside.set(null);
		}
		ci.cancel();
	}
}
