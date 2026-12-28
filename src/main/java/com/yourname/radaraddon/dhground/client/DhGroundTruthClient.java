package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import com.yourname.radaraddon.dhground.DhGroundTruthPacket;
import java.util.LinkedHashMap;

/**
 * FM2-1b (11-25): the true columns (L0) the server sent, waiting for the mesh to lay them into its tiles (DhGroundTruthApply,
 * the client's render side: DhGroundMesh puts the new tiles in, marks the tiers, morphs). Client thread in, client thread out.
 */
public final class DhGroundTruthClient {
	private DhGroundTruthClient() {
	}

	// Only enqueueWork and the client tick touch these queues. Preserve FIFO within
	// each band and reserve every fourth take for distant columns under sustained load.
	private static final LinkedHashMap<DhGroundColumnKey, Object[]> NEAR = new LinkedHashMap<>();
	private static final LinkedHashMap<DhGroundColumnKey, Object[]> FAR = new LinkedHashMap<>();
	public static final int MOST = 65536;
	public static long received, droppedOver;
	private static double viewerX, viewerZ;
	private static int turn;

	static void camera(double x, double z) { viewerX = x; viewerZ = z; }

	static void received(DhGroundTruthPacket m) {
		for (int i = 0; i < m.size(); i++) {
			received++;
			int x = m.x[i], z = m.z[i];
			var key = new DhGroundColumnKey(m.world, x, z, DhGroundTruthApply.L0);
			var column = new DhGroundTruthApply.Column(x, z, m.ground[i], m.water[i], DhGroundTruthApply.L0);
			double dx = x - viewerX, dz = z - viewerZ;
			boolean close = dx * dx + dz * dz <= 512.0 * 512.0;
			var target = close ? NEAR : FAR;
			Object[] item = target.get(key);
			if (item == null) item = (close ? FAR : NEAR).remove(key);
			if (item == null) {
				if (NEAR.size() + FAR.size() >= MOST) {
					poll(FAR.isEmpty() ? NEAR : FAR);
					droppedOver++;
				}
				item = new Object[]{m.world, column};
			} else item[1] = column;
			target.put(key, item);
		}
	}

	private static Object[] poll(LinkedHashMap<DhGroundColumnKey, Object[]> queue) {
		return queue.remove(queue.keySet().iterator().next());
	}

	public static Object[] next() {
		if (NEAR.isEmpty()) return FAR.isEmpty() ? null : poll(FAR);
		return poll(FAR.isEmpty() || (++turn & 3) != 0 ? NEAR : FAR);
	}

	public static void clear() {
		NEAR.clear();
		FAR.clear();
		turn = 0;
	}
}
