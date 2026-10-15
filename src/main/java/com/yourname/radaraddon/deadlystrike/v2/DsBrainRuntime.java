package com.yourname.radaraddon.deadlystrike.v2;

import com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockEmit;
import com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockPlan;
import com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockVm;
import com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockVmState;
import com.yourname.radaraddon.deadlystrike.v2.blocks.DsLegacyBlocks;
import com.yourname.radaraddon.deadlystrike.v2.blocks.DsSnapshotSense;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Propose, arbitrate, then execute. Conditions do not fire weapons.
 * The same game time returns the previous frame and does not fire again.
 */
public final class DsBrainRuntime {
	public static final int CHASE_LIMIT = 80;
	public static final int GUN_COOLDOWN = 8;

	public final DsCompiledBrain compiled;
	public int generation;
	public final DsRuntimeTrace trace = new DsRuntimeTrace();
	private final Map<String, DsModuleState> states = new LinkedHashMap<>();
	private final Map<String, DsWeaponStock> weapons = new LinkedHashMap<>();
	private final Map<String, DsBlockVmState> programs = new LinkedHashMap<>();
	private long lastTime = Long.MIN_VALUE;
	private DsActionFrame lastFrame;
	private List<DsExecutionReceipt> lastReceipts = List.of();

	public DsBrainRuntime(DsCompiledBrain compiled) {
		this(compiled, null);
	}

	public DsBrainRuntime(DsCompiledBrain compiled, DsBrainRuntime previous) {
		if (compiled == null) {
			throw new IllegalArgumentException("brain");
		}
		this.compiled = compiled;
		this.generation = previous == null ? 1 : previous.generation + 1;
		int cool = 0;
		int ammo = -1;
		boolean present = true;
		if (previous != null) {
			DsWeaponStock old = previous.weapons.get("NOSE_GUN");
			if (old != null) {
				cool = old.cooldown;
				ammo = old.ammo;
				present = old.present;
			}
		}
		weapons.put("NOSE_GUN", new DsWeaponStock("NOSE_GUN", "UNLIMITED_LEGACY", present, false, ammo, cool));
		for (DsModuleInstance inst : compiled.spec.instances) {
			DsModuleState born = new DsModuleState();
			DsModuleState old = previous == null ? null : previous.states.get(inst.instanceId);
			if (old != null && sameInstance(previous.compiled.spec.instance(inst.instanceId), inst)) {
				born.phase = old.phase;
				born.targetId = old.targetId;
				born.chaseTicks = old.chaseTicks;
				born.salvoDone = old.salvoDone;
				born.waitUntil = old.waitUntil;
				born.suspended = old.suspended;
				born.cursor = old.cursor;
				born.memory = old.memory;
			}
			states.put(inst.instanceId, born);
			DsBlockVmState oldVm = previous == null ? null : previous.programs.get(inst.instanceId);
			programs.put(inst.instanceId, oldVm != null && old != null && sameInstance(previous.compiled.spec.instance(inst.instanceId), inst)
					? DsBlockVmState.load(oldVm.save()) : new DsBlockVmState());
		}
	}

    private static boolean sameInstance(DsModuleInstance a, DsModuleInstance b) {
        if (a == null || b == null) return false;
        return a.moduleId.equals(b.moduleId) && a.moduleRevision == b.moduleRevision
                && a.enabled == b.enabled && a.role.equals(b.role) && a.params.equals(b.params)
                && a.blockedReason.equals(b.blockedReason)
                && ((a.weapon == null && b.weapon == null) || (a.weapon != null && b.weapon != null
                && a.weapon.weaponGroup.equals(b.weapon.weaponGroup) && a.weapon.providerId.equals(b.weapon.providerId)
                && a.weapon.source.equals(b.weapon.source)));
    }

    public String saveState() {
        java.util.Properties data = new java.util.Properties();
        data.setProperty("hash", compiled.contentHash);
        data.setProperty("generation", Integer.toString(generation));
        DsWeaponStock nose = weapons.get("NOSE_GUN");
        data.setProperty("cooldown", Integer.toString(nose.cooldown));
        data.setProperty("ammo", Integer.toString(nose.ammo));
        for (var e : states.entrySet()) {
            String key = e.getKey() + ".";
            DsModuleState st = e.getValue();
            data.setProperty(key + "target", st.targetId);
            data.setProperty(key + "chase", Integer.toString(st.chaseTicks));
            data.setProperty(key + "salvo", Integer.toString(st.salvoDone));
            data.setProperty(key + "wait", Long.toString(st.waitUntil));
            data.setProperty(key + "cursor", Integer.toString(st.cursor));
            data.setProperty(key + "memory", st.memory == null ? "" : st.memory);
        }
        try {
            java.io.StringWriter writer = new java.io.StringWriter();
            data.store(writer, "DS runtime");
            return writer.toString();
        } catch (java.io.IOException impossible) { throw new IllegalStateException(impossible); }
    }

