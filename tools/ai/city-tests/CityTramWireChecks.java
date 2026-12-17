import com.yourname.radaraddon.campaign.city.*;

/** Replay the tram layouts on both sides of v40, including the capital's round square. */
public class CityTramWireChecks {
    static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (ok) return;
        failed++;
        System.out.println("FAIL " + what);
    }

    public static void main(String[] a) throws Exception {
        CityTemplates.all();
        for (String name : new String[]{"plain", "riverside", "capital"}) {
            CityChecks.Scene s = null;
            for (CityChecks.Scene x : CityChecks.scenes()) if (x.name.equals(name)) s = x;
            for (int version : new int[]{39, CityPlanner.VERSION}) {
                CityParams p = new CityParams();
                // a v39 capital stands at the radius it was saved with (260; CAPITAL_RADIUS is 300 since CITY-34)
                if (name.equals("capital")) { p.radius = version < 40 ? 260 : CityParams.CAPITAL_RADIUS; p.capital = true; }
                p.province = CityChecks.PROVINCE.getOrDefault(name, -1);
                CityPlanner.forVersion(p, version);
                CityPlan plan = CityPlanner.plan(s, p, s.cx, s.cz, s.entry, CityChecks.seedOf(name));
                String label = name + " v" + version;
                int rails = 0, spans = 0, x = 0, z = 0;
                for (CityTramLink w : plan.legacyTramLinks) {
                    Integer lev = plan.street.get(CityPlan.cell(w.x(), w.z()));
                    if (lev == null) continue;
                    String track = plan.get(w.x(), lev + 1, w.z());
                    if (w.y() == lev + 7 && track != null && track.startsWith("minecraft:rail[")) rails++;
                    if (w.y() == lev + 8) spans++;
                    if (w.alongX()) x++; else z++;
                }
                check(rails > 0 && spans > 0 && x > 0 && z > 0, label + " missing legacy wire coverage");
                int[] totals = new int[4];
                plan.forEach((bx, by, bz, id) -> {
                    if (id.equals("minecraft:chain[axis=x]") || id.equals("minecraft:chain[axis=z]")) totals[0]++;
                    if (id.startsWith("minecraft:rail[")) totals[1]++;
                    if (id.startsWith("minecraft:lantern[")) totals[2]++;
                    if (id.startsWith("minecraft:chain[axis=y")) totals[3]++;
                });
                check(totals[0] == 0, label + " overhead chain remains");
                check(totals[1] > 0 && totals[2] > 0 && totals[3] > 0, label + " lost track, lighting or vertical chains");
                System.out.println("tram wires: " + label + " contact=" + rails + " span=" + spans + " remaining=" + totals[0]);
                if (failed != 0) throw new AssertionError(label);
            }
        }
        System.out.println("CityTramWireChecks checks=" + checks + " failed=" + failed);
    }
}
