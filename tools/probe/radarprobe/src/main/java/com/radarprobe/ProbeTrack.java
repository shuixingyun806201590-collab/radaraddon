package com.radarprobe;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** One tracked round from spawn to removal (server thread only). */
public final class ProbeTrack {
	final Entity entity;
	final UUID uuid;
	final int id;
	final String type;
	final String cls;
	final long spawnTick;
	final Vec3 spawnPos;
	final boolean fromDisk;
	Vec3 lastPos;
	Vec3 lastVel = Vec3.ZERO;
	double maxSpeed;
	int impacts;
	int impactsCancelled;
	String lastImpact = "";
	int starts;
	/** Early Warning blasts (DestructionExplosion): their blocks are settled by its own destruction service. */
	int serviceStarts;
	int startsCancelled;
	int detonates;
	int blocks;
	int hurts;
	double hurtTotal;
	long terminalTick = -1;
	long launchShip;
	/** Early Warning CIWS hit count (CiwsBlockEntity.NBT_HITS) seen on the round. */
	int ciwsHits;
	// FW-1 fuze watch (ProbeFuzeWatch)
	long fwTarget;
	boolean fwSeen;
	Vec3 fwPrevRel;
	double fwMinSwept = Double.MAX_VALUE, fwMinHull = Double.MAX_VALUE, fwLastBox = Double.NaN, fwLastHull = Double.NaN;
	int fwMinAge = -1, fwBurstAge = -1;
	double fwBurstBox = Double.NaN, fwBurstHull = Double.NaN;
	final java.util.ArrayDeque<double[]> fwSamples = new java.util.ArrayDeque<>();
	final Set<Long> ships = new LinkedHashSet<>();

	ProbeTrack(Entity e, String type, long tick, boolean fromDisk) {
		this.entity = e;
		this.uuid = e.getUUID();
		this.id = e.getId();
		this.type = type;
		this.cls = e.getClass().getSimpleName();
		this.spawnTick = tick;
		this.spawnPos = e.position();
		this.lastPos = e.position();
		this.fromDisk = fromDisk;
	}

	/** One word for what became of the round (see README in this folder). */
	String verdict(Entity.RemovalReason reason) {
		if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) return "UNLOADED";
		if (reason == Entity.RemovalReason.CHANGED_DIMENSION) return "DIMENSION";
		if (starts > startsCancelled) {
			if (detonates > 0 || blocks > 0 || hurts > 0) return "BURST";
			return serviceStarts > 0 ? "BURST_EW_SERVICE" : "BURST_NO_EFFECT_SEEN";
		}
		if (startsCancelled > 0) return "START_CANCELLED";
		if (terminalTick >= 0) return "TERMINAL_NO_START";
		if (ciwsHits > 0) return "CIWS_KILLED";
		if (reason == Entity.RemovalReason.KILLED) return "KILLED";
		if (impacts > 0 && impactsCancelled >= impacts) return "IMPACTS_IGNORED";
		if (impacts > 0) return "IMPACT_NO_BURST";
		return "SILENT_END";
	}
}
