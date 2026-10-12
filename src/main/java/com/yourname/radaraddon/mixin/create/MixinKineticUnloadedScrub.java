package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 船上丢掉存档 Network.Id，避免 {@code initFromTE} 并成全船一张网；
 * 再周期性扫虚空桶 / 拆隔空并网。跳过 CBC 虚拟动能接口。
 * <p>
 * 织进 Create 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = KineticBlockEntity.class, remap = false)
public abstract class MixinKineticUnloadedScrub {

	@Unique
	private static Method radar$forget;
	@Unique
	private static Method radar$scrub;

	@Inject(method = "initialize", at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$forgetStaleShipNetwork(CallbackInfo ci) {
		try {
			if (radar$forget == null) {
				radar$forget = Class.forName(
						"com.yourname.radaraddon.compat.create.CreateKineticMixinBridge",
						true, radar$cl())
						.getMethod("forgetSavedShipNetwork", Object.class);
			}
			radar$forget.invoke(null, (KineticBlockEntity) (Object) this);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "tick", at = @At("TAIL"), remap = false, require = 0)
	private void radaraddon$scrubUnloadedVoid(CallbackInfo ci) {
		KineticBlockEntity self = (KineticBlockEntity) (Object) this;
		Level level = self.getLevel();
		if (level == null || level.isClientSide || (level.getGameTime() & 31L) != 0L) {
			return;
		}
		try {
			if (radar$scrub == null) {
				radar$scrub = Class.forName(
						"com.yourname.radaraddon.compat.create.CreateKineticMixinBridge",
						true, radar$cl())
						.getMethod("scrubUnloadedVoidTick", Object.class);
			}
			radar$scrub.invoke(null, self);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static ClassLoader radar$cl() {
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) {
				return inst.getClass().getClassLoader();
			}
		} catch (Throwable ignored) {
		}
		return Thread.currentThread().getContextClassLoader();
	}
}
