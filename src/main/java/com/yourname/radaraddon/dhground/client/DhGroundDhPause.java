package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;

/**
 * FAR-MESH and Distant Horizons (Fable 11-24, option 4, off by default: meshPausesDh): while the mesh is drawn, DH's own
 * rendering paused through its API (IDhApiGraphicsConfig.renderingEnabled, a value "set by another mod": DH's config file
 * keeps the user's own), given back (clearValue) as soon as the mesh is not drawn, the switch is off or the world is left.
 * DH's sections otherwise draw over the mesh, with their walls under the ground (user 11-24). DH is reached by reflection
 * only (not a dependency); not there, or not letting another mod set it: nothing done, said once.
 */
public final class DhGroundDhPause {
	private DhGroundDhPause() {
	}

	private static Object entry;
	private static boolean looked, paused;
	private static String state = "no DH";

	/** Client tick: paused while `want` (meshPausesDh and the mesh drawn), given back otherwise. */
	static void tick(boolean want) {
		if (want == paused) return;
		Object e = entry();
		if (e == null) return;
		try {
			if (want) {
				if (!(Boolean) e.getClass().getMethod("getCanBeOverrodeByApi").invoke(e)) {
					state = "DH does not let another mod set renderingEnabled";
					RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH: {}; DH draws on", state);
					paused = true; // (not asked again; nothing to give back)
					entry = null;
					return;
				}
				e.getClass().getMethod("setValue", Object.class).invoke(e, Boolean.FALSE);
				state = "DH paused while the mesh is drawn";
				RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH: {} (meshPausesDh; DH's own setting untouched)", state);
			} else {
				e.getClass().getMethod("clearValue").invoke(e);
				state = "DH drawing (given back)";
				RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH: {}", state);
			}
			paused = want;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError err) {
			state = "DH's renderingEnabled not to be set: " + err;
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: {}", state);
			entry = null;
			paused = want;
		}
	}

	/** Given back now if paused (the world left, the game stopping). */
	static void release() {
		if (paused && entry != null) tick(false);
		paused = false;
	}

	static String status() {
		return DhGroundConfig.meshPausesDh() ? state : "meshPausesDh off";
	}

	private static Object entry() {
		if (entry != null || looked) return entry;
		looked = true;
		try {
			ClassLoader l = DhGroundDhPause.class.getClassLoader();
			Object configs = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed", true, l).getField("configs").get(null);
			if (configs == null) {
				looked = false; // (DH not ready yet: asked again later)
				return null;
			}
			Object graphics = configs.getClass().getMethod("graphics").invoke(configs);
			entry = graphics.getClass().getMethod("renderingEnabled").invoke(graphics);
			state = "DH there, drawing";
		} catch (ClassNotFoundException notThere) {
			state = "no DH";
		} catch (ReflectiveOperationException | RuntimeException | LinkageError err) {
			state = "DH's renderingEnabled not found: " + err;
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: {}", state);
		}
		return entry;
	}
}
