package com.yourname.radaraddon.campaign.city;

import java.util.function.LongPredicate;

/** CITY-12 (user 11-03 "继续多样化升级"): the street and garden trees of four kinds (CityIdentity.TREES). */
final class CityTrees {
    private CityTrees() {
    }

    private static final String[] WOOD = {"oak", "dark_oak", "birch", "cherry"};
    private static final int[] TRUNK = {4, 5, 8, 3};
    private static final double[] VASE = {0, 0, 0, 0, 1.6, 2.4, 2.9, 2.6, 1.6};

    /**
     * A tree whose trunk stands on (x, y - 1, z), persistent leaves: a lime's round crown (linde), an elm's vase wider at the top
     * (iep), a poplar's slim column (populier), a flowering cherry's low cloud (sierkers). Leaves only on columns {@code allowed}
     * takes, into air, and 5 clear over a carriageway at its own level (on a slope it may stand higher than the tree).
     */
    static void tree(CityPlan plan, int x, int y, int z, int kind, LongPredicate allowed) {
        int trunk = TRUNK[kind];
        for (int k = 0; k < trunk; k++) plan.set(x, y + k, z, "minecraft:" + WOOD[kind] + "_log[axis=y]");
        String leaves = "minecraft:" + WOOD[kind] + "_leaves[distance=1,persistent=true]";
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++)
                for (int dy = 1; dy <= 10; dy++) {
                    int r2 = dx * dx + dz * dz;
                    if (r2 == 0 && dy < trunk) continue;
                    boolean in;
                    switch (kind) {
                        case CityIdentity.IEP: in = dy < VASE.length && r2 <= VASE[dy] * VASE[dy]; break;
                        case CityIdentity.POPULIER: in = dy >= 2 && (dy <= 8 ? r2 <= 1 : r2 == 0); break;
                        case CityIdentity.SIERKERS: in = dy >= 2 && dy <= 5 && r2 + (dy - 3) * (dy - 3) * 2 <= 6; break;
                        default: in = dy >= 3 && dy <= 6 && r2 + (dy - 4) * (dy - 4) <= 6 && !(r2 == 0 && dy < 5);
                    }
                    if (!in) continue;
                    long c = CityPlan.cell(x + dx, z + dz);
                    Integer sl = plan.street.get(c);
                    if (sl != null && plan.streetKind.get(c) != 1 && y + dy <= sl + 5) continue;
                    if (!allowed.test(c)) continue;
                    String cur = plan.get(x + dx, y + dy, z + dz);
                    if (cur == null || CityPlan.AIR.equals(cur)) plan.set(x + dx, y + dy, z + dz, leaves);
                }
    }
}
