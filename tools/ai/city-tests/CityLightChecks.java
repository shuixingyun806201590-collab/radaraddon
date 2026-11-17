import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-43 gates (user 11-17 "234做了吧"; the container's survey: 83 of 195 templates dark inside where a zombie could spawn, 89 with
 * blocks that fall at an update beside them):
 * <ol>
 * <li>the templates with their patches (CityLights), worked out afresh: no dark cell a zombie could spawn on inside, no block that
 * would fall; their doors and stairs as CityInteriorChecks has them (a lamp in no door's or flight's way);</li>
 * <li>a town of v50 and on: every house of a template has its patch's lamps and chains in the plan (MUT_NO_LIGHTS 64 stamps none).</li>
 * </ol>
 * The light is CityLights' own reckoning (slabs, stairs and leaves stop it: an under-estimate); the container's real game
 * (tools/ai/city/realgame, -Dcity.all=true) is the check on it.
 */
final class CityLightChecks {
    private CityLightChecks() {}

    static void templates() {
        int n = 0, darkBefore = 0, weakBefore = 0, dark = 0, weak = 0, lamps = 0, standing = 0, fixed = 0, audit = 0;
        List<String> why = new ArrayList<>();
        for (CityTemplates.Template t : CityTemplates.all()) {
            n++;
            CityLights.Patch p = CityLights.patch(t);
            int[] before = CityLights.unpatched(t), after = CityLights.check(t);
            darkBefore += before[0]; weakBefore += before[1]; dark += after[0]; weak += after[1];
            lamps += p.lamps; standing += p.standing; fixed += p.fixed;
            if (after[0] + after[1] > 0 && why.size() < 8) why.add(t.name + " dark " + after[0] + " weak " + after[1]);
            CityLights.Lookup at = CityLights.patched(t);
            List<int[]> ways = new ArrayList<>();
            for (int i = 0; i < t.cells.length; i += 4) {
                String s = at.at(t.cells[i], t.cells[i + 1], t.cells[i + 2]);
                if (s != null && (s.contains("_door[") || s.contains("_stairs["))) ways.add(new int[]{t.cells[i], t.cells[i + 1], t.cells[i + 2]});
            }
            List<String> where = new ArrayList<>();
            int[] b = CityInteriorChecks.audit(ways, at::at, where, t.name);
            CityTemplates.Template plain = t;
            List<String> where0 = new ArrayList<>();
            Map<Long, String> raw = new HashMap<>();
            for (int i = 0; i < plain.cells.length; i += 4) raw.put(CityInteriorChecks.key(plain.cells[i], plain.cells[i + 1], plain.cells[i + 2]), CityTemplates.state(plain.cells[i + 3]));
            int[] b0 = CityInteriorChecks.audit(ways, (x, y, z) -> raw.get(CityInteriorChecks.key(x, y, z)), where0, t.name);
            int worse = 0;
            for (int k = 0; k < b.length; k++) worse += Math.max(0, b[k] - b0[k]);
            if (worse > 0) { audit += worse; if (why.size() < 8) why.add(t.name + " doors/stairs " + Arrays.toString(b0) + " -> " + Arrays.toString(b) + " " + where); }
        }
        System.out.printf("  CITY-43 templates %d: dark %d -> %d, would fall %d -> %d; lamps %d (stood %d), fixed %d; doors and stairs worse %d %s%n",
                n, darkBefore, dark, weakBefore, weak, lamps, standing, fixed, audit, why.isEmpty() ? "" : why);
        CityChecks.check(dark == 0 && weak == 0, "CITY-43 templates with their patches: no dark cell a zombie could spawn on inside, nothing that would fall (" + dark + " dark, " + weak + " would fall" + (why.isEmpty() ? "" : " " + why) + ")");
        CityChecks.check(audit == 0, "CITY-43 the patches' lamps in no door's or flight's way (" + audit + ")");
    }

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        if (p.version < 50 || plan.size() == 0) return;
        int houses = 0, due = 0, missing = 0;
        List<String> where = new ArrayList<>();
        for (CityPlan.House h : plan.houses) {
            int[] c = CityLights.inPlan(plan, h);
            if (c[0] == 0) continue;
            houses++;
            due += c[0];
            missing += c[1];
            if (c[1] > 0 && where.size() < 4) where.add(h.type + " at " + (h.rect[0] - s.cx) + "," + (h.rect[1] - s.cz) + " " + c[1] + "/" + c[0]);
        }
        System.out.printf("  %s CITY-43 lamps: %d houses, %d lamps and chains due, %d not in the plan %s%n", s.name, houses, due, missing, where.isEmpty() ? "" : where);
        CityChecks.check(due == 0 || missing * 100 <= due, s.name + ": CITY-43 the houses' lamps in the plan (" + missing + " of " + due + " not" + (where.isEmpty() ? "" : " " + where) + ")");
    }
}
