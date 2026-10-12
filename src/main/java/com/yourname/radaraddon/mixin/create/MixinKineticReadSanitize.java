package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * Create 官方 {@code wasMoved} + Axiom #8700 {@code KineticPos}：
 * 坐标变了才跳过 Network/Source/Speed。禁止每次船上读盘剥网。
 * <p>
 * 织进 Create 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = KineticBlockEntity.class, remap = false)
public abstract class MixinKineticReadSanitize {

	@Unique
	private static Method radar$strip;
	@Unique
	private static Method radar$writePos;

	@Inject(method = "read", at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$stripStaleNetwork(CompoundTag tag, boolean clientPacket, CallbackInfo ci) {
		try {
			if (radar$strip == null) {
				radar$strip = Class.forName(
						"com.yourname.radaraddon.compat.create.CreateKineticMixinBridge",
						true, radar$cl())
						.getMethod("stripStaleNetwork", Object.class, CompoundTag.class, boolean.class);
			}
			radar$strip.invoke(null, (KineticBlockEntity) (Object) this, tag, clientPacket);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "write", at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$writeKineticPos(CompoundTag tag, boolean clientPacket, CallbackInfo ci) {
		try {
			if (radar$writePos == null) {
				radar$writePos = Class.forName(
						"com.yourname.radaraddon.compat.create.CreateKineticMixinBridge",
						true, radar$cl())
						.getMethod("writeKineticPos", Object.class, CompoundTag.class, boolean.class);
			}
			radar$writePos.invoke(null, (KineticBlockEntity) (Object) this, tag, clientPacket);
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
