package com.yourname.radaraddon.dhground.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * FM2-1a (FAR-MESH 2.0 spike, AIRC 11-25): a read-only adapter onto Distant Horizons' own terrain data, by its public API only
 * (DhApi.Delayed.terrainRepo, IDhApiTerrainDataRepo.getDhGroundDhColumnDataAtBlockPos with a soft cache), through reflection (DH is not
 * a compile dependency; absent or another version: unavailable, said once). NOT wired into the mesh: /radar_farmesh dhprobe
 * uses it (DhGroundDhProbe) to measure what it can give.
 * <p>
 * What DH 2.4.5-b does under the call (read from its bytecode, 11-25): the repo finds the level, asks its full-data provider
 * for the 64 x 64 section holding the column (detail 6, full resolution) with getAsync(section).get(): a read from DH's own
 * database on DH's file-handler threads, the caller BLOCKED until it is read; nothing is generated for the call (a missing
 * section: "no data"). The column comes back as DH's vertical segments, top down: [bottomY, topY) with one block state (air,
 * liquid, solid, its id string) and one biome each, and light levels. So: any thread but the render thread (it blocks on disk);
 * a soft cache keeps the section between columns (without one every column reads its section again).
 * <p>
 * One worker thread of its own (never the render thread). Top-level (project rule).
 */
public final class DhGroundDhTerrain {
	private static boolean bound, disabled;
	private static Object repo, worldProxy;
	private static Method mDhGroundDhColumn, mCreateCache, mCacheClear, mAllLevels, mSingleLevel, mDimName, mIsAir, mIsLiquid, mIsSolid, mSerial, mBiomeName;
	private static Field fSuccess, fPayload, fBottomY, fTopY, fBlock, fBiome;

	/** Reads by surface() that threw (not "no data"). */
	public static volatile long surfaceErrors;

	private DhGroundDhTerrain() {
	}

	/** Is the API there (Distant Horizons loaded, these names found)? Any thread. */
	public static synchronized boolean available() {
		bind();
		return !disabled && repo != null && worldProxy != null && mDhGroundDhColumn != null;
	}

	private static void bind() {
		if (bound || disabled) return;
		try {
			if (!net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons")) {
				disabled = true;
				return;
			}
			Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
			repo = delayed.getField("terrainRepo").get(null);
			worldProxy = delayed.getField("worldProxy").get(null);
			if (repo == null || worldProxy == null) return;
			Class<?> repoIf = Class.forName("com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataRepo");
			Class<?> levelCl = Class.forName("com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper");
			Class<?> cacheCl = Class.forName("com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache");
			mDhGroundDhColumn = repoIf.getMethod("getColumnDataAtBlockPos", levelCl, int.class, int.class, cacheCl);
			mCreateCache = repoIf.getMethod("createSoftCache");
			mCacheClear = cacheCl.getMethod("clear");
			Class<?> proxyIf = Class.forName("com.seibel.distanthorizons.api.interfaces.world.IDhApiWorldProxy");
			mAllLevels = proxyIf.getMethod("getAllLoadedLevelWrappers");
			mSingleLevel = proxyIf.getMethod("getSinglePlayerLevel");
			mDimName = levelCl.getMethod("getDimensionName");
			Class<?> bsw = Class.forName("com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper");
			mIsAir = bsw.getMethod("isAir");
			mIsLiquid = bsw.getMethod("isLiquid");
			mIsSolid = bsw.getMethod("isSolid");
			mSerial = bsw.getMethod("getSerialString");
			mBiomeName = Class.forName("com.seibel.distanthorizons.api.interfaces.block.IDhApiBiomeWrapper").getMethod("getName");
			Class<?> resultCl = Class.forName("com.seibel.distanthorizons.api.objects.DhApiResult");
			fSuccess = resultCl.getField("success");
			fPayload = resultCl.getField("payload");
			Class<?> pt = Class.forName("com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint");
			fBottomY = pt.getField("bottomYBlockPos");
			fTopY = pt.getField("topYBlockPos");
			fBlock = pt.getField("blockStateWrapper");
			fBiome = pt.getField("biomeWrapper");
			bound = true;
		} catch (Throwable notThere) {
			disabled = true;
			com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[DhGround] FM2-1a: Distant Horizons' terrain data API not usable here ({}); nothing read", notThere.toString());
		}
	}

	/** DH's level wrapper for a dimension name (e.g. "minecraft:overworld"), or null. Any thread. */
	public static Object level(String dimension) {
		if (!available()) return null;
		try {
			Object all = mAllLevels.invoke(worldProxy);
			if (all instanceof Iterable<?> it) for (Object w : it) if (dimension.equals(mDimName.invoke(w))) return w;
			Object single = mSingleLevel.invoke(worldProxy);
			if (single != null && dimension.equals(mDimName.invoke(single))) return single;
		} catch (Throwable ignored) {
			// (no world yet, or a level not loaded: none)
		}
		return null;
	}

