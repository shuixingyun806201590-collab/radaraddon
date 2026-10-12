package com.yourname.radaraddon.vs2;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 维度遥测状态。必须独立顶层类，禁止 {@code PhysicsTelemetry$DimState}。
 */
public final class PhysicsTelemetryDim {
	final Map<Long, PhysicsTelemetryTrack> tracks = new ConcurrentHashMap<>();
	List<long[]> closePairs = List.of();
	int pipelineStallTicks;
	long lastSampleGameTime = -1;
	double physTps = -1;
	int voxelChunks = -1;
	boolean physRunning;
	int physEntityCount;
	double physThreadCpuPct;
	Map<Long, ShipForceSnap> forceSnaps = Map.of();
	PhysicsIslandSnap islandSnap = PhysicsIslandSnap.ZERO;
}
