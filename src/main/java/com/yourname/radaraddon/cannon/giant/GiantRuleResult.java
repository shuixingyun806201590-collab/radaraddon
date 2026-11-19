package com.yourname.radaraddon.cannon.giant;

import java.util.List;

/** ROT-2b: what {@link GiantRules#check} found. Errors stop forming; warnings are told once. Top-level record. */
public record GiantRuleResult(List<String> errors, List<String> warnings) {
    public boolean ok() {
        return errors.isEmpty();
    }
}
