package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.ArrayList;
import java.util.List;

/**
 * The only interpreter for block programs (and, after import, for legacy graphs).
 * <ul>
 * <li>Each stack runs from its cursor until it requests one action, waits, ends, or runs out of budget.</li>
 * <li>An action only advances the cursor once {@link #settle} reports it granted. A denied or unsettled
 * request rewinds the stack to where this tick's run began (undoing its memory writes), so next tick asks
 * the same conditions again instead of acting on stale ones, and a preempted shot is not silently skipped.</li>
 * <li>A held maneuver counts only granted ticks.</li>
 * <li>Calling {@link #tick} twice in one game tick returns the same requests and runs nothing again.</li>
 * </ul>
 */
public final class DsBlockVm {
	public static final int STACK_STEPS = 256;
	public static final int PROGRAM_STEPS = 2048;

	private DsBlockVm() {
	}

	public static List<DsBlockEmit> tick(DsBlockPlan plan, DsBlockVmState state, DsBlockSense sense) {
		long now = sense.gameTime();
		if (now == state.lastTick) return state.lastEmits;
		bind(plan, state);
		List<DsBlockEmit> emits = new ArrayList<>();
		int count = plan.stacks.size();
		int budget = PROGRAM_STEPS;
		// Rotate the starting stack so a heavy stack cannot starve the ones after it every tick.
		int first = count == 0 ? 0 : (int) Math.floorMod(now, (long) count);
		for (int n = 0; n < count && budget > 0; n++) {
			int i = (first + n) % count;
			budget -= runStack(i, plan.stacks.get(i), state.stacks.get(i), state, sense, now, Math.min(budget, STACK_STEPS), emits);
		}
		state.lastTick = now;
		state.lastEmits = List.copyOf(emits);
		return state.lastEmits;
	}

	/** Report whether the arbiter/executor accepted a request returned by the last {@link #tick}. */
	public static void settle(DsBlockPlan plan, DsBlockVmState state, DsBlockEmit emit, boolean accepted) {
		if (emit == null || emit.stack >= state.stacks.size() || emit.tick != state.lastTick) return;
		DsBlockStackState s = state.stacks.get(emit.stack);
		DsBlockOp op = plan.stacks.get(emit.stack).ops.get(emit.pc);
		if (emit.continuing) {
			// Only granted ticks count toward a held maneuver.
			if (!accepted && s.holdPc == emit.pc) s.holdUntil++;
			return;
		}
		if (s.pendingPc != emit.pc || s.pendingTick != emit.tick) return;
		if (!accepted) {
			s.rewind(state.vars);
			return;
		}
		s.pendingPc = -1;
		s.begin();
		s.pc = emit.pc + 1;
		if (op.holdTicks > 1) {
			s.holdPc = emit.pc;
			s.holdUntil = emit.tick + op.holdTicks;
		}
	}

	private static void bind(DsBlockPlan plan, DsBlockVmState state) {
		if (!plan.hash.equals(state.planHash) || state.stacks.size() != plan.stacks.size()) {
			state.planHash = plan.hash;
			state.stacks.clear();
			for (int i = 0; i < plan.stacks.size(); i++) state.stacks.add(new DsBlockStackState());
			state.lastTick = Long.MIN_VALUE;
		}
		for (int i = 0; i < plan.stacks.size(); i++) {
			DsBlockStackState s = state.stacks.get(i);
			int size = plan.stacks.get(i).ops.size();
			if (s.pc < 0 || s.pc >= size || s.holdPc >= size) s.reset();
		}
	}

	/** @return instructions spent */
	private static int runStack(int index, DsBlockStackPlan plan, DsBlockStackState s, DsBlockVmState state,
			DsBlockSense sense, long now, int budget, List<DsBlockEmit> emits) {
		// A request nobody settled is treated as denied.
		if (s.pendingPc >= 0) s.rewind(state.vars);
		if (plan.runWhen != null && !Boolean.TRUE.equals(sense.flag(plan.runWhen))) {
			s.reset();
			return 1;
		}
		if (s.waitUntil != Long.MIN_VALUE) {
			if (now < s.waitUntil) return 1;
			s.waitUntil = Long.MIN_VALUE;
		}
		if (s.holdPc >= 0) {
			if (now < s.holdUntil) {
				emits.add(new DsBlockEmit(index, plan.ops.get(s.holdPc), plan.priority, true, s.holdPc, now));
				return 1;
			}
			s.holdPc = -1;
			s.holdUntil = Long.MIN_VALUE;
		}
		s.begin();
		int steps = 0;
		boolean restarted = false;
		while (steps < budget) {
			DsBlockOp op = plan.ops.get(s.pc);
			steps++;
			switch (op.op) {
				case DsBlockOp.JUMP_UNLESS -> {
					if (Boolean.TRUE.equals(op.cond.eval(sense, state.vars))) {
						s.pc++;
					} else {
						s.pc = op.jump;
						if (op.backEdge) return steps;
					}
				}
				case DsBlockOp.JUMP -> s.pc = op.jump;
				case DsBlockOp.SET, DsBlockOp.ADD -> {
					double base = op.op == DsBlockOp.ADD ? state.vars.getOrDefault(op.var, 0.0) : 0.0;
					double next = Math.max(-1.0e6, Math.min(1.0e6, base + op.arg));
					s.wrote(op.var, state.vars.getOrDefault(op.var, 0.0), next);
					state.vars.put(op.var, next);
					s.pc++;
				}
				case DsBlockOp.WAIT -> {
					int here = s.pc;
					s.waitUntil = now + Math.max(1, op.holdTicks);
					s.pc++;
					if (op.action != null) {
						emits.add(new DsBlockEmit(index, op, plan.priority, true, here, now));
					}
					return steps;
				}
				case DsBlockOp.HALT -> {
					return steps;
				}
				case DsBlockOp.ACTION -> {
					s.pendingPc = s.pc;
					s.pendingTick = now;
					emits.add(new DsBlockEmit(index, op, plan.priority, false, s.pc, now));
					return steps;
				}
				default -> {
					// END: start over. Once per tick, so a stack with no action cannot spin.
					s.pc = 0;
					if (restarted) return steps;
					restarted = true;
				}
			}
		}
		return steps;
	}
}
