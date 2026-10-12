package com.yourname.radaraddon.mixin;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 专用服 2026-09-16：Polymorph {@code tryCreateRecipeData} 遍历 LinkedList NPE，
 * EventBus 再抛出后 {@code BlockEntity} 构造失败 → {@code Skipping BlockEntity}。
 * 随后存盘把 Create 锅炉/轴/蒸汽机 NBT 写没，重启后锅炉变成一块一块。
 * 织进 Forge（不是 EventBus jar），吞掉挂 cap 时的异常，方块实体照常 load。
 * 勿织 EventBus（Java 21 LinkageError）。注入字节码禁止硬引用 radaraddon 类。
 */
@Mixin(value = ForgeEventFactory.class, remap = false)
public abstract class MixinForgeGatherCapabilitiesGuard {

	@Unique
	private static final AtomicInteger radaraddon$capFails = new AtomicInteger();

	@Inject(
			method = "gatherCapabilities(Lnet/minecraftforge/event/AttachCapabilitiesEvent;Lnet/minecraftforge/common/capabilities/ICapabilityProvider;)Lnet/minecraftforge/common/capabilities/CapabilityDispatcher;",
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private static void radaraddon$safeGather(
			AttachCapabilitiesEvent<?> event,
			ICapabilityProvider parent,
			CallbackInfoReturnable<CapabilityDispatcher> cir
	) {
		try {
			MinecraftForge.EVENT_BUS.post(event);
		} catch (Throwable t) {
			int n = radaraddon$capFails.incrementAndGet();
			if (n <= 8 || (n & 1023) == 0) {
				System.err.println("[radaraddon] AttachCapabilities threw n=" + n + " " + t);
				t.printStackTrace(System.err);
			}
		}
		CapabilityDispatcher disp = !event.getCapabilities().isEmpty() || parent != null
				? new CapabilityDispatcher(event.getCapabilities(), event.getListeners(), parent)
				: null;
		cir.setReturnValue(disp);
	}
}
