package com.yourname.radaraddon.deadlystrike.learn;

import java.util.*;

/** Bounded actor-visible facts within the existing episode file. No critic truth or policy mutations. */
public final class DsDecisionEvidence {
    public static final int MAX_FIELDS = 32, MAX_TEXT = 128, MAX_CHARS = 2048;
    private static final Set<String> KEYS = Set.of("task", "policy", "scenario", "weaponVersion", "physicsVersion",
            "build", "module", "action", "target", "observedAt", "observationSource", "uncertainty", "range",
            "aim", "inbound", "aligned", "ammo", "rwr", "communication", "legalCards", "selectedCard",
            "selectionReason", "expected", "exit", "receipt", "consumed", "reason", "termination",
            "constraintViolation", "exception");
    public final long tick;
    public final String actionId;
    public final Map<String, String> facts;

    public DsDecisionEvidence(long tick, String actionId, Map<String, String> facts) {
        if (tick < 0 || actionId == null || actionId.isBlank() || actionId.length() > MAX_TEXT
                || facts == null || facts.size() > MAX_FIELDS) throw new IllegalArgumentException("evidence budget");
        TreeMap<String, String> copy = new TreeMap<>();
        int chars = actionId.length();
        for (var entry : facts.entrySet()) {
            String key = entry.getKey(), value = entry.getValue();
            if (!KEYS.contains(key) || value == null || value.length() > MAX_TEXT)
                throw new IllegalArgumentException("actor fact");
            chars += key.length() + value.length();
            copy.put(key, value);
        }
        if (chars > MAX_CHARS) throw new IllegalArgumentException("evidence size");
        this.tick = tick;
        this.actionId = actionId;
        this.facts = Collections.unmodifiableMap(copy);
    }

    public String fact(String key) { return facts.getOrDefault(key, "UNKNOWN"); }

    /** Only direct evidence is diagnosed; a miss or a win alone says nothing about card quality. */
    public Set<DsFailureCause> causes() {
        EnumSet<DsFailureCause> out = EnumSet.noneOf(DsFailureCause.class);
        String receipt = fact("receipt");
        if (receipt.equals("BLOCKED")) out.add(DsFailureCause.WEAPON_REJECTED);
        if (receipt.equals("FAILED") && fact("consumed").equals("0")) out.add(DsFailureCause.WEAPON_NOT_GENERATED);
        if (!fact("exception").equals("UNKNOWN")) out.add(DsFailureCause.INFRASTRUCTURE);
        if (fact("constraintViolation").equals("true")) out.add(DsFailureCause.CONSTRAINT_VIOLATION);
        if (fact("communication").equals("LOST")) out.add(DsFailureCause.COMMUNICATION);
        if (fact("observationSource").equals("UNKNOWN")) out.add(DsFailureCause.OBSERVATION_INSUFFICIENT);
        try {
            long observed = Long.parseLong(fact("observedAt"));
            if (observed > tick || tick - observed > 40) out.add(DsFailureCause.OBSERVATION_STALE);
        } catch (NumberFormatException ignored) { out.add(DsFailureCause.OBSERVATION_INSUFFICIENT); }
        // There is no task-outcome or adversary evidence in an execution receipt.
        out.add(DsFailureCause.UNKNOWN);
        return Collections.unmodifiableSet(out);
    }

    /** These execution audits are diagnostic evidence, never automatic tactical rewards or promotions. */
    public boolean eligibleForTacticalReward() { return false; }
    public String reviewStatus() { return "PENDING_VALIDATION"; }
}
