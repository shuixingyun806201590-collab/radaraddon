package com.yourname.radaraddon.deadlystrike.v2.blocks;

import com.yourname.radaraddon.deadlystrike.v2.DsActionKind;
import java.util.List;

/**
 * An action request from one stack in one tick. The arbiter grants or denies it; the caller then reports
 * back through {@link DsBlockVm#settle}. Nothing is fired by creating this object.
 */
public final class DsBlockEmit {
	public final int stack;
	public final String blockId;
	public final DsActionKind kind;
	/** AIR, GROUND or NONE: which of the snapshot's targets this action is about. */
	public final String target;
	/** Turn degrees (negative = left), +1/-1 for speed, seconds for climb/dive, otherwise 0. */
	public final double arg;
	public final int priority;
	public final List<String> resources;
	/** True while a granted maneuver is being held; false for the first request. */
	public final boolean continuing;
	final int pc;
	final long tick;

	DsBlockEmit(int stack, DsBlockOp op, int priority, boolean continuing, int pc, long tick) {
		this.stack = stack;
		this.blockId = op.blockId;
		this.kind = op.action;
		this.target = op.target == null ? "NONE" : op.target;
		this.arg = op.arg;
		this.priority = priority;
		this.resources = resources(op.action);
		this.continuing = continuing;
		this.pc = pc;
		this.tick = tick;
	}

	/** Same resource names the existing arbiter uses. */
	public static List<String> resources(DsActionKind kind) {
		return switch (kind) {
			case NOSE_GUN_BURST -> List.of("WEAPON:NOSE_GUN");
			case TAIL_GUN_BURST -> List.of("WEAPON:TAIL_GUN");
			case HELI_GUN_BURST -> List.of("WEAPON:HELI_GUN");
			case AAM_CLOSE -> List.of("WEAPON:AAM_CLOSE");
			case AAM_FAR -> List.of("WEAPON:AAM_FAR");
			case AGM_FIRE -> List.of("WEAPON:AGM");
			case COUNTERMEASURE -> List.of("COUNTERMEASURE:CHAFF");
			case PGM_RELEASE -> List.of("WEAPON:PGM", "LOCOMOTION");
			case TORPEDO_RELEASE -> List.of("WEAPON:TORPEDO", "LOCOMOTION");
			case ARM_FIRE -> List.of("WEAPON:ARM");
			case MINE_DROP -> List.of("WEAPON:MINE", "LOCOMOTION");
			case SALVO_WAIT, SALVO_OPEN -> List.of();
			default -> List.of("LOCOMOTION");
		};
	}
}
