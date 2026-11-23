package com.yourname.radaraddon.airc.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

/**
 * AIRC-VIS-1: the five pieces of GL state the chambers' drawing touches (depth test, depth writes, blending, culling, colour
 * writes), taken as {@link GlStateManager} holds them on the way in and put back as they were on the way out. Nothing is
 * taken to be at its default: the stage may hand over any of them (an earlier mod, or a shader pack, may have left them so).
 *
 * The values are read from GlStateManager's own record (what every later {@link RenderSystem} call compares against), by
 * type, not by name (its fields have run-time names); if that record cannot be reached, from GL itself. A top-level class,
 * one instance per caller, reused frame after frame: nothing is allocated in a frame.
 */
public final class AircGlState {
	/** BooleanState.enabled; DepthState.mask; ColorMask's red, green, blue, alpha (in that order, as declared). */
	private static final Field ENABLED, DEPTH_MASK;
	private static final Field[] COLOUR = new Field[4];
	/** GlStateManager's depth state, its depth-test switch, its blend and cull switches, its colour mask. */
	private static final Object DEPTH, DEPTH_SWITCH, BLEND_SWITCH, CULL_SWITCH, COLOUR_MASK;
	private static final boolean CACHED;

	static {
		Field enabled = null, depthMask = null;
		Object depth = null, depthSwitch = null, blendSwitch = null, cullSwitch = null, colour = null;
		boolean ok = false;
		try {
			Object blend = null, cull = null;
			for (Field f : GlStateManager.class.getDeclaredFields()) {
				if (!Modifier.isStatic(f.getModifiers())) continue;
				String type = f.getType().getName();
				if (type.endsWith("$DepthState")) depth = get(f, null);
				else if (type.endsWith("$BlendState")) blend = get(f, null);
				else if (type.endsWith("$CullState")) cull = get(f, null);
				else if (type.endsWith("$ColorMask")) colour = get(f, null);
			}
			if (depth != null && blend != null && cull != null && colour != null) {
				depthSwitch = get(only(depth.getClass(), "$BooleanState"), depth);
				blendSwitch = get(only(blend.getClass(), "$BooleanState"), blend);
				cullSwitch = get(only(cull.getClass(), "$BooleanState"), cull);
				depthMask = only(depth.getClass(), "boolean");
				enabled = only(depthSwitch.getClass(), "boolean");
				int k = 0;
				for (Field f : colour.getClass().getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers()) && f.getType() == boolean.class && k < 4) COLOUR[k++] = open(f);
				ok = k == 4 && depthMask != null && enabled != null;
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[AIRC] GlStateManager's record could not be read; the chambers' drawing reads GL itself instead", t);
			ok = false;
		}
		CACHED = ok;
		ENABLED = enabled;
		DEPTH_MASK = depthMask;
		DEPTH = depth;
		DEPTH_SWITCH = depthSwitch;
		BLEND_SWITCH = blendSwitch;
		CULL_SWITCH = cullSwitch;
		COLOUR_MASK = colour;
	}

	/** The one instance field of that type in the class (null if none, or more than one). */
	private static Field only(Class<?> in, String type) {
		Field found = null;
		for (Field f : in.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers())) continue;
			if (type.startsWith("$") ? f.getType().getName().endsWith(type) : f.getType().getName().equals(type)) {
				if (found != null) return null;
				found = f;
			}
		}
		return found == null ? null : open(found);
	}

	private static Field open(Field f) {
		f.setAccessible(true);
		return f;
	}

	private static Object get(Field f, Object of) throws IllegalAccessException {
		f.setAccessible(true);
		return f.get(of);
	}

	/** Whether the values come from GlStateManager's record (else from GL). */
	public static boolean cached() {
		return CACHED;
	}

	public boolean depthTest, depthMask, blend, cull;
	public final boolean[] colour = new boolean[4];

	/** Takes the five as they stand now. */
	public AircGlState take() {
		if (CACHED) {
			try {
				depthTest = ENABLED.getBoolean(DEPTH_SWITCH);
				depthMask = DEPTH_MASK.getBoolean(DEPTH);
				blend = ENABLED.getBoolean(BLEND_SWITCH);
				cull = ENABLED.getBoolean(CULL_SWITCH);
				for (int i = 0; i < 4; i++) colour[i] = COLOUR[i].getBoolean(COLOUR_MASK);
				return this;
			} catch (Throwable ignored) {
				// read GL instead
			}
		}
		return takeFromGl();
	}

	/** The same five, asked of GL itself (what the tests compare against, and the fallback). */
	public AircGlState takeFromGl() {
		depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
		depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		blend = GL11.glIsEnabled(GL11.GL_BLEND);
		cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			ByteBuffer mask = stack.malloc(4);
			GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
			for (int i = 0; i < 4; i++) colour[i] = mask.get(i) != 0;
		}
		return this;
	}

	/** Puts the five back as they were taken. */
	public void put() {
		if (depthTest) RenderSystem.enableDepthTest();
		else RenderSystem.disableDepthTest();
		RenderSystem.depthMask(depthMask);
		if (blend) RenderSystem.enableBlend();
		else RenderSystem.disableBlend();
		if (cull) RenderSystem.enableCull();
		else RenderSystem.disableCull();
		RenderSystem.colorMask(colour[0], colour[1], colour[2], colour[3]);
	}

	public boolean same(AircGlState o) {
		return depthTest == o.depthTest && depthMask == o.depthMask && blend == o.blend && cull == o.cull && colour[0] == o.colour[0] && colour[1] == o.colour[1] && colour[2] == o.colour[2] && colour[3] == o.colour[3];
	}

	@Override
	public String toString() {
		return "depthTest=" + depthTest + " depthMask=" + depthMask + " blend=" + blend + " cull=" + cull + " colour=" + (colour[0] ? 1 : 0) + (colour[1] ? 1 : 0) + (colour[2] ? 1 : 0) + (colour[3] ? 1 : 0);
	}
}
