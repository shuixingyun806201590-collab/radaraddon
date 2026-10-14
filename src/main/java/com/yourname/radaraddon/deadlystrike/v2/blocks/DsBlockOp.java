package com.yourname.radaraddon.deadlystrike.v2.blocks;

import com.yourname.radaraddon.deadlystrike.v2.DsActionKind;

/** One instruction of a compiled stack. Flat with absolute jump targets; built once, read every tick. */
public final class DsBlockOp {
	static final int JUMP_UNLESS = 1, JUMP = 2, ACTION = 3, WAIT = 4, SET = 5, ADD = 6, END = 7, HALT = 8;

	final int op;
	final String blockId;
	DsBlockCond cond;
	int jump;
	/** A loop's back edge: taking it ends this stack's turn, so a loop runs at most once per tick. */
	boolean backEdge;
	DsActionKind action;
	String target = "NONE";
	double arg;
	int holdTicks;
	String var;

	DsBlockOp(int op, String blockId) {
		this.op = op;
		this.blockId = blockId;
	}
}
