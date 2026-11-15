import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-40 gates (user 11-15 "我觉得你还是要继续精进": the capital's street walls half built - its outer grid's blocks a single row
 * of houses deep, its four diagonal avenues out of the square with hardly a house along them):
 * <ol>
 * <li>the capital's frontage (CityChecks.frontage) 60 % built and more (v45: 51 %; MUT_THIN_BLOCKS 57 leaves its grid's blocks
 * thin);</li>
 * <li>each of the capital's four diagonal avenues out of its square 45 % built and more along its frontage (v45: 17-57 %; their
 * turned houses' doors stand in a bay: MUT_NO_DOOR_BAY 58 refuses them).</li>
 * </ol>
 */
final class CityBlockChecks {
    private CityBlockChecks() {}

    static final double CAPITAL_FRONT = 0.60, DIAGONAL_FRONT = 0.45;

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        if (p.version < 46 || !p.capital || plan.size() == 0) return;
        double front = CityChecks.frontage(s, p, plan);
        List<String> diag = new ArrayList<>();
        double worst = 1;
        for (CityPlan.Street st : plan.streets) {
            if (st.kind != 1 || st.n() < 60) continue;
            // a diagonal avenue: from the square's rim, about 45 degrees all along its first 60 samples
            double r0 = Math.hypot(st.x[0] - plan.squareX, st.z[0] - plan.squareZ);
            if (plan.squareRadius <= 0 || r0 > plan.squareRadius + 2) continue;
            boolean diagonal = true;
            for (int i = 0; i < 60 && diagonal; i++) if (Math.abs(Math.abs(st.dx[i]) - Math.abs(st.dz[i])) > 0.15) diagonal = false;
            if (!diagonal) continue;
            double f = along(s, p, plan, st);
            worst = Math.min(worst, f);
            diag.add(String.format("%d,%d %.0f%%", (int) Math.signum(st.dx[10]), (int) Math.signum(st.dz[10]), f * 100));
        }
        System.out.printf("  %s CITY-40 frontage %.0f%%, diagonal avenues %s%n", s.name, front * 100, diag);
        CityChecks.check(front >= CAPITAL_FRONT, s.name + ": CITY-40 the capital's street walls " + Math.round(CAPITAL_FRONT * 100) + " % built and more (" + Math.round(front * 100) + " %)");
        CityChecks.check(diag.size() == 4 && worst >= DIAGONAL_FRONT, s.name + ": CITY-40 the four diagonal avenues out of the square " + Math.round(DIAGONAL_FRONT * 100) + " % built and more along their frontage (" + diag + ")");
    }

    /** The share of a street's frontage cells (just beyond its pavement, both sides, inside the radius) on a lot. */
    static double along(CityChecks.Scene s, CityParams p, CityPlan plan, CityPlan.Street st) {
        int built = 0, all = 0;
        double off = p.streetHalf + p.pavement + 1;
        Set<Long> seen = new HashSet<>();
        for (int i = 6; i < st.n() - 6; i++)
            for (int side = -1; side <= 1; side += 2) {
                int x = (int) Math.round(st.x[i] - st.dz[i] * side * off), z = (int) Math.round(st.z[i] + st.dx[i] * side * off);
                long c = CityPlan.cell(x, z);
                if (!seen.add(c) || plan.street.containsKey(c) || s.wet(x, z) || Math.hypot(x - s.cx, z - s.cz) > p.radius - 4) continue;
                all++;
                if (plan.lots.contains(c)) built++;
            }
        return all == 0 ? 0 : (double) built / all;
    }
}