    public void restoreState(String text) {
        if (text == null || text.isBlank()) return;
        if (text.length() > 65536) throw new IllegalArgumentException("state size");
        java.util.Properties data = new java.util.Properties();
        try { data.load(new java.io.StringReader(text)); }
        catch (java.io.IOException ex) { throw new IllegalArgumentException("state", ex); }
        if (!compiled.contentHash.equals(data.getProperty("hash"))) return;
        generation = Math.max(1, Integer.parseInt(data.getProperty("generation", "1")));
        DsWeaponStock nose = weapons.get("NOSE_GUN");
        nose.cooldown = Math.max(0, Integer.parseInt(data.getProperty("cooldown", "0")));
        nose.ammo = Math.max(-1, Integer.parseInt(data.getProperty("ammo", "-1")));
        for (var e : states.entrySet()) {
            String key = e.getKey() + ".";
            DsModuleState st = e.getValue();
            st.targetId = data.getProperty(key + "target", "");
            st.chaseTicks = Math.max(0, Integer.parseInt(data.getProperty(key + "chase", "0")));
            st.salvoDone = Math.max(0, Integer.parseInt(data.getProperty(key + "salvo", "0")));
            st.waitUntil = Long.parseLong(data.getProperty(key + "wait", "0"));
            st.cursor = Integer.parseInt(data.getProperty(key + "cursor", "-1"));
            st.memory = data.getProperty(key + "memory", "");
        }
    }

	public DsModuleState state(String instanceId) {
		return states.get(instanceId);
	}

	public int noseCooldown() {
		DsWeaponStock stock = weapons.get("NOSE_GUN");
		return stock == null ? 0 : stock.cooldown;
	}

	public int noseAmmo() {
		DsWeaponStock stock = weapons.get("NOSE_GUN");
		return stock == null ? -1 : stock.ammo;
	}

	/** Puts a mount's saved cooldown back. A rebuilt brain must not zero it. */
	public void importNose(int cooldown, int ammo) {
		DsWeaponStock stock = weapons.get("NOSE_GUN");
		if (stock == null) return;
		stock.cooldown = Math.max(0, cooldown);
		if (ammo != Integer.MIN_VALUE) stock.ammo = ammo;
	}

	public List<DsExecutionReceipt> receipts() {
		return lastReceipts;
	}

