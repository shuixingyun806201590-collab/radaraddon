package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.learn.*;
import com.yourname.radaraddon.deadlystrike.v2.*;
import java.util.LinkedHashMap;
import java.util.Map;

/** Captures the snapshot before execution, then appends the actual receipt to the same learning episode. */
public final class DsDecisionAudit {
    private static final String BUILD = com.yourname.radaraddon.bench.BenchBuild.identity();
    private DsDecisionAudit() {}

    public static DsUnitAdapter wrap(Object world, long shipId, String policy, DsUnitAdapter adapter) {
        return (proposal, snap) -> apply(world, shipId, BUILD, policy, proposal, snap, adapter);
    }

    public static DsUnitAdapter wrapTask(Object world, long shipId, String policy, int task,
            String role, DsUnitAdapter adapter) {
        return (proposal, snap) -> applyTask(world, shipId, BUILD, policy, Integer.toString(task), role, proposal, snap, adapter);
    }

    public static DsExecutionReceipt apply(Object world, long shipId, String build, String policy,
            DsActionProposal proposal, DsSituationSnapshot snap, DsUnitAdapter adapter) {
        return applyTask(world, shipId, build, policy, "UNKNOWN", "UNKNOWN", proposal, snap, adapter);
    }

    private static DsExecutionReceipt applyTask(Object world, long shipId, String build, String policy,
            String task, String role, DsActionProposal proposal, DsSituationSnapshot snap, DsUnitAdapter adapter) {
        if (proposal == null || snap == null || !weapon(proposal.kind)) return adapter.apply(proposal, snap);
        DsLearnLease lease = DsLearnPilot.lease(world, shipId);
        if (lease == null) lease = DsLearnPilot.attach(world, shipId, snap.gameTime);
        if (!DsLearnTrace.wantsAudit(lease, snap.gameTime)) return adapter.apply(proposal, snap);
        // Copy before the actuator runs. The actuator cannot revise what the actor knew.
        Map<String, String> facts = before(build, policy, proposal, snap);
        facts.put("task", task);
        if (!role.equals("UNKNOWN")) facts.put("selectionReason", "ASSIGNED_ROLE=" + text(role) + ";ARBITER_GRANTED");
        long cursor = DsLearnTrace.shotCursor(lease);
        var episode = DsLearnTrace.of(lease);
        facts.put("episode", episode == null ? "UNKNOWN" : Long.toString(episode.id));
        DsExecutionReceipt receipt = null;
        try {
            receipt = adapter.apply(proposal, snap);
            return receipt;
        } catch (RuntimeException failure) {
            facts.put("exception", text(failure.getClass().getSimpleName()));
            throw failure;
        } finally {
            facts.put("receipt", receipt == null ? "UNKNOWN" : receipt.kind.name());
            facts.put("consumed", receipt == null ? "UNKNOWN" : Integer.toString(receipt.consumed));
            facts.put("reason", receipt == null ? "UNKNOWN" : text(receipt.reason));
            facts.put("termination", "EXECUTION_RECEIPT_ONLY");
            facts.put("shots", DsLearnTrace.admittedAfter(lease, cursor));
            try {
                DsLearnTrace.audit(lease, new DsDecisionEvidence(snap.gameTime, text(proposal.proposalId), facts));
            } catch (IllegalArgumentException budget) {
                DsLearnTrace.auditDrop(lease);
            }
        }
    }

    private static Map<String, String> before(String build, String policy, DsActionProposal p, DsSituationSnapshot s) {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("build", text(build)); f.put("policy", text(policy));
        f.put("scenario", "UNKNOWN"); f.put("weaponVersion", text(build)); f.put("physicsVersion", text(build));
        f.put("task", "UNKNOWN"); f.put("module", text(p.instanceId)); f.put("action", p.kind.name());
        f.put("target", text(p.targetId));
        DsTargetRef target = s.air != null && s.air.id.equals(p.targetId) ? s.air
                : s.ground != null && s.ground.id.equals(p.targetId) ? s.ground : null;
        f.put("observedAt", target == null ? "UNKNOWN" : Long.toString(target.seenAt));
        // The old snapshot does not identify the original sensor; never invent RADAR/EO provenance.
        f.put("observationSource", "UNKNOWN"); f.put("uncertainty", "UNKNOWN");
        f.put("range", target == null ? "UNKNOWN" : number(s.range));
        f.put("aim", target == null ? "UNKNOWN" : number(s.aimX) + "," + number(s.aimY) + "," + number(s.aimZ));
        f.put("inbound", Boolean.toString(s.inbound)); f.put("aligned", Boolean.toString(s.noseAligned));
        f.put("ammo", p.kind == DsActionKind.NOSE_GUN_BURST && s.noseAmmo >= 0
                ? Integer.toString(s.noseAmmo) : "UNKNOWN");
        f.put("rwr", s.rwrKind + ":" + s.rwrLevel + ":" + s.rwrSector);
        f.put("communication", "UNKNOWN"); f.put("legalCards", "UNKNOWN"); f.put("selectedCard", "UNKNOWN");
        f.put("selectionReason", "ARBITER_GRANTED priority=" + p.priority);
        f.put("expected", "ACTUAL_LAUNCH_IF_PREREQUISITES_HOLD");
        f.put("exit", "UNKNOWN");
        return f;
    }

    private static String text(String value) {
        if (value == null || value.isBlank()) return "UNKNOWN";
        return value.length() <= DsDecisionEvidence.MAX_TEXT ? value : value.substring(0, DsDecisionEvidence.MAX_TEXT);
    }
    private static String number(double value) { return Double.isFinite(value) ? Double.toString(value) : "UNKNOWN"; }

    private static boolean weapon(DsActionKind kind) {
        if (kind == null) return false;
        return switch (kind) {
            case BOMB_RELEASE, NOSE_GUN_BURST, TAIL_GUN_BURST, AAM_CLOSE, AAM_FAR, AGM_FIRE,
                    COUNTERMEASURE, HELI_GUN_BURST, PGM_RELEASE, TORPEDO_RELEASE, ARM_FIRE, MINE_DROP -> true;
            default -> false;
        };
    }
}
