import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-30 gates (user 11-05 "按地形换城的风格"), from the plan only: each scene's town takes the style of its ground (the hills, a
 * river, the sea, the plain), and a hill, sea or river town shows it - of its main palettes, walls, roofs, trim, road, gable and
 * street trees four and more the style's. Across the scenes the three styles look different.
 */
final class CityStyleChecks {
    static final Map<String, String> STYLE = Map.ofEntries(Map.entry("plain", "plain"), Map.entry("hill", "hill"), Map.entry("coast", "coast"), Map.entry("riverside", "river"),
            Map.entry("mc-river", "river"), Map.entry("mc-river-hills", "hill"), Map.entry("mc-coast", "coast"), Map.entry("mc-hills", "hill"), Map.entry("valley", "river"),
            Map.entry("capital", "plain"), Map.entry("bay", "coast"), Map.entry("estuary", "coast"));
    /** Per style: palettes, wall, roof, trim, road, gable, first street tree (as the plan's character and skyline name them). */
    static final Map<String, String[]> LOOK = Map.of(
            "hill", new String[]{"stone/cream", "stone_brick", "polished_blackstone_brick", "sandstone", "basalt", "neck", "iep"},
            "coast", new String[]{"plaster/yellow", "end_stone_brick", "brick", "quartz", "klinker", "bell", "populier"},
            "river", new String[]{"brick/brickwhite", "brick", "deepslate_tile", "sandstone", "setts", "step", "linde"});
    static final Map<String, String> SEEN = new TreeMap<>();

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name, want = STYLE.get(n);
        if (want == null) return;
        CityChecks.check(want.equals(plan.style), n + ": CITY-30 the town's style by its ground (" + plan.style + ", should be " + want + ")");
        String[] look = LOOK.get(plan.style);
        if (look == null) return;
        // "stone/cream neck | walls brick, roofs deepslate_tile, trim quartz, road setts, square chequer"
        String c = plan.character;
        String pals = c.substring(0, c.indexOf(' ')), gable = c.substring(c.indexOf(' ') + 1, c.indexOf(" |"));
        Map<String, String> kv = new HashMap<>();
        for (String part : c.substring(c.indexOf('|') + 1).split(",")) { String[] q = part.trim().split(" ", 2); if (q.length == 2) kv.put(q[0], q[1]); }
        String tree = plan.skyline.replaceAll("^.*trees ([a-z]+).*$", "$1");
        String[] got = {pals, kv.get("walls"), kv.get("roofs"), kv.get("trim"), kv.get("road"), gable, tree};
        int match = 0;
        for (int i = 0; i < look.length; i++) if (look[i].equals(got[i])) match++;
        CityChecks.check(match >= 4, n + ": CITY-30 a " + plan.style + " town looks it: " + match + " of " + look.length + " (" + String.join(", ", got) + ")");
        SEEN.put(plan.style + " " + n, pals + " " + gable + " " + kv.get("walls") + " " + kv.get("roofs"));
    }

    /** After the scenes: the hill, sea and river towns look three ways. */
    static void across() {
        Map<String, Set<String>> by = new TreeMap<>();
        for (Map.Entry<String, String> e : SEEN.entrySet()) by.computeIfAbsent(e.getKey().split(" ")[0], k -> new HashSet<>()).add(e.getValue());
        Set<String> firsts = new HashSet<>();
        for (Set<String> v : by.values()) firsts.add(v.iterator().next());
        System.out.println("  styles by ground " + SEEN);
        if (by.size() >= 3) CityChecks.check(firsts.size() >= 3, "CITY-30 hill, sea and river towns look three ways (" + by + ")");
    }
}
