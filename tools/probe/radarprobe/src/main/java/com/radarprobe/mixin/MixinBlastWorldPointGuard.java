package com.radarprobe.mixin;

import java.lang.reflect.Method;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * HF-1 (hotfix of WP-1 for servers still on an Early Warning build without it): at the head of
 * {@code BlastWorldPoint.worldOrNull(Level, Vec3)} ask {@code com.radarprobe.ProbeHotfix#blastPoint}; a non-null answer
 * is returned instead (the world point kept). Woven into Early Warning, so it names neither mod's classes: the target is
 * a string and the probe is reached by reflection through its own class loader (project rule). Anything missing or
 * failing = the original method runs unchanged.
 */
@Mixin(targets = "com.yourname.radaraddon.destruction.BlastWorldPoint", remap = false)
public abstract class MixinBlastWorldPointGuard {
	@Unique
	private static volatile Method radarprobe$hook;
	@Unique
	private static volatile boolean radarprobe$looked;

	@Inject(method = "worldOrNull", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radarprobe$guard(Level level, Vec3 local, CallbackInfoReturnable<Vec3> cir) {
		if (!radarprobe$looked) {
			radarprobe$looked = true;
			try {
				// No lambda here: this method is merged into Early Warning's class.
				java.util.Optional<? extends net.minecraftforge.fml.ModContainer> probe = ModList.get().getModContainerById("radarprobe");
				ClassLoader cl = probe.isPresent() ? probe.get().getMod().getClass().getClassLoader() : null;
				if (cl != null) radarprobe$hook = Class.forName("com.radarprobe.ProbeHotfix", true, cl).getMethod("blastPoint", Level.class, Vec3.class);
			} catch (Throwable missing) {
				radarprobe$hook = null; // no probe: Early Warning's own method runs
			}
		}
		Method m = radarprobe$hook;
		if (m == null) return;
		try {
			Object r = m.invoke(null, level, local);
			if (r instanceof Vec3 v) cir.setReturnValue(v);
		} catch (Throwable failed) {
			// the hotfix must never break a blast: fall back to the original method (ProbeHotfix logs its own errors)
		}
	}
}
