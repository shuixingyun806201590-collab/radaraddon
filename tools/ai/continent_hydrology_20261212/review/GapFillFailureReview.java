import com.yourname.radaraddon.worldgen.continent.GapFill;
import java.util.Arrays;

/** Independent reproducer: a decorative canopy is not a natural terrain overhang. */
public final class GapFillFailureReview {
    static final int AIR = 0, EARTH = 1, LEAF = 2;
    static final class Column implements GapFill.Column {
        final int[] states = new int[128];
        int writes;
        Column(int surface) { Arrays.fill(states, 0, surface + 1, EARTH); }
        public boolean air(int y) { return states[y] == AIR; }
        public boolean fillable(int y) { return states[y] != AIR; }
        public void copy(int from, int to) { states[to] = states[from]; writes++; }
        public void clear(int y) { states[y] = AIR; writes++; }
        public int neighbourMinTop() { return 65; }
    }
    public static void main(String[] args) {
        Column tree = new Column(65);
        tree.states[72] = LEAF;
        GapFill.fillColumn(tree, 72, 0);
        int filled = 0;
        for (int y = 66; y <= 71; y++) if (tree.states[y] == EARTH) filled++;
        Column openPit = new Column(60);
        GapFill.fillColumn(openPit, 60, 0);
        if (filled != 6 || openPit.writes != 0) throw new AssertionError("Known baseline changed; reevaluate findings");
        System.out.println("{\"canopy_height\":72,\"natural_ground\":65,\"incorrect_earth_blocks_added_under_leaves\":" + filled
            + ",\"surface_pit_depth\":5,\"surface_pit_repair_writes\":" + openPit.writes + "}");
    }
}
