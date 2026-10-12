package com.yourname.radaraddon.client;

import com.yourname.radaraddon.ai.AiLockWarnSnap;
import com.yourname.radaraddon.network.AiLockWarnPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 客户端锁定光柱缓存。非 EventBus。 */
public final class AiLockWarnClient {

	private static final Map<Long, AiLockWarnSnap> BY_SOURCE = new ConcurrentHashMap<>();
	private static final long TTL_MS = 1200L;

	private AiLockWarnClient() {}

	public static void apply(AiLockWarnPacket pkt) {
		if (pkt == null) return;
		long key = pkt.source.asLong();
		if (!pkt.active) {
			BY_SOURCE.remove(key);
			return;
		}
		AiLockWarnSnap snap = pkt.snap();
		snap.untilMs = System.currentTimeMillis() + TTL_MS;
		BY_SOURCE.put(key, snap);
	}

	public static void clear() {
		BY_SOURCE.clear();
	}

	public static List<AiLockWarnSnap> visible() {
		long now = System.currentTimeMillis();
		List<AiLockWarnSnap> out = new ArrayList<>();
		BY_SOURCE.entrySet().removeIf(e -> e.getValue() == null || e.getValue().untilMs < now || !e.getValue().active);
		for (AiLockWarnSnap s : BY_SOURCE.values()) {
			if (s != null && s.active) out.add(s);
		}
		return out;
	}

	public static AiLockWarnSnap loudestForShip(long shipId) {
		AiLockWarnSnap best = null;
		float bestU = -1f;
		for (AiLockWarnSnap s : visible()) {
			if (s.shipId != shipId) continue;
			float u = s.urgency();
			if (u > bestU) {
				bestU = u;
				best = s;
			}
		}
		return best;
	}
}
