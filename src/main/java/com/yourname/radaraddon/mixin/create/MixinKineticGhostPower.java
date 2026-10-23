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
 * Create 社区称 ghost power：应力源拆掉后转速/SU 仍残留。
 * 织进 Create 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = KineticBlockEntity.class, remap = false)
public abstract class MixinKineticGhostPower {

	@Unique
	private static Method radar$ghost;

	@Inject(method = "tick", at = @At("TAIL"), remap = false, require = 0)
	private void radar$clearIsolatedGhost(CallbackInfo ci) {
		KineticBlockEntity self = (KineticBlockEntity) (Object) this;
		if (self.getTheoreticalSpeed() == 0.0F || self.isSource()) {
			return;
		}
		Level level = self.getLevel();
		if (level == null || level.isClientSide) {
			return;
		}
		// Same stagger as CreateKineticMixinBridge.GHOST_PERIOD (8), checked here so the reflective call is made once
		// per 8 ticks per block instead of every tick for every spinning block in the world.
		if (Math.floorMod(level.getGameTime() + self.getBlockPos().hashCode(), 8) != 0) {
			return;
		}
		try {
			if (radar$ghost == null) {
				radar$ghost = Class.forName(
						"com.yourname.radaraddon.compat.create.CreateKineticMixinBridge",
						true, radar$cl())
						.getMethod("clearIsolatedGhost", Object.class);
			}
			radar$ghost.invoke(null, self);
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
