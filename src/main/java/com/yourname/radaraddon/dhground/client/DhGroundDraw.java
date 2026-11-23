package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundTile;
import java.awt.Color;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * PL-024 B: Distant Horizons' own interface for other mods, reached by name (this mod is not built against it, and
 * runs without it). Three things are asked of it: the handle of the world the client is in; to draw a group of boxes
 * and to take one away again; and whether it has far terrain of its own at a place.
 * <p>
 * Whatever is not found (another version of Distant Horizons) makes the whole of it unusable, said once in the log
 * and in {@link #problem}; nothing is drawn then and nothing breaks.
 */
public final class DhGroundDraw {
	private static final String API = "com.seibel.distanthorizons.api.";
	private static boolean looked, usable;
	private static volatile String problem = "not looked yet";
	private static Field worldProxy, factory, repo, success, payload;
	private static Method worldLoaded, allLevels, singleLevel, wrapped, register, add, remove, createGroup, skyLight, blockLight, id, column;
	private static Constructor<?> vec, box;
	private static Class<?> material;

	private DhGroundDraw() {
	}

	public static String problem() {
		return problem;
	}

	private static synchronized boolean usable() {
		if (looked) return usable;
		looked = true;
		try {
			ClassLoader l = DhGroundDraw.class.getClassLoader();
			Class<?> delayed = Class.forName(API + "DhApi$Delayed", false, l);
			worldProxy = delayed.getField("worldProxy");
			factory = delayed.getField("customRenderObjectFactory");
			repo = delayed.getField("terrainRepo");
			Class<?> proxy = Class.forName(API + "interfaces.world.IDhApiWorldProxy", false, l), level = Class.forName(API + "interfaces.world.IDhApiLevelWrapper", false, l);
			worldLoaded = proxy.getMethod("worldLoaded");
			allLevels = proxy.getMethod("getAllLoadedLevelWrappers");
			singleLevel = proxy.getMethod("getSinglePlayerLevel");
			wrapped = Class.forName(API + "interfaces.IDhApiUnsafeWrapper", false, l).getMethod("getWrappedMcObject");
			register = level.getMethod("getRenderRegister");
			Class<?> group = Class.forName(API + "interfaces.render.IDhApiRenderableBoxGroup", false, l), reg = Class.forName(API + "interfaces.render.IDhApiCustomRenderRegister", false, l);
			add = reg.getMethod("add", group);
			remove = reg.getMethod("remove", long.class);
			createGroup = Class.forName(API + "interfaces.render.IDhApiCustomRenderObjectFactory", false, l).getMethod("createAbsolutePositionedGroup", String.class, List.class);
			skyLight = group.getMethod("setSkyLight", int.class);
			blockLight = group.getMethod("setBlockLight", int.class);
			id = group.getMethod("getId");
			Class<?> v = Class.forName(API + "objects.math.DhApiVec3d", false, l);
			vec = v.getConstructor(double.class, double.class, double.class);
			material = Class.forName(API + "enums.rendering.EDhApiBlockMaterial", false, l);
			box = Class.forName(API + "objects.render.DhApiRenderableBox", false, l).getConstructor(v, v, Color.class, material);
			Class<?> terrain = Class.forName(API + "interfaces.data.IDhApiTerrainDataRepo", false, l), cache = Class.forName(API + "interfaces.data.IDhApiTerrainDataCache", false, l);
			column = terrain.getMethod("getColumnDataAtBlockPos", level, int.class, int.class, cache);
			Class<?> result = Class.forName(API + "objects.DhApiResult", false, l);
			success = result.getField("success");
			payload = result.getField("payload");
			usable = true;
			problem = "";
		} catch (Throwable t) {
			problem = "this version of Distant Horizons has not got what is needed (" + t + ")";
			RadarAddonMod.LOGGER.warn("[DhGround] rough ground cannot be drawn: {}", problem);
		}
		return usable;
	}

	/** Distant Horizons' handle of this client world, or null while it has none (it makes one a moment after the world is entered). */
	public static Object level(Object clientLevel) {
		if (!usable()) return null;
		try {
			Object proxy = worldProxy.get(null);
			if (proxy == null || !(Boolean) worldLoaded.invoke(proxy)) return null;
			for (Object w : (Iterable<?>) allLevels.invoke(proxy)) if (wrapped.invoke(w) == clientLevel) return w;
			// (in single player the list is of the server's worlds; the client's own is had this way)
			Object own = singleLevel.invoke(proxy);
			return own != null && wrapped.invoke(own) == clientLevel ? own : null;
		} catch (Throwable t) {
			return null;
		}
	}

	/**
	 * Has Distant Horizons far terrain of its own in the column at (x, z)? 1 yes, 0 no, -1 it could not say. Reads its
	 * database (and nothing is kept of what was read: asked again later, the answer is of then): not for the client's
	 * own thread.
	 */
	public static int hasData(Object level, int x, int z) {
		try {
			Object r = column.invoke(repo.get(null), level, x, z, null);
			if (r == null || !(Boolean) success.get(r)) return -1;
			Object columns = payload.get(r);
			return columns instanceof Object[] a && a.length > 0 ? 1 : 0;
		} catch (Throwable t) {
			return -1;
		}
	}

	/** Nothing of this tile has ground: there is nothing to draw, and no group was made. */
	public static final long NOTHING = -2;

	/** DH-B2-P2 render: this tile's boxes (Distant Horizons' objects, not drawn yet); empty when it has no ground, null when they could not be made. Any thread. */
	public static List<Object> boxes(DhGroundTile t, DhGroundLook[] looks) {
		if (!usable()) return null;
		try {
			int n = DhGroundTile.N, cell = t.cell(), x0 = t.tx * t.size(), z0 = t.tz * t.size();
			List<Object> boxes = new ArrayList<>(n * n);
			for (int i = 0; i < n; i++) {
				for (int j = 0; j < n; j++) {
					if (!t.has(i, j)) continue;
					DhGroundLook look = looks[i * n + j];
					int x = x0 + i * cell, z = z0 + j * cell, top = t.height(i, j), foot = t.foot(i, j), rgb;
					String m;
					if (top < t.sea) {
						rgb = look.water;
						m = "WATER";
						top = t.sea;
						foot = Math.min(foot, t.sea - 2);
					} else {
						rgb = look.rgb;
						m = look.material;
						top += look.lift;
					}
					rgb = DhGroundLook.varied(rgb, x, z);
					boxes.add(box.newInstance(vec.newInstance((double) x, (double) foot, (double) z), vec.newInstance((double) (x + cell), (double) top, (double) (z + cell)), new Color(rgb), material(m)));
				}
			}
			return boxes;
		} catch (Throwable error) {
			problem = "Distant Horizons would not make the boxes of a tile (" + (error.getCause() != null ? error.getCause() : error) + ")";
			return null;
		}
	}

	/** Has Distant Horizons draw these boxes as one group; its number, -1 when it could not. Any thread. */
	public static long group(Object level, String name, List<Object> boxes) {
		try {
			Object group = createGroup.invoke(factory.get(null), name, boxes);
			skyLight.invoke(group, 15);
			blockLight.invoke(group, 0);
			add.invoke(register.invoke(level), group);
			return (Long) id.invoke(group);
		} catch (Throwable error) {
			problem = "Distant Horizons would not draw a group (" + (error.getCause() != null ? error.getCause() : error) + ")";
			return -1;
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Object material(String name) {
		try {
			return Enum.valueOf((Class<Enum>) material, name);
		} catch (IllegalArgumentException e) {
			return Enum.valueOf((Class<Enum>) material, "UNKNOWN");
		}
	}

	/** False: Distant Horizons would not (the world the group was drawn in is gone, and the group with it; or something else: counted by the caller). */
	public static boolean remove(Object level, long group) {
		try {
			remove.invoke(register.invoke(level), group);
			return true;
		} catch (Throwable t) {
			return false;
		}
	}
}
