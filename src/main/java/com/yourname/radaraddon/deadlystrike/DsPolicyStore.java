package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按船 id 记策略和程序。持久化由 GUI 方块负责。
 */
public final class DsPolicyStore {

	private static final long HOST_STALE_MS = 30000L;
	private static final ConcurrentHashMap<Long, DsEngagePolicy> POLICY = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, DsProgram> PROGRAM = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, BlockPos> HOST_POS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, String> HOST_DIM = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Boolean> HOST_AIR = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Boolean> HOST_BOMBER = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, String> HOST_SLUG = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, String> HOST_NS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, String> HOST_NAME = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> HOST_SEEN = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Boolean> WRITTEN = new ConcurrentHashMap<>();

	private DsPolicyStore() {
	}

	public static DsEngagePolicy policy(long shipId) {
		if (shipId <= 0L) {
			return DsEngagePolicy.fromDifficulty(2);
		}
		DsEngagePolicy p = POLICY.get(shipId);
		return p == null ? DsEngagePolicy.fromDifficulty(2) : p;
	}

	public static void setPolicy(long shipId, DsEngagePolicy policy) {
		if (shipId <= 0L) {
			return;
		}
		if (policy == null) {
			POLICY.remove(shipId);
			return;
		}
		POLICY.put(shipId, policy);
	}

	public static boolean hasOverride(long shipId) {
		return shipId > 0L && (POLICY.containsKey(shipId) || PROGRAM.containsKey(shipId));
	}

	public static DsProgram program(long shipId) {
		if (shipId <= 0L) {
			return DsEngageNearestProgram.INSTANCE;
		}
		DsProgram p = PROGRAM.get(shipId);
		return p == null ? DsEngageNearestProgram.INSTANCE : p;
	}

	public static void setProgram(long shipId, DsProgram program) {
		if (shipId <= 0L) {
			return;
		}
		if (program == null) {
			PROGRAM.remove(shipId);
			WRITTEN.remove(shipId);
			DsGraphCursor.clear(shipId);
			return;
		}
		DsProgram prev = PROGRAM.put(shipId, program);
		if (prev != program) {
			DsGraphCursor.clear(shipId);
		}
	}

	public static void markWritten(long shipId) {
		if (shipId > 0L) {
			WRITTEN.put(shipId, Boolean.TRUE);
		}
	}

	public static void clearWritten(long shipId) {
		if (shipId > 0L) {
			WRITTEN.remove(shipId);
		}
	}

	public static boolean written(long shipId) {
		return shipId > 0L && Boolean.TRUE.equals(WRITTEN.get(shipId));
	}

	public static void clear(long shipId) {
		POLICY.remove(shipId);
		PROGRAM.remove(shipId);
		WRITTEN.remove(shipId);
		DsGraphCursor.clear(shipId);
		DsVarStore.clear(shipId);
		forgetHost(shipId);
	}

	public static void rememberHost(long shipId, BlockPos pos, String dim, boolean air, boolean bomber, String slug) {
		if (shipId <= 0L || pos == null) {
			return;
		}
		HOST_POS.put(shipId, pos.immutable());
		HOST_DIM.put(shipId, dim == null ? "" : dim);
		HOST_AIR.put(shipId, air);
		HOST_BOMBER.put(shipId, bomber);
		HOST_SLUG.put(shipId, slug == null ? "" : slug);
		HOST_SEEN.put(shipId, System.currentTimeMillis());
		if ((HOST_NAME.get(shipId) == null || HOST_NAME.get(shipId).isBlank()) && slug != null && !slug.isBlank()) {
			rememberSchematic(shipId, DsRtbRefresh.nsOfSlug(slug), DsRtbRefresh.nameOfSlug(slug));
		}
	}

	public static void rememberSchematic(long shipId, String ns, String name) {
		if (shipId <= 0L) {
			return;
		}
		HOST_NS.put(shipId, ns == null || ns.isBlank() ? "default" : ns);
		HOST_NAME.put(shipId, name == null ? "" : name);
	}

	public static void forgetHost(long shipId) {
		HOST_POS.remove(shipId);
		HOST_DIM.remove(shipId);
		HOST_AIR.remove(shipId);
		HOST_BOMBER.remove(shipId);
		HOST_SLUG.remove(shipId);
		HOST_NS.remove(shipId);
		HOST_NAME.remove(shipId);
		HOST_SEEN.remove(shipId);
	}

	public static List<Long> liveHostIds() {
		long now = System.currentTimeMillis();
		List<Long> ids = new ArrayList<>();
		for (Long id : HOST_SEEN.keySet()) {
			if (id == null || id <= 0L) {
				continue;
			}
			Long seen = HOST_SEEN.get(id);
			if (seen == null || now - seen > HOST_STALE_MS) {
				forgetHost(id);
				continue;
			}
			ids.add(id);
		}
		return ids;
	}

	public static BlockPos hostPos(long shipId) {
		return HOST_POS.get(shipId);
	}

	public static String hostDim(long shipId) {
		String dim = HOST_DIM.get(shipId);
		return dim == null ? "" : dim;
	}

	public static boolean hostAir(long shipId) {
		Boolean v = HOST_AIR.get(shipId);
		return v == null || v;
	}

	public static boolean hostBomber(long shipId) {
		Boolean v = HOST_BOMBER.get(shipId);
		return v != null && v;
	}

	public static String hostSlug(long shipId) {
		String slug = HOST_SLUG.get(shipId);
		return slug == null ? "" : slug;
	}

	public static String hostNs(long shipId) {
		String ns = HOST_NS.get(shipId);
		return ns == null ? "" : ns;
	}

	public static String hostName(long shipId) {
		String name = HOST_NAME.get(shipId);
		return name == null ? "" : name;
	}

	public static long hostSeen(long shipId) {
		Long seen = HOST_SEEN.get(shipId);
		return seen == null ? 0L : seen;
	}
}
