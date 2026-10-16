package com.yourname.radaraddon.deadlystrike.v2;

import java.util.HashMap;
import java.util.Map;

/** Ship to running brain. A new world must call {@link #clear()} so an old ship id cannot resume. */
public final class DsV2Bindings {
	private static final Map<Long, DsBrainRuntime> BRAINS = new HashMap<>();
	private static final Map<Long, DsSituationSnapshot> SNAPS = new HashMap<>();
	private static final Map<Long, DsAiAsset> ASSETS = new HashMap<>();
	private static final Map<Long, DsCompiledBrain> PENDING = new HashMap<>();
	private static final Map<Long, DsAiAsset> PENDING_ASSETS = new HashMap<>();
	private static final Map<Long, Boolean> BROKEN = new HashMap<>();

	private DsV2Bindings() {
	}

	public static void bind(long shipId, DsBrainRuntime runtime) {
		if (shipId == 0L || runtime == null) {
			return;
		}
		BRAINS.put(shipId, runtime);
		BROKEN.remove(shipId);
	}

	public static void situation(long shipId, DsSituationSnapshot snap) {
		if (shipId != 0L) {
			SNAPS.put(shipId, snap);
		}
	}

	public static DsBrainRuntime get(long shipId) {
		return BRAINS.get(shipId);
	}

	public static DsSituationSnapshot situation(long shipId) {
		return SNAPS.get(shipId);
	}

	public static void queue(long shipId, DsCompiledBrain brain, DsAiAsset asset) {
		if (shipId == 0L || brain == null) {
			return;
		}
		PENDING.put(shipId, brain);
		if (asset != null) {
			PENDING_ASSETS.put(shipId, asset);
		}
	}

	public static boolean engaged(long shipId) {
		return BRAINS.containsKey(shipId) || BROKEN.containsKey(shipId) || PENDING.containsKey(shipId);
	}

	public static void holdBroken(long shipId) {
		if (shipId != 0L) {
			BROKEN.put(shipId, Boolean.TRUE);
		}
	}

	public static boolean poll(long shipId) {
		DsCompiledBrain next = PENDING.remove(shipId);
		if (next == null) {
			return false;
		}
		DsBrainRuntime old = BRAINS.get(shipId);
		if (old != null && next.contentHash.equals(old.compiled.contentHash)) {
			DsAiAsset same = PENDING_ASSETS.remove(shipId);
			if (same != null) {
				remember(shipId, same);
			}
			return true;
		}
		bind(shipId, new DsBrainRuntime(next, old));
		DsAiAsset asset = PENDING_ASSETS.remove(shipId);
		if (asset != null) {
			remember(shipId, asset);
		}
		return true;
	}

	public static void remember(long shipId, DsAiAsset asset) {
		if (shipId != 0L && asset != null) {
			ASSETS.put(shipId, asset);
		}
	}

	public static DsAiAsset asset(long shipId) {
		return ASSETS.get(shipId);
	}

	public static void unbind(long shipId) {
		BRAINS.remove(shipId);
		SNAPS.remove(shipId);
		ASSETS.remove(shipId);
		PENDING.remove(shipId);
		PENDING_ASSETS.remove(shipId);
		BROKEN.remove(shipId);
		DsMountStock.release(shipId);
	}

	public static void clear() {
		BRAINS.clear();
		SNAPS.clear();
		ASSETS.clear();
		PENDING.clear();
		PENDING_ASSETS.clear();
		BROKEN.clear();
		DsMountStock.clear();
		DsSalvoWindows.clear();
		DsMineLines.clear();
	}
}
