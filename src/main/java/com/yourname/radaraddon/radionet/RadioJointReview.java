package com.yourname.radaraddon.radionet;

import net.minecraft.nbt.CompoundTag;

/** Bounded, revisable hypothesis on the original task; never an update to a formal policy or weapon fact. */
public final class RadioJointReview {
    public long tick, actor;
    public String context = "", expected = "", actual = "", evidence = "", hypothesis = "UNKNOWN";
    public String confidence = "INSUFFICIENT", alternatives = "UNKNOWN", candidate = "NONE";
    public String validation = "MATCHED_SCENARIOS_AND_INDEPENDENT_REGRESSION", status = "PENDING_VALIDATION";
    private static String text(String s) { return s == null ? "UNKNOWN" : s.substring(0, Math.min(128, s.length())); }
    public CompoundTag save() {
        CompoundTag t = new CompoundTag(); t.putLong("tick", tick); t.putLong("actor", actor);
        t.putString("context", text(context)); t.putString("expected", text(expected)); t.putString("actual", text(actual));
        t.putString("evidence", text(evidence)); t.putString("hypothesis", text(hypothesis));
        t.putString("confidence", text(confidence)); t.putString("alternatives", text(alternatives));
        t.putString("candidate", text(candidate)); t.putString("validation", text(validation)); t.putString("status", text(status)); return t;
    }
    public static RadioJointReview load(CompoundTag t) {
        RadioJointReview r = new RadioJointReview(); r.tick = t.getLong("tick"); r.actor = t.getLong("actor");
        r.context = text(t.getString("context")); r.expected = text(t.getString("expected")); r.actual = text(t.getString("actual"));
        r.evidence = text(t.getString("evidence")); r.hypothesis = text(t.getString("hypothesis"));
        r.confidence = text(t.getString("confidence")); r.alternatives = text(t.getString("alternatives"));
        r.candidate = text(t.getString("candidate")); r.validation = text(t.getString("validation"));
        r.status = text(t.getString("status")); return r;
    }
}