	public DsActionFrame tick(DsSituationSnapshot snap, DsActionActuator actuator) {
		if (snap.gameTime == lastTime && lastFrame != null) {
			return lastFrame;
		}
		lastTime = snap.gameTime;
		DsWeaponStock nose = weapons.get("NOSE_GUN");
		if (nose != null) {
			nose.present = snap.nosePresent;
			nose.aligned = snap.noseAligned;
			if (snap.noseAmmo != Integer.MIN_VALUE) {
				nose.ammo = snap.noseAmmo;
			}
			if (nose.cooldown > 0) {
				nose.cooldown--;
			}
		}
		List<DsActionProposal> proposals = new ArrayList<>();
		Map<String, Pending> pending = new HashMap<>();
		int seenAmmo = snap.noseAmmo == Integer.MIN_VALUE && nose != null ? nose.ammo : snap.noseAmmo;
		DsSnapshotSense sense = new DsSnapshotSense(snap, nose != null && nose.cooldown > 0, seenAmmo);
		int index = 0;
		for (DsModuleInstance inst : compiled.spec.ordered()) {
			DsModuleState st = states.computeIfAbsent(inst.instanceId, id -> new DsModuleState());
			if (gunInstance(inst.instanceId) && airId(snap).isBlank()) st.chaseTicks = 0;
			if (!inst.enabled) {
				st.phase = "INACTIVE";
				continue;
			}
			if (!inst.blockedReason.isBlank()) {
				st.phase = "BLOCKED";
				continue;
			}
			DsBlockPlan plan = compiled.plan(inst.instanceId);
			boolean lowered = false;
			if (plan == null && inst.params.get("graph") != null) {
				plan = DsLegacyBlocks.compile(DsLegacyGraph.parse(inst.params.get("graph")),
						"ROTOR".equals(inst.params.get("frame")));
				lowered = plan != null;
			}
			if (plan == null) {
				if (inst.params.get("graph") != null) {
					DsActionProposal legacy = legacy(inst, st, snap, nose, index++, airId(snap), groundId(snap));
					if (legacy != null) proposals.add(legacy);
				}
				continue;
			}
			if (gunInstance(inst.instanceId) && st.chaseTicks >= CHASE_LIMIT) {
				st.phase = "INACTIVE";
				continue;
			}
			DsBlockVmState vm = programs.get(inst.instanceId);
			if (vm == null || (lowered && st.memory != null && st.memory.startsWith("S1|") && vm.unused())) {
				vm = lowered && st.memory != null && st.memory.startsWith("S1|")
						? DsBlockVmState.load(st.memory) : new DsBlockVmState();
				programs.put(inst.instanceId, vm);
			}
			if (lowered) st.phase = "LOWERED";
			for (DsBlockEmit emit : DsBlockVm.tick(plan, vm, sense)) {
				DsActionProposal proposal = fromEmit(inst, emit, snap, index++);
				proposals.add(proposal);
				pending.put(proposal.proposalId, new Pending(plan, vm, emit));
			}
		}
		DsActionFrame frame = DsActionArbiter.grant(proposals);
		java.util.Set<String> grantedIds = new java.util.HashSet<>();
		for (DsActionProposal proposal : frame.granted) grantedIds.add(proposal.proposalId);
		for (DsActionProposal proposal : proposals) {
			Pending bind = pending.get(proposal.proposalId);
			if (bind == null) continue;
			boolean won = grantedIds.contains(proposal.proposalId);
			DsModuleState st = states.get(proposal.instanceId);
			if (st != null && proposal.resources.contains("LOCOMOTION")) st.suspended = !won;
			if (st != null && !proposal.targetId.isBlank()) st.targetId = proposal.targetId;
		}
		List<DsExecutionReceipt> receipts = new ArrayList<>();
		for (DsActionProposal proposal : frame.granted) {
			DsExecutionReceipt receipt = actuator == null
					? DsExecutionReceipt.blocked(proposal, "no actuator")
					: actuator.execute(proposal, snap);
			receipts.add(receipt);
			boolean accepted = receipt.kind != DsReceiptKind.BLOCKED && receipt.kind != DsReceiptKind.FAILED;
			Pending bind = pending.get(proposal.proposalId);
			if (bind != null) DsBlockVm.settle(bind.plan, bind.vm, bind.emit, accepted);
			applyReceipt(proposal, receipt, nose);
			trace.add(proposal.instanceId + " " + proposal.kind + " " + receipt.kind);
		}
		for (DsActionProposal proposal : frame.denied) {
			Pending bind = pending.get(proposal.proposalId);
			if (bind != null) DsBlockVm.settle(bind.plan, bind.vm, bind.emit, false);
		}
		for (DsModuleInstance inst : compiled.spec.ordered()) {
			if (!"LOWERED".equals(states.get(inst.instanceId) == null ? "" : states.get(inst.instanceId).phase)) continue;
			DsBlockVmState vm = programs.get(inst.instanceId);
			DsModuleState st = states.get(inst.instanceId);
			if (vm != null && st != null) {
				st.memory = vm.save();
				st.cursor = vm.pc(0);
				st.phase = "RUNNING";
			}
		}
		lastReceipts = List.copyOf(receipts);
		lastFrame = frame;
		return frame;
	}

	private double speedOf(boolean locomotion) {
		return locomotion ? Math.min(compiled.spec.airframe.maxSpeedMps, 48) : 0;
	}

	private static String airId(DsSituationSnapshot snap) {
		return snap.air != null && snap.air.usable(snap.dimension, snap.gameTime) ? snap.air.id : "";
	}

	private static String groundId(DsSituationSnapshot snap) {
		return snap.ground != null && snap.ground.usable(snap.dimension, snap.gameTime) ? snap.ground.id : "";
	}

	private DsActionProposal fromEmit(DsModuleInstance inst, DsBlockEmit emit, DsSituationSnapshot snap, int index) {
		String targetId = switch (emit.target) {
			case "AIR" -> snap.air == null ? "" : snap.air.id;
			case "GROUND" -> snap.ground == null ? "" : snap.ground.id;
			default -> "";
		};
		boolean locomotion = emit.resources.contains("LOCOMOTION");
		return new DsActionProposal(inst.instanceId + ":" + emit.blockId + ":" + snap.gameTime, inst.instanceId,
				emit.kind, targetId, emit.resources, emit.priority, index, true, speedOf(locomotion));
	}