	/** A soft cache to pass to column() for one batch (sections kept between its columns), or null. */
	public static Object cache() {
		try {
			return available() ? mCreateCache.invoke(repo) : null;
		} catch (Throwable e) {
			return null;
		}
	}

	public static void clear(Object cache) {
		try {
			if (cache != null) mCacheClear.invoke(cache);
		} catch (Throwable ignored) {
			// (nothing kept)
		}
	}

	/** DhGroundDhColumn (x, z) as DH has it. BLOCKS on DH's disk read: never on the render thread. */
	public static DhGroundDhColumn column(Object level, int x, int z, Object cache) {
		DhGroundDhColumn c = new DhGroundDhColumn();
		if (level == null || !available()) return c;
		try {
			Object result = mDhGroundDhColumn.invoke(repo, level, x, z, cache);
			if (result == null || !(Boolean) fSuccess.get(result)) return c;
			Object payload = fPayload.get(result);
			if (!(payload instanceof Object[] points)) return c;
			c.segments = points.length;
			for (Object p : points) {
				if (p == null) continue;
				Object block = fBlock.get(p);
				if (block == null || (Boolean) mIsAir.invoke(block)) continue;
				int topY = fTopY.getInt(p);
				boolean liquid = (Boolean) mIsLiquid.invoke(block), solid = !liquid && (Boolean) mIsSolid.invoke(block);
				if (Double.isNaN(c.top) || topY > c.top) {
					c.top = topY;
					c.liquidTop = liquid;
					c.block = String.valueOf(mSerial.invoke(block));
					Object biome = fBiome.get(p);
					c.biome = biome == null ? "" : String.valueOf(mBiomeName.invoke(biome));
				}
				if (solid && (Double.isNaN(c.solidTop) || topY > c.solidTop)) c.solidTop = topY;
			}
			c.found = !Double.isNaN(c.top);
		} catch (Throwable e) {
			c.found = false;
		}
		return c;
	}
	/**
	 * Column (x, z)'s ground and water as DhGroundSurfaceRule has them from DH's runs ({ground, water, flags}; DhGroundL1.kind and
	 * runs), or null: nothing there in DH's data (no section, or no ground). BLOCKS on DH's disk read: never on the render thread.
	 */
	public static int[] surface(Object level, int x, int z, Object cache) {
		return readSurface(level, x, z, cache, false);
	}

	/** Same read with measured crown height attached; no additional DH query. */
	public static int[] surfaceWithCanopy(Object level, int x, int z, Object cache) {
		return readSurface(level, x, z, cache, true);
	}

	private static int[] readSurface(Object level, int x, int z, Object cache, boolean canopy) {
		if (level == null || !available()) return null;
		try {
			Object result = mDhGroundDhColumn.invoke(repo, level, x, z, cache);
			if (result == null || !(Boolean) fSuccess.get(result)) return null;
			Object payload = fPayload.get(result);
			if (!(payload instanceof Object[] points) || points.length == 0) return null;
			int[] bottom = new int[points.length], top = new int[points.length], kind = new int[points.length];
			int n = 0;
			for (Object p : points) {
				if (p == null) continue;
				Object block = fBlock.get(p);
				int b = fBottomY.getInt(p), t = fTopY.getInt(p);
				if (block == null || t <= b) continue;
				boolean air = (Boolean) mIsAir.invoke(block);
				if (air) continue;
				boolean liquid = (Boolean) mIsLiquid.invoke(block), solid = !liquid && (Boolean) mIsSolid.invoke(block);
				bottom[n] = b;
				top[n] = t;
				kind[n] = DhGroundL1.kind(false, liquid, solid, String.valueOf(mSerial.invoke(block)), t - b);
				n++;
			}
			if (n == 0) return null;
			int[][] runs = DhGroundL1.runs(bottom, top, kind, n);
			int[] out = canopy
				? com.yourname.radaraddon.dhground.DhGroundSurfaceRule.surfaceWithCanopyProfile(runs[0], runs[1], runs[2], runs[2].length)
				: com.yourname.radaraddon.dhground.DhGroundSurfaceRule.surface(runs[0], runs[1], runs[2], runs[2].length);
			return out == null || out[0] == com.yourname.radaraddon.dhground.DhGroundSurfaceRule.NO_WATER ? null : out;
		} catch (Throwable e) {
			// (not "nothing there": counted for the status, the first said in the log)
			if (surfaceErrors++ == 0) com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: reading a column of Distant Horizons' data failed ({}); counted from here on", e.toString());
			return null;
		}
	}
}
