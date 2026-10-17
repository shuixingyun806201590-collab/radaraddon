package com.yourname.radaraddon.radionet;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** One bounded mission component on RadioCallSnap, not a second task board or learning store. */
public final class RadioJointTask {
    public static final int MAX_MEMBERS = 8;
    public long team, leader, target, started, phaseAt, lastPlan = -1;
    public String phase = "PREPARE", reason = "", outcome = "UNKNOWN";
    public int replans;
    public long emissionSeenAt = -1;
    public long emissionObserver, emitter;
    public long emissionReportedAt = -1;
    public String emission = "UNKNOWN";
    public final List<RadioJointMember> members = new ArrayList<>();
    public final List<RadioJointReview> reviews = new ArrayList<>();
    public boolean terminal() { return phase.equals("END"); }
    public RadioJointMember member(long ship) {
        for (RadioJointMember m : members) if (m.ship == ship) return m;
        return null;
    }
    public void transition(String next, String why, long now) {
        if (terminal()) return;
        if (!next.equals(phase)) { phase = next; phaseAt = now; }
        reason = why;
    }
    public void review(int taskId, long actor, String role, String why, long now) {
        if (reviews.size() >= 8) return;
        for (RadioJointReview r : reviews) if (r.actor == actor && r.actual.equals(why)) return;
        RadioJointReview r = new RadioJointReview(); r.actor = actor; r.tick = now;
        r.context = role + ";task=" + taskId; r.expected = "FULFIL_ROLE_WITH_FRESH_OBSERVATIONS_AND_ACK";
        r.actual = why; r.evidence = "radioCall:" + taskId + ";member:" + actor + ";tick:" + now;
        if (why.contains("LINK") || why.contains("HEARTBEAT") || why.contains("COMMUNICATION")) {
            r.hypothesis = "COMMUNICATION_OR_ACTOR_EXIT"; r.confidence = "OBSERVED_MISSING_HEARTBEAT_ONLY";
            r.alternatives = "DESTROYED_UNLOADED_PAUSED_OR_RADIO_REMOVED";
            r.candidate = "VERIFY_BACKUP_AND_REJOIN_TIMEOUT_IN_CONTROLLED_RUNS";
        } else if (why.contains("REPLACEMENT") || why.contains("SUPPORT")) {
            r.hypothesis = "TASK_ALLOCATION_OR_SUPPORT_DEPENDENCY";
            r.alternatives = "INSUFFICIENT_RESOURCES_OBSERVATION_OR_OPPONENT";
            r.candidate = "COMPARE_SAME_RESOURCES_WITH_EARLIER_BACKUP";
        } else if (why.equals("ESCORT_TETHER_AND_PROTECTED_DAMAGE")) {
            r.hypothesis = "ESCORT_CHASE_MAY_HAVE_REDUCED_COVER"; r.confidence = "CORRELATED_NOT_CAUSAL";
            r.alternatives = "OPPONENT_STRENGTH_DAMAGE_IN_FLIGHT_OR_OTHER_ATTACKER";
            r.candidate = "COMPARE_BOUNDED_400M_TETHER_WITH_600M_BASELINE";
        }
        reviews.add(r);
    }
    public void advance(long now, boolean leaderAvailable, boolean strikeAvailable,
            boolean escortReady, boolean threat, boolean targetObserved) {
        if (terminal() || lastPlan == now) return;
        lastPlan = now;
        if (replans > 3) transition("RETREAT", "REPLAN_BUDGET", now);
        if (now < started || now - started > 2400) {
            transition("RETREAT", now < started ? "CLOCK_REWIND" : "TASK_TIMEOUT", now);
        }
        if (phase.equals("RETREAT")) {
            if (now - phaseAt >= 200) transition("END", reason, now);
            return;
        }
        if (!leaderAvailable || !strikeAvailable) {
            if (!phase.equals("REPLAN")) replans++;
            transition("REPLAN", !leaderAvailable ? "LEADER_LOST_OR_UNLINKED" : "STRIKE_UNAVAILABLE", now);
            if (replans > 3 || now - phaseAt >= 160) transition("RETREAT", "NO_REPLACEMENT", now);
            return;
        }
        if (phase.equals("PREPARE") || phase.equals("REPLAN")) transition("ASSIGN", "CAPABILITY_MATCH", now);
        else if (phase.equals("ASSIGN")) transition("ASSEMBLE", "READBACK_REQUIRED", now);
        else if (phase.equals("ASSEMBLE")) {
            if (targetObserved && (!threat || escortReady)) transition("EXECUTE", "SUPPORT_READY", now);
            else if (now - phaseAt >= 200) transition("RETREAT", "SUPPORT_OR_OBSERVATION_TIMEOUT", now);
        } else if (phase.equals("EXECUTE") && (!targetObserved || threat && !escortReady))
            transition("ASSEMBLE", !targetObserved ? "CONTACT_EXPIRED" : "ESCORT_REQUIRED", now);
    }
    public CompoundTag save() {
        CompoundTag t = new CompoundTag(); t.putInt("version", 1);
        t.putLong("team", team); t.putLong("leader", leader); t.putLong("target", target);
        t.putLong("started", started); t.putLong("phaseAt", phaseAt); t.putString("phase", phase);
        t.putString("reason", reason); t.putString("outcome", outcome); t.putInt("replans", replans);
        t.putLong("emissionSeenAt", emissionSeenAt); t.putString("emission", emission);
        ListTag list = new ListTag(); for (RadioJointMember m : members) list.add(m.save());
        t.put("members", list);
        ListTag reviewList = new ListTag(); for (RadioJointReview r : reviews) reviewList.add(r.save());
        t.put("reviews", reviewList); return t;
    }
    public static RadioJointTask load(CompoundTag t) {
        if (t.getInt("version") != 1) return null;
        RadioJointTask task = new RadioJointTask(); task.team = t.getLong("team");
        task.leader = t.getLong("leader"); task.target = t.getLong("target");
        task.started = t.getLong("started"); task.phaseAt = t.getLong("phaseAt");
        task.outcome = t.getString("outcome"); task.replans = Math.min(4, Math.max(0, t.getInt("replans")));
        task.phase = t.getString("phase").equals("END") ? "END" : "REPLAN";
        task.reason = "RELOAD_REQUIRES_FRESH_READBACK";
        task.emissionSeenAt = -1; task.emission = "UNKNOWN";
        ListTag reviewList = t.getList("reviews", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(8, reviewList.size()); i++) task.reviews.add(RadioJointReview.load(reviewList.getCompound(i)));
        ListTag list = t.getList("members", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(MAX_MEMBERS, list.size()); i++) {
            RadioJointMember m = RadioJointMember.load(list.getCompound(i));
            if (m.ship > 0 && task.member(m.ship) == null) task.members.add(m);
        }
        return task.team == 0 || task.target <= 0 || task.started < 0 ? null : task;
    }
}
