# SEAD R4: multi-domain destruction filtering and crater-edge allocations

Executor GPT-6. Reviewer: independent pending. Deploy: Grok4.6 from integrate-* only.
Base integrate-sead-dead-20261210@7cac2954b2e16dcd03d60c6b5505ac84f5a9369e.
Owned production:
- destruction/WeaponDestructionService.java
- destruction/DestructionFrameIndex.java (new)
- destruction/DestructionBreaker.java
- destruction/DestructionParticleBudget.java

Tech-card checked: TK-009 mandatory bounded waiting, F1 hold ordering, real chunk lease, stalled/expired watchdog. Preserve exact CBC damage/Forge event filtering, existing block and game events and client update flags.

Acceptance: 1) same grouped Forge event candidate order and filtered/ship hooks, including cross-dimension and duplicate domains, 2) 32 break particles/tick but not other event suppression, 3) no per-cell new chunk load or missed neighbour update, 4) isolated pure Java17 tests and source diff, 5) independent review, full Forge/CBC/VS real-world test, real SEAD PAC blast frame/P99 vs baseline. Last two still NOT_RUN. This change is a candidate, not deployed.
See tools/ai/sead_optimization_20261211/r4/README.md.

- 本机统一合线回执：R1/PR39、R2/PR40、R3/PR41、R4/PR42均包含于b238b4e73e54；完整编译/reobf/seal通过，27CE2B18已部署海猴并备份3781。专项结果与实机未验边界见[统一交付卡](2026-12-11-flight-stalls.md)。