	private static final class Pending {
		final DsBlockPlan plan;
		final DsBlockVmState vm;
		final DsBlockEmit emit;

		Pending(DsBlockPlan plan, DsBlockVmState vm, DsBlockEmit emit) {
			this.plan = plan;
			this.vm = vm;
			this.emit = emit;
		}
	}

	private void applyReceipt(DsActionProposal proposal, DsExecutionReceipt receipt, DsWeaponStock nose) {
		DsModuleState st = states.get(proposal.instanceId);
		if (st == null) {
			return;
		}
		if (gunInstance(proposal.instanceId) && receipt.kind != DsReceiptKind.BLOCKED && receipt.kind != DsReceiptKind.FAILED) {
			st.chaseTicks++;
		}
		if (receipt.kind == DsReceiptKind.BLOCKED || receipt.kind == DsReceiptKind.FAILED) {
			return;
		}
		if (proposal.kind == DsActionKind.NOSE_GUN_BURST && receipt.consumed > 0 && nose != null) {
			nose.cooldown = GUN_COOLDOWN;
			if (nose.ammo > 0) {
				nose.ammo = Math.max(0, nose.ammo - receipt.consumed);
			}
		}
		if (proposal.kind == DsActionKind.BOMB_RELEASE && receipt.kind == DsReceiptKind.FIRED) {
			st.salvoDone += receipt.consumed;
		}
	}

	private DsActionProposal legacy(DsModuleInstance inst, DsModuleState st, DsSituationSnapshot snap, DsWeaponStock nose,
			int index, String air, String ground) {
		DsGraphStep stepped = DsLegacyGraph.step(DsLegacyGraph.parse(inst.params.get("graph")), snap,
				"ROTOR".equals(inst.params.get("frame")), st.cursor, st.waitUntil, st.memory);
		DsActionKind kind = stepped.action;
		if (kind == null) {
			remember(st, stepped);
			st.phase = "RUNNING";
			return null;
		}
		if (kind == DsActionKind.NOSE_GUN_BURST && (nose == null || !nose.present)) {
			st.phase = "BLOCKED";
			return null;
		}
		boolean flight = kind == DsActionKind.FLIGHT_MANEUVER || kind.name().startsWith("GRAPH_");
		String target = kind == DsActionKind.BOMB_RELEASE || kind == DsActionKind.AGM_FIRE ? ground : air;
		if (!flight && kind != DsActionKind.COUNTERMEASURE && target.isBlank()) {
			st.phase = "INACTIVE";
			return null;
		}
		List<String> resources = switch (kind) {
			case FLIGHT_MANEUVER, BOMB_RELEASE, GRAPH_WAIT, GRAPH_TURN, GRAPH_CLIMB, GRAPH_DIVE, GRAPH_SPEED,
					GRAPH_FACE, GRAPH_DEFEND, GRAPH_ENGAGE, GRAPH_RTB, GRAPH_SEPARATE -> List.of("LOCOMOTION");
			case NOSE_GUN_BURST -> snap.bombCommit ? List.of("WEAPON:NOSE_GUN") : List.of("LOCOMOTION", "WEAPON:NOSE_GUN");
			case HELI_GUN_BURST -> List.of("WEAPON:HELI_GUN");
			case TAIL_GUN_BURST -> List.of("WEAPON:TAIL_GUN");
			case AAM_CLOSE -> List.of("WEAPON:AAM_CLOSE");
			case AAM_FAR -> List.of("WEAPON:AAM_FAR");
			case AGM_FIRE -> List.of("WEAPON:AGM");
			case COUNTERMEASURE -> List.of("COUNTERMEASURE:CHAFF");
		};
		if ((kind == DsActionKind.COUNTERMEASURE) && !snap.inbound && !snap.hardSafety) {
			st.phase = "INACTIVE";
			return null;
		}
		remember(st, stepped);
		st.targetId = target;
		st.phase = "RUNNING";
		double used = flight || kind == DsActionKind.BOMB_RELEASE ? speedOf(true) : 0;
		return new DsActionProposal(inst.instanceId + ":" + kind.name() + ":" + snap.gameTime, inst.instanceId, kind,
				target, resources, inst.priority, index, true, used);
	}

	private static void remember(DsModuleState st, DsGraphStep stepped) {
		st.cursor = stepped.cursor;
		st.waitUntil = stepped.waitUntil;
		st.memory = stepped.memory;
	}

	private boolean gunInstance(String instanceId) {
		DsModuleInstance inst = compiled.spec.instance(instanceId);
		return inst != null && "radaraddon:gun_attack".equals(inst.moduleId);
	}
}

