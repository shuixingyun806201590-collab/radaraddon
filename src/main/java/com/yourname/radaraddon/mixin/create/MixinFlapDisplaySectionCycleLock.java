package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.trains.display.FlapDisplaySection;
import java.util.Map;
import java.util.function.Function;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Server crash 11-21 (user log, fast flight generating many new chunks): Create's {@code FlapDisplaySection.getFlapCycle}
 * fills a static HashMap with computeIfAbsent; a structure holding a flap display, placed by parallel chunk generation
 * (C2ME workers), reads it from two threads at once -> ConcurrentModificationException in "Feature placement" ->
 * the server stops. The lookup is serialised on the map itself. require = 0: a Create build without this call is left alone.
 */
@Mixin(value = FlapDisplaySection.class, remap = false)
public abstract class MixinFlapDisplaySectionCycleLock {

	@Redirect(method = "getFlapCycle", require = 0,
			at = @At(value = "INVOKE", target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
	private static Object radaraddon$lockedCycle(Map<Object, Object> map, Object key, Function<Object, Object> make) {
		synchronized (map) {
			return map.computeIfAbsent(key, make);
		}
	}
}
