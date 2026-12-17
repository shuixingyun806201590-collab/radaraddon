import com.yourname.radaraddon.campaign.front.FrontShelter;
import com.yourname.radaraddon.campaign.front.FrontRole;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Java 17. The --states output also feeds vanilla BlockStateParser.parseForBlock. */
public final class ShelterCheck {
    private static final Set<String> states = new TreeSet<>();
    private static final int[][] DIRS = {{0,1}, {-1,0}, {0,-1}, {1,0}};

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    // Only count two explicitly cleared blocks above a full floor as a walkable room.
    private static boolean clear(String[] column) {
        return column[0] != null && "air".equals(column[1]) && "air".equals(column[2]);
    }

    private static int reachable(String[][][] b, int turn) {
        int x = 6 + DIRS[turn][0] * 6, z = 6 + DIRS[turn][1] * 6;
        require(clear(b[x][z]), "Buried entrance");
        boolean[][] seen = new boolean[13][13];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        seen[x][z] = true;
        open.add(x * 13 + z);
        int reached = 0;
        while (!open.isEmpty()) {
            int p = open.remove();
            reached++;
            for (int[] d : DIRS) {
                int u = p / 13 + d[0], v = p % 13 + d[1];
                if (u < 0 || v < 0 || u >= 13 || v >= 13 || seen[u][v] || !clear(b[u][v])) continue;
                seen[u][v] = true;
                open.add(u * 13 + v);
            }
        }
        require(seen[6][6], "No path from approach to interior");
        for(int i=-6;i<=6;i++)
            require(seen[6+DIRS[turn][0]*i][6+DIRS[turn][1]*i],"No through route");
        return reached;
    }

    private static int check(int stage, long seed, FrontRole role, Set<Integer> profiles) {
        List<FrontShelter.Cell> cells = FrontShelter.design(stage, seed, role);
        require(cells.equals(FrontShelter.design(stage, seed, role)), "Not repeatable");
        require(!cells.isEmpty() && cells.size() <= 880, "Cell budget");
        for (int turn = 0; turn < 4; turn++) {
            String[][][] b = new String[13][13][9];
            int last = -1, lights = 0, cloth = 0, floor = 0, mass = 0, profile = 17;
            for (var c : cells) {
                int x = c.x(), z = c.z(), y = c.y();
                for (int i = 0; i < turn; i++) {int u = x; x = -z; z = u;}
                require(Math.abs(x) <= 6 && Math.abs(z) <= 6 && y >= -1 && y <= 7, "Out of bounds");
                String[] column = b[x + 6][z + 6];
                require(y >= last && column[y + 1] == null, "Ordering or duplicate");
                last = y;
                column[y + 1] = c.state();
                if (turn == 0) states.add(c.state());
                require(column[0] != null && !column[0].equals("air"), "Missing foundation");
                if (y == -1) floor++;
                if (!c.state().equals("air")) mass++;
                if (c.state().equals("lantern")) {
                    String support = column[y];
                    require(support != null && !support.equals("air") && !support.contains("stairs")
                            && !support.contains("slab"), "Unsupported lantern");
                    lights++;
                }
                if (c.state().equals("red_wool") || c.state().equals("yellow_wool")) {
                    require(y < 7, "Tall marker");
                    cloth++;
                }
                profile = profile * 31 + ((x + 6) * 13 + z + 6) * 6 + y;
            }
            require(floor > 70 && mass > (stage == 3 ? 200 : 300), "Insufficient volume");
            require(lights == 3 && cloth >= 3 && last == FrontShelter.postHeight(role), "Silhouette or details");
            String marker = b[6][6][last+1];
            String base = b[6][6][last];
            require(base!=null && !base.equals("air") && !base.contains("slab") && !base.contains("stairs"),"Missing support");
            require(marker!=null && marker.equals(switch(role){
                case LIGHT -> "polished_basalt[axis=y]";
                case HEAVY -> "chiseled_deepslate";
                case GROUND -> "waxed_oxidized_cut_copper";
            }), "Deck post mismatch");
            int free = 0;
            for (var row : b) for (var column : row) {
                if (column[0] == null) continue;
                require(column[1] != null, "Undeclared topsoil");
                if (clear(column)) free++;
            }
            require(free > (stage == 3 ? 15 : 30) && reachable(b, turn) == free, "Inaccessible room");
            if (turn == 0) profiles.add(profile);
        }
        return cells.size();
    }

    public static void main(String[] args) {
        for (int stage : new int[]{1, 2}) require(FrontShelter.design(stage, 0).isEmpty(), "Early shelter");
        for (var role : FrontRole.values()) {
            int stage = role == FrontRole.LIGHT ? 3 : 4;
            int lo = Integer.MAX_VALUE, hi = 0;
            Set<Integer> profiles = new HashSet<>();
            for (int n = 0; n < 256; n++) {
                int count = check(stage, n == 0 ? Long.MIN_VALUE : n == 1 ? Long.MAX_VALUE : n - 128L, role, profiles);
                lo = Math.min(lo, count);
                hi = Math.max(hi, count);
            }
            require(profiles.size() >= 32, "Insufficient shape variation");
            if (args.length == 0)
                System.out.println(role + " x 256 seeds x 4 turns passed, " + lo + ".." + hi
                        + " cells including air, " + profiles.size() + " profiles");
        }
        if (args.length == 1 && args[0].equals("--states")) states.forEach(System.out::println);
    }
}
