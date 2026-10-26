package com.yourname.radaraddon.ecs2;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Planner output for one scan.
 * @param fire          shots to execute now
 * @param recommend     semi-automatic cards (not fired)
 * @param reasons       why each considered track got no new shot (absent = a shot is planned)
 * @param gunTargets    threats for the CIWS, priority order
 * @param rcws          RCWS station assignments
 * @param opportunities remaining intercept chances per track before the inner zone, -1 = not closing
 * @param intent        the weapon family the plan puts on each track (fired, recommended or guns)
 */
public record EcsPlan(List<EcsPlanItem> fire, List<EcsPlanItem> recommend, Map<UUID, EcsRejectReason> reasons,
                      List<UUID> gunTargets, List<EcsPlanItem> rcws, EcsGunPolicy gunPolicy,
                      Map<UUID, Integer> opportunities, Map<UUID, Integer> intent) {}
