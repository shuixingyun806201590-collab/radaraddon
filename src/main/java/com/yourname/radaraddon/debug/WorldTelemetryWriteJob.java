package com.yourname.radaraddon.debug;

import java.nio.file.Path;

/** 顶层写队列项。禁止 {@code WorldTelemetry$WriteJob}（开服 EventBus 路径 CNF）。 */
public final class WorldTelemetryWriteJob {

	public final Path path;
	public final String line;
	public final boolean rotateWorld;

	public WorldTelemetryWriteJob(Path path, String line, boolean rotateWorld) {
		this.path = path;
		this.line = line;
		this.rotateWorld = rotateWorld;
	}
}
