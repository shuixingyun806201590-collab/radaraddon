package com.radarprobe.mixin;

import java.lang.reflect.Method;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * HF-2 (hotfix of SL-1): at the head of {@code AntiairmissiletrailProcedure.execute} ask
 * {@code com.radarprobe.ProbeHotfixIr#blindHead}; true = the round was self-destructed, skip the rest of this tick.
 * String target, reflection only, no lambda (merged into Early Warning's class); anything missing = original runs.
 */
@Mixin(targets = "com.yourname.radaraddon.bread.procedures.AntiairmissiletrailProcedure", remap = false)
public abstract class MixinIrSamBlindGuard {
	@Unique
	private static volatile Method radarprobe$irHook;
	@Unique
	private static volatile boolean radarprobe$irLooked;

	@Inject(method = "execute", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radarprobe$irGuard(LevelAccessor world, double x, double y, double z, Entity missile, CallbackInfo ci) {
		if (!radarprobe$irLooked) {
			radarprobe$irLooked = true;
			try {
				java.util.Optional<? extends net.minecraftforge.fml.ModContainer> probe = ModList.get().getModContainerById("radarprobe");
				ClassLoader cl = probe.isPresent() ? probe.get().getMod().getClass().getClassLoader() : null;
				if (cl != null) radarprobe$irHook = Class.forName("com.radarprobe.ProbeHotfixIr", true, cl)
						.getMethod("blindHead", LevelAccessor.class, double.class, double.class, double.class, Entity.class);
			} catch (Throwable missing) {
				radarprobe$irHook = null;
			}
		}
		Method m = radarprobe$irHook;
		if (m == null) return;
		try {
			if (Boolean.TRUE.equals(m.invoke(null, world, x, y, z, missile))) ci.cancel();
		} catch (Throwable failed) {
			// never break a missile tick: original runs
		}
	}
}
