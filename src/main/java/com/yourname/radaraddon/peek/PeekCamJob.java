package com.yourname.radaraddon.peek;

import java.util.UUID;

/** 一次视奸任务。顶层类，禁止塞进 EventBus。 */
public final class PeekCamJob {

	public final int token;
	public final UUID uuid;
	public final String name;
	public final long startMs;

	public PeekCamJob(int token, UUID uuid, String name, long startMs) {
		this.token = token;
		this.uuid = uuid;
		this.name = name == null ? "" : name;
		this.startMs = startMs;
	}
}
