package com.yourname.radaraddon.munitions;

/** TAOV AI 船的等效质量账（基线质量 + 已扣）。必须独立顶层类，禁止 {@code AiCombatMass$Debit}。 */
public record AiCombatDebit(double baseline, double debit) {
}
