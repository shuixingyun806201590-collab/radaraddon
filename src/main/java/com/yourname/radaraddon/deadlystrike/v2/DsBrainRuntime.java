package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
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
		int index = 0;
		for (DsModuleInstance inst : compiled.spec.ordered()) {
			DsModuleState st = states.computeIfAbsent(inst.instanceId, id -> new DsModuleState());
			DsActionProposal proposal = propose(inst, st, snap, nose, index++);
			if (proposal != null) {
				proposals.add(proposal);
			}
		}
		DsActionFrame frame = DsActionArbiter.grant(proposals);
		List<DsExecutionReceipt> receipts = new ArrayList<>();
		for (DsActionProposal proposal : frame.granted) {
			DsExecutionReceipt receipt = actuator == null
					? DsExecutionReceipt.blocked(proposal, "no actuator")
					: actuator.execute(proposal, snap);
			receipts.add(receipt);
			applyReceipt(proposal, receipt, nose);
			trace.add(proposal.instanceId + " " + proposal.kind + " " + receipt.kind);
		}
		lastReceipts = List.copyOf(receipts);
		lastFrame = frame;
		return frame;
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

	private DsActionProposal propose(DsModuleInstance inst, DsModuleState st, DsSituationSnapshot snap,
			DsWeaponStock nose, int index) {
		if (!inst.enabled) {
			st.phase = "INACTIVE";
			return null;
		}
		double speed = Math.min(compiled.spec.airframe.maxSpeedMps, 48);
		if ("radaraddon:bombing_run".equals(inst.moduleId)) {
			st.targetId = snap.ground == null ? "" : snap.ground.id;
			if (gunHoldsNose(snap, nose)) {
				st.phase = "SUSPENDED";
				st.suspended = true;
				return null;
			}
			st.suspended = false;
			st.phase = snap.bombCommit ? "COMMIT" : "RUNNING";
			DsActionKind kind = snap.bombRelease ? DsActionKind.BOMB_RELEASE : DsActionKind.FLIGHT_MANEUVER;
			int priority = snap.bombCommit ? 80 : 40;
			return new DsActionProposal(inst.instanceId + ":" + snap.gameTime, inst.instanceId, kind, st.targetId,
					List.of("LOCOMOTION"), priority, index, true, speed);
		}
		if ("radaraddon:gun_attack".equals(inst.moduleId)) {
			if (!inst.blockedReason.isBlank() || nose == null || !nose.present) {
				st.phase = "BLOCKED";
				return null;
			}
			if (!threat(snap)) {
				st.phase = "INACTIVE";
				st.chaseTicks = 0;
				st.suspended = false;
				return null;
			}
			if (st.chaseTicks >= CHASE_LIMIT) {
				st.phase = "INACTIVE";
				return null;
			}
			st.targetId = snap.air.id;
			st.phase = "RUNNING";
			if (snap.bombCommit && !snap.hardSafety) {
				if (!nose.canFire()) {
					return null;
				}
				return new DsActionProposal(inst.instanceId + ":gun:" + snap.gameTime, inst.instanceId,
						DsActionKind.NOSE_GUN_BURST, st.targetId, List.of("WEAPON:NOSE_GUN"), 50, index, true, speed);
			}
			if (!nose.aligned) {
				return new DsActionProposal(inst.instanceId + ":aim:" + snap.gameTime, inst.instanceId,
						DsActionKind.FLIGHT_MANEUVER, st.targetId, List.of("LOCOMOTION"), 60, index, true, speed);
			}
			if (!nose.canFire()) {
				return new DsActionProposal(inst.instanceId + ":hold:" + snap.gameTime, inst.instanceId,
						DsActionKind.FLIGHT_MANEUVER, st.targetId, List.of("LOCOMOTION"), 60, index, true, speed);
			}
			return new DsActionProposal(inst.instanceId + ":fire:" + snap.gameTime, inst.instanceId,
					DsActionKind.NOSE_GUN_BURST, st.targetId, List.of("LOCOMOTION", "WEAPON:NOSE_GUN"), 60, index, true, speed);
		}
		if (!inst.blockedReason.isBlank()) {
			st.phase = "BLOCKED";
			return null;
		}
		String air = snap.air != null && snap.air.usable(snap.dimension, snap.gameTime) ? snap.air.id : "";
		String ground = snap.ground != null && snap.ground.usable(snap.dimension, snap.gameTime) ? snap.ground.id : "";
		if ("radaraddon:fox2".equals(inst.moduleId)) {
			return weapon(inst, st, snap, index, DsActionKind.AAM_CLOSE, air, List.of("WEAPON:AAM_CLOSE"));
		}
		if ("radaraddon:bvr".equals(inst.moduleId)) {
			return weapon(inst, st, snap, index, DsActionKind.AAM_FAR, air, List.of("WEAPON:AAM_FAR"));
		}
		if ("radaraddon:agm".equals(inst.moduleId)) {
			return weapon(inst, st, snap, index, DsActionKind.AGM_FIRE, ground, List.of("WEAPON:AGM"));
		}
		if ("radaraddon:tail_gun".equals(inst.moduleId)) {
			return weapon(inst, st, snap, index, DsActionKind.TAIL_GUN_BURST, air, List.of("WEAPON:TAIL_GUN"));
		}
		if ("radaraddon:heli_gun".equals(inst.moduleId)) {
			if (air.isBlank()) {
				st.phase = "INACTIVE";
				return null;
			}
			st.targetId = air;
			st.phase = "RUNNING";
			if (!snap.noseAligned) {
				return new DsActionProposal(inst.instanceId + ":aim:" + snap.gameTime, inst.instanceId,
						DsActionKind.FLIGHT_MANEUVER, air, List.of("LOCOMOTION"), 60, index, true, speed);
			}
			return new DsActionProposal(inst.instanceId + ":fire:" + snap.gameTime, inst.instanceId,
					DsActionKind.HELI_GUN_BURST, air, List.of("WEAPON:HELI_GUN"), 60, index, true, speed);
		}
		if ("radaraddon:countermeasure".equals(inst.moduleId)) {
			if (!snap.inbound && !snap.hardSafety) {
				st.phase = "INACTIVE";
				return null;
			}
			st.phase = "RUNNING";
			return new DsActionProposal(inst.instanceId + ":chaff:" + snap.gameTime, inst.instanceId,
					DsActionKind.COUNTERMEASURE, "", List.of("COUNTERMEASURE:CHAFF"), 70, index, true, 0);
		}
		if ("radaraddon:legacy_graph".equals(inst.moduleId) || "radaraddon:user_graph".equals(inst.moduleId)) {
			return legacy(inst, st, snap, nose, index, speed, air, ground);
		}
		return null;
	}

	private DsActionProposal weapon(DsModuleInstance inst, DsModuleState st, DsSituationSnapshot snap, int index,
			DsActionKind kind, String target, List<String> resources) {
		boolean main = inst.instanceId.equals(compiled.spec.mainInstanceId);
		double speed = main ? compiled.spec.airframe.maxSpeedMps * 0.8 : 0;
		if (target.isBlank()) {
			st.phase = "INACTIVE";
			if (main) return new DsActionProposal(inst.instanceId + ":cruise:" + snap.gameTime, inst.instanceId,
					DsActionKind.FLIGHT_MANEUVER, "", List.of("LOCOMOTION"), inst.priority, index, true, speed);
			return null;
		}
		if (main) { resources = new ArrayList<>(resources); resources.add("LOCOMOTION"); }
		st.targetId = target;
		st.phase = "RUNNING";
		return new DsActionProposal(inst.instanceId + ":" + kind.name() + ":" + snap.gameTime, inst.instanceId, kind,
				target, resources, inst.priority, index, true, speed);
	}

	private DsActionProposal legacy(DsModuleInstance inst, DsModuleState st, DsSituationSnapshot snap, DsWeaponStock nose,
			int index, double speed, String air, String ground) {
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
		List<String> resources = resourcesFor(kind, snap.bombCommit);
		if ((kind == DsActionKind.COUNTERMEASURE) && !snap.inbound && !snap.hardSafety) {
			st.phase = "INACTIVE";
			return null;
		}
		remember(st, stepped);
		st.targetId = target;
		st.phase = "RUNNING";
		double used = flight || kind == DsActionKind.BOMB_RELEASE ? speed : 0;
		return new DsActionProposal(inst.instanceId + ":" + kind.name() + ":" + snap.gameTime, inst.instanceId, kind,
				target, resources, inst.priority, index, true, used);
	}

	/** Package-visible so tests compile the real switch, not a stand-in. */
	static List<String> resourcesFor(DsActionKind kind, boolean bombCommit) {
		return switch (kind) {
			case FLIGHT_MANEUVER, BOMB_RELEASE, GRAPH_WAIT, GRAPH_TURN, GRAPH_CLIMB, GRAPH_DIVE, GRAPH_SPEED,
					GRAPH_FACE, GRAPH_DEFEND, GRAPH_ENGAGE, GRAPH_RTB, GRAPH_SEPARATE -> List.of("LOCOMOTION");
			case PGM_RELEASE -> List.of("WEAPON:PGM", "LOCOMOTION");
			case TORPEDO_RELEASE -> List.of("WEAPON:TORPEDO", "LOCOMOTION");
			case NOSE_GUN_BURST -> bombCommit ? List.of("WEAPON:NOSE_GUN") : List.of("LOCOMOTION", "WEAPON:NOSE_GUN");
			case HELI_GUN_BURST -> List.of("WEAPON:HELI_GUN");
			case TAIL_GUN_BURST -> List.of("WEAPON:TAIL_GUN");
			case AAM_CLOSE -> List.of("WEAPON:AAM_CLOSE");
			case AAM_FAR -> List.of("WEAPON:AAM_FAR");
			case AGM_FIRE -> List.of("WEAPON:AGM");
			case ARM_FIRE -> List.of("WEAPON:ARM");
			case COUNTERMEASURE -> List.of("COUNTERMEASURE:CHAFF");
		};
	}

	private static void remember(DsModuleState st, DsGraphStep stepped) {
		st.cursor = stepped.cursor;
		st.waitUntil = stepped.waitUntil;
		st.memory = stepped.memory;
	}

	private boolean gunHoldsNose(DsSituationSnapshot snap, DsWeaponStock nose) {
		boolean holding = false;
		for (DsModuleInstance gun : compiled.spec.instances) {
			if (!"radaraddon:gun_attack".equals(gun.moduleId) || !gun.enabled || !gun.blockedReason.isBlank()) {
				continue;
			}
			DsModuleState state = states.get(gun.instanceId);
			if (state != null && state.chaseTicks >= CHASE_LIMIT) {
				continue;
			}
			if (nose == null || !nose.present) {
				return false;
			}
			if (snap.hardSafety || (threat(snap) && !snap.bombCommit)) {
				holding = true;
			}
		}
		return holding;
	}

	private boolean gunInstance(String instanceId) {
		DsModuleInstance inst = compiled.spec.instance(instanceId);
		return inst != null && "radaraddon:gun_attack".equals(inst.moduleId);
	}

	private static boolean threat(DsSituationSnapshot snap) {
		return snap.air != null && snap.air.usable(snap.dimension, snap.gameTime);
	}
}
