package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundMerge;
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

	private static final int[][] NEXT = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
	/**
	 * Water is a slab under the surface, 2 to 8 blocks thick by the depth band, not a column down to the sea floor: Distant
	 * Horizons darkens its water by how thick it is, and the deep columns came out a dull grey green (container screenshots
	 * 11-23, where the deep sea was).
	 */
	static int waterFoot(int sea, int floor) {
		return sea - 2 - 2 * DhGroundLook.band(sea - floor);
	}

	/**
	 * The finest tier (cells of 8, the nearest half kilometre) merged along rows only by default: merged into rectangles the
	 * snowfields near by were big flat slabs, no finer than before (AIRC review 11-23). -Dradaraddon.dhground.finestMerge=full|rows|none.
	 */
	static final int FINEST_MERGE = switch (System.getProperty("radaraddon.dhground.finestMerge", "rows")) {
		case "full" -> DhGroundMerge.FULL;
		case "none" -> DhGroundMerge.NONE;
		default -> DhGroundMerge.ROWS;
	};

	/** Blocks a tier's tops are drawn lower than the tier below it. */
	private static final double TIER_DROP = 0.125;
	/** Blocks a tier's boxes are drawn narrower on each side than the tier below it. */
	private static final double SIDE_IN = 0.01;

	/** Nothing of this tile has ground: there is nothing to draw, and no group was made. */
	public static final long NOTHING = -2;

	/** DH-B2-P2 render: this tile's boxes (Distant Horizons' objects, not drawn yet); empty when it has no ground, null when they could not be made. Any thread. */
	public static List<Object> boxes(DhGroundTile t, DhGroundLook[] looks) {
		if (!usable()) return null;
		try {
			int n = DhGroundTile.N, cell = t.cell(), x0 = t.tx * t.size(), z0 = t.tz * t.size(), step = DhGroundMerge.step(t.tier);
			// (DH-B2-P2, PL-025 7c: cells drawn alike become one box; land tops rounded to the tier's step, the sea's not)
			int[] tops = new int[n * n], feet = new int[n * n], kinds = new int[n * n];
			boolean[] has = new boolean[n * n];
			java.util.List<int[]> palette = new ArrayList<>();
			java.util.List<String> materials = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				for (int j = 0; j < n; j++) {
					int c = i * n + j;
					if (!(has[c] = t.has(i, j))) continue;
					DhGroundLook look = looks[c];
					int top = t.height(i, j), foot = t.foot(i, j), rgb;
					String m;
					if (t.tier <= 1) {
						// (PL-025 7c a: the two near tiers look like where they are; see DhGroundLook.near)
						int steep = 0;
						boolean shore = false;
						for (int[] d : NEXT) {
							if (!t.has(i + d[0], j + d[1])) continue;
							int h = t.height(i + d[0], j + d[1]);
							steep = Math.max(steep, Math.abs(h - top));
							shore |= h < t.sea;
						}
						int[] near = DhGroundLook.near(look, top, t.sea, steep, cell, shore, x0 + i * cell, z0 + j * cell);
						rgb = near[0];
						if (top < t.sea) {
							m = "WATER";
							foot = waterFoot(t.sea, top);
							top = t.sea;
						} else {
							m = near[2] == 0 ? look.material : DhGroundLook.NEAR_MATERIALS[near[2]];
							top = DhGroundMerge.round(top + (look.lift > 0 && near[2] == 0 ? near[1] : 0), step);
							foot = Math.min(foot, top - 2);
						}
					} else if (top < t.sea) {
						rgb = DhGroundLook.water(look, t.sea - top);
						m = "WATER";
						foot = waterFoot(t.sea, top);
						top = t.sea;
					} else {
						rgb = look.rgb;
						m = look.material;
						// (the coarsest tier: woods not lifted; nobody sees tree tops 3 km off, and lifted they split merges: AIRC 11-23)
						top = DhGroundMerge.round(top + (t.tier >= DhGroundTile.BLOCK_TIERS - 1 ? 0 : look.lift), step);
						foot = Math.min(foot, top - 2);
					}
					int k = 0;
					while (k < palette.size() && !(palette.get(k)[0] == rgb && materials.get(k).equals(m))) k++;
					if (k == palette.size()) {
						palette.add(new int[] {rgb});
						materials.add(m);
					}
					tops[c] = top;
					feet[c] = foot;
					kinds[c] = k;
				}
			}
			int[] merged = DhGroundMerge.merge(n, tops, feet, kinds, has, t.tier == 0 ? FINEST_MERGE : DhGroundMerge.FULL);
			List<Object> boxes = new ArrayList<>(merged.length / 6);
			for (int b = 0; b < merged.length; b += 6) {
				int i0 = merged[b], j0 = merged[b + 1], i1 = merged[b + 2], j1 = merged[b + 3], top = merged[b + 4], foot = merged[b + 5], k = kinds[i0 * n + j0];
				int x = x0 + i0 * cell, z = z0 + j0 * cell;
				// (lighter or darker by the merged box, not by the cell: else nothing would merge)
				// (water not: one sea is one colour, or the merged strips show)
				int rgb = "WATER".equals(materials.get(k)) ? palette.get(k)[0] : DhGroundLook.varied(palette.get(k)[0], x, z);
				// (a coarser tier a little lower: while a coarse tile and the finer ones that replace it are both drawn, the finer tops win,
				// no speckled water where the two sea surfaces were at the same height; container screenshots 11-23)
				double y = top - TIER_DROP * t.tier, in = SIDE_IN * t.tier;
				// (and a hair narrower: where a coarse tile and the finer ones replacing it are both drawn, their outer side faces stood in
				// one plane and flickered as fine stripes on cliffs; AIRC review 11-23)
				boxes.add(box.newInstance(vec.newInstance(x + in, (double) foot, z + in), vec.newInstance(x0 + i1 * cell - in, y, z0 + j1 * cell - in), new Color(rgb), material(materials.get(k))));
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
