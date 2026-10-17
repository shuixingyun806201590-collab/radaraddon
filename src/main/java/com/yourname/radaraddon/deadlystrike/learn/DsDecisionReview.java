package com.yourname.radaraddon.deadlystrike.learn;

import java.util.*;

/** Conservative, reproducible R2 review. A hypothesis is not a learned policy or a task result. */
public final class DsDecisionReview {
    public final String evidenceRef;
    public final Map<String, String> context;
    public final String expected, actual;
    public final Set<DsFailureCause> hypotheses;
    public final Map<DsFailureCause, String> confidence;
    public final List<String> alternatives;
    public final String candidate, validation, metrics, status;

    public DsDecisionReview(DsDecisionEvidence evidence) {
        evidenceRef = evidence.tick + ":" + evidence.actionId;
        context = evidence.facts;
        expected = evidence.fact("expected");
        actual = evidence.fact("receipt");
        hypotheses = evidence.causes();
        EnumMap<DsFailureCause, String> certainty = new EnumMap<>(DsFailureCause.class);
        for (DsFailureCause cause : hypotheses) certainty.put(cause, switch (cause) {
            case WEAPON_REJECTED, CONSTRAINT_VIOLATION, COMMUNICATION -> "DIRECT_REPORTED_FACT";
            case INFRASTRUCTURE -> "EXCEPTION_OBSERVED_EXECUTION_UNKNOWN";
            case WEAPON_NOT_GENERATED -> "REPORTED_NO_SPAWN_NOT_INDEPENDENTLY_CONFIRMED";
            default -> "INSUFFICIENT_EVIDENCE";
        });
        confidence = Collections.unmodifiableMap(certainty);
        alternatives = List.of("LEGAL_ACTION_CAN_FAIL", "FAULT_CAN_MASK_VALID_TACTIC", "LUCK_DOES_NOT_VALIDATE_DECISION", "UNKNOWN");
        // No task outcome or validated card-specific improvement is available in this contract yet.
        candidate = "NONE_PENDING_TASK_AND_OUTCOME_EVIDENCE";
        validation = "REBUILD_SAME_SCENARIO_AND_COMPARE_INDEPENDENT_SCENARIOS";
        metrics = "EXECUTION_FAILURES,TASK_SUCCESS,LOSSES,AMMUNITION,TIME,REGRESSIONS";
        status = evidence.reviewStatus();
    }
}
