package com.yourname.radaraddon.activity;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Unit;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;

/**
 * 活动维热重置：先卸掉内存区块并关掉 MCA 句柄，再覆盖磁盘。
 * 只拷文件不卸块的话，出生点附近会一直显示重置前的样子。顶层类，禁止内部 record。
 */
public final class ActivityLiveRestore {

	private static final int UNLOAD_LOOPS = 80;

	private ActivityLiveRestore() {}

	@Nullable
	public static Path peekWorldDir(ServerLevel dim) {
		try {
			Object worker = findIoWorker(dim.getChunkSource().chunkMap);
			Object storage = typedField(worker, RegionFileStorage.class, "storage", "f_63525_");
			Object folder = typedField(storage, Path.class, "folder", "f_63699_");
			if (folder instanceof Path regionDir) {
				Path parent = regionDir.getParent();
				if (parent != null) return parent;
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] peekWorldDir: {}", t.toString());
		}
		return null;
	}

	public static boolean unloadAll(ServerLevel dim) {
		if (dim == null) return false;
		ServerChunkCache src = dim.getChunkSource();
		unforceAll(dim);
		src.removeTicketsOnClosing();
		stripTickets(src);
		int left = 0;
		for (int i = 0; i < UNLOAD_LOOPS; i++) {
			try {
				src.tick(() -> true, false);
			} catch (Throwable t) {
				RadarAddonMod.LOGGER.debug("[activity] chunk tick unload: {}", t.toString());
			}
			drainTasks(src);
			tickEntities(dim);
			left = src.getLoadedChunksCount();
			if (left <= 0 && !src.chunkMap.hasWork()) break;
		}
		try {
			src.save(true);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] flush before close: {}", t.toString());
		}
		drainTasks(src);
		left = src.getLoadedChunksCount();
		RadarAddonMod.LOGGER.info("[activity] unload leftover chunks={}", left);
		return left <= 0;
	}

	public static void closeRegionHandles(ServerLevel dim) {
		if (dim == null) return;
		closeWorker(findIoWorker(dim.getChunkSource().chunkMap));
		closeWorker(findPoiWorker(dim));
		closeWorker(findEntityWorker(dim));
		clearEntityEmptyCache(dim);
		clearPoiMemory(dim);
	}

	public static void reopenSpawn(ServerLevel dim) {
		if (dim == null) return;
		BlockPos spawn = dim.getSharedSpawnPos();
		if (spawn == null) spawn = ActivityDim.spawnPos();
		dim.getChunkSource().addRegionTicket(TicketType.START, new ChunkPos(spawn), 11, Unit.INSTANCE);
	}

	private static void unforceAll(ServerLevel dim) {
		try {
			long[] packed = dim.getForcedChunks().toLongArray();
			for (long p : packed) {
				dim.setChunkForced(ChunkPos.getX(p), ChunkPos.getZ(p), false);
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] unforce: {}", t.toString());
		}
	}

	private static void stripTickets(ServerChunkCache src) {
		try {
			Object dm = src.chunkMap.getDistanceManager();
			clearMapField(dm, "tickets", "f_140773_");
			clearMapField(dm, "forcedTickets", "f_183899_");
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] strip tickets: {}", t.toString());
		}
	}

	private static void drainTasks(ServerChunkCache src) {
		try {
			for (int i = 0; i < 256 && src.pollTask(); i++) {
			}
		} catch (Throwable ignored) {
		}
	}

	private static void tickEntities(ServerLevel dim) {
		try {
			Object em = typedField(dim, Object.class, "entityManager", "f_143244_");
			if (em != null) {
				em.getClass().getMethod("tick").invoke(em);
			}
		} catch (Throwable ignored) {
		}
	}

	@Nullable
	private static Object findIoWorker(ChunkMap map) {
		return typedField(map, IOWorker.class, "worker", "f_63499_");
	}

	@Nullable
	private static Object findPoiWorker(ServerLevel dim) {
		try {
			return typedField(dim.getPoiManager(), IOWorker.class, "worker", "f_63786_");
		} catch (Throwable t) {
			return null;
		}
	}

	@Nullable
	private static Object findEntityWorker(ServerLevel dim) {
		try {
			Object em = typedField(dim, Object.class, "entityManager", "f_143244_");
			if (em == null) return null;
			Object storage = typedField(em, Object.class, "permanentStorage", "f_157496_");
			if (storage == null) return null;
			return typedField(storage, IOWorker.class, "worker", "f_156545_");
		} catch (Throwable t) {
			return null;
		}
	}

	private static void closeWorker(@Nullable Object worker) {
		if (worker == null) return;
		try {
			Object pending = typedField(worker, Map.class, "pendingWrites", "f_63513_");
			if (pending instanceof Map<?, ?> map) map.clear();
		} catch (Throwable ignored) {
		}
		try {
			Object storage = typedField(worker, RegionFileStorage.class, "storage", "f_63525_");
			if (storage != null) {
				try {
					storage.getClass().getMethod("flush").invoke(storage);
				} catch (Throwable ignored) {
				}
				try {
					storage.getClass().getMethod("close").invoke(storage);
				} catch (Throwable ignored) {
				}
				clearMapField(storage, "regionCache", "f_63698_");
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] close worker: {}", t.toString());
		}
	}

	private static void clearEntityEmptyCache(ServerLevel dim) {
		try {
			Object em = typedField(dim, Object.class, "entityManager", "f_143244_");
			if (em == null) return;
			Object storage = typedField(em, Object.class, "permanentStorage", "f_157496_");
			Object empty = typedField(storage, Object.class, "emptyChunks", "f_156546_");
			if (empty instanceof Collection<?> c) c.clear();
			else if (empty != null) {
				try {
					empty.getClass().getMethod("clear").invoke(empty);
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable ignored) {
		}
	}

	private static void clearPoiMemory(ServerLevel dim) {
		try {
			Object poi = dim.getPoiManager();
			clearMapField(poi, "storage", "f_63785_");
			Object dirty = typedField(poi, Object.class, "dirty", "f_63787_");
			if (dirty != null) {
				try {
					dirty.getClass().getMethod("clear").invoke(dirty);
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable ignored) {
		}
	}

	private static void clearMapField(Object inst, String... names) {
		Object raw = typedField(inst, Object.class, names);
		if (raw instanceof Map<?, ?> map) {
			map.clear();
			return;
		}
		if (raw != null) {
			try {
				raw.getClass().getMethod("clear").invoke(raw);
			} catch (Throwable ignored) {
			}
		}
	}

	@Nullable
	private static Object typedField(Object inst, Class<?> want, String... names) {
		if (inst == null) return null;
		Class<?> c = inst.getClass();
		while (c != null && c != Object.class) {
			for (String n : names) {
				if (n == null) continue;
				try {
					Field f = c.getDeclaredField(n);
					f.setAccessible(true);
					return f.get(inst);
				} catch (NoSuchFieldException ignored) {
				} catch (Throwable t) {
					return null;
				}
			}
			c = c.getSuperclass();
		}
		c = inst.getClass();
		while (c != null && c != Object.class) {
			for (Field f : c.getDeclaredFields()) {
				if (want == Object.class || want.isAssignableFrom(f.getType())) {
					if (want == Object.class && names.length > 0) continue;
					f.setAccessible(true);
					try {
						return f.get(inst);
					} catch (Throwable ignored) {
					}
				}
			}
			c = c.getSuperclass();
		}
		return null;
	}
}
