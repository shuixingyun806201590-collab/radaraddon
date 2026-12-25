package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.vehicle.tree.*;
import java.util.Arrays;
import java.util.Locale;

import static com.yourname.radaraddon.worldgen.continent.ArtisanTree.*;

/** Exercise the shipped V7 templates, leaf placement and normal-track impacts without Minecraft. */
public final class ArtisanChecks implements TreeWorld {
    private static final String[] NAMES = {
        "oak_a", "oak_b", "oak_c", "oak_d", "birch", "birch_bend", "cherry", "cherry_falls",
        "dark_oak", "dark_spire", "azalea", "bush", "spruce", "pine", "giant_spruce", "giant_pine",
        "acacia", "jungle", "emergent", "mangrove"
    };
    private static final int[][] FACES = {{1,0,0}, {-1,0,0}, {0,0,1}, {0,0,-1}, {0,1,0}, {0,-1,0}};
    private static final int[][] HITS = {{6,0}, {-6,0}, {0,6}, {0,-6}};
    private final ArtisanTree tree = new ArtisanTree();
    private final int[] queue = new int[tree.cells.length];
    private final boolean[] seen = new boolean[queue.length];
    private final boolean[] obstructed = new boolean[queue.length];
    private final byte[] reference = new byte[queue.length];
    private boolean buried;
    private String sample;
    private int scans, impacts, variants, clipped;
    private double minMargin = Double.POSITIVE_INFINITY;
    private String tightest;

    private static boolean inside(int x, int y, int z) {
        return x >= -14 && x <= 14 && z >= -14 && z <= 14 && y >= 0 && y <= 27;
    }

    @Override public boolean loaded(int x, int y, int z) { return true; }
    @Override public boolean blocked(int x, int y, int z) { return false; }
    @Override public boolean ground(int x, int y, int z) { return part(x, y, z) == TreePart.OTHER; }

    @Override public int part(int x, int y, int z) {
        if (y < 0) {
            // Extend only occupied foot cells. In particular, a 1 x 2 trunk stays 1 x 2.
            if (buried && y == -1 && inside(x, 0, z) && tree.cells[index(x, 0, z)] < 0) return TreePart.LOG;
            return TreePart.OTHER;
        }
        if (!inside(x, y, z)) return TreePart.NONE;
        int v = tree.cells[index(x, y, z)];
        if (tree.attached(index(x, y, z))) return TreePart.ATTACHED;
        return v < 0 ? TreePart.LOG : v >= 1 && v <= 6 ? TreePart.LEAF : TreePart.NONE;
    }

    @Override public int leafDistance(int x, int y, int z) {
        return part(x, y, z) == TreePart.LEAF ? tree.cells[index(x, y, z)] : 7;
    }

    private AssertionError error(String detail) {
        return new AssertionError(sample + " " + detail);
    }

    private static String at(int p) { return "(" + x(p) + "," + y(p) + "," + z(p) + ")"; }

    private void checkOrder() {
        if (tree.logs <= 0 || tree.size < tree.logs || tree.size > tree.order.length) throw error("invalid size");
        Arrays.fill(seen, false);
        for (int i = 0; i < tree.size; i++) {
            int p = tree.order[i];
            if (p < 0 || p >= tree.cells.length || !inside(x(p), y(p), z(p)) || index(x(p), y(p), z(p)) != p)
                throw error("out of bounds at order[" + i + "]=" + p);
            int v = tree.cells[p];
            if (seen[p] || (i < tree.logs ? v >= 0 : v < 1 || v > 6))
                throw error("duplicate or wrong part at " + at(p) + " value=" + v);
            seen[p] = true;
        }
        for (int p = 0; p < tree.cells.length; p++) {
            int v = tree.cells[p];
            if (!seen[p] && (v < 0 || v >= 1 && v <= 6)) throw error("cell outside order " + at(p));
        }
    }

    // Check face connectivity independently of TreeScan, which also accepts diagonal neighbours.
    private void checkWood() {
        Arrays.fill(seen, false);
        int root = index(0, 0, 0);
        if (tree.cells[root] >= 0) throw error("missing origin root");
        queue[0] = root;
        seen[root] = true;
        int tail = 1;
        for (int i = 0; i < tail; i++) {
            int p = queue[i];
            for (int[] d : FACES) {
                int x = x(p) + d[0], y = y(p) + d[1], z = z(p) + d[2];
                if (!inside(x, y, z)) continue;
                int n = index(x, y, z);
                if (tree.cells[n] < 0 && !seen[n]) {
                    seen[n] = true;
                    queue[tail++] = n;
                }
            }
        }
        if (tail != tree.logs) throw error("six-connected wood " + tail + "/" + tree.logs);
    }

    // Compute distances from the full set of logs over the original canopy minus the obstructions.
    // Newly unreachable or distance-seven leaves must disappear, including behind a blocked leaf.
    private void distances(boolean cut) {
        Arrays.fill(reference, (byte) 0);
        System.arraycopy(tree.order, 0, queue, 0, tree.logs);
        for (int i = 0; i < tree.logs; i++) reference[queue[i]] = -1;
        for (int i = tree.logs; i < tree.size; i++) {
            int p = tree.order[i];
            if (!cut || !obstructed[p]) reference[p] = 7;
        }
        int tail = tree.logs;
        for (int i = 0; i < tail; i++) {
            int p = queue[i], depth = Math.max(0, reference[p]);
            if (depth == 6) continue;
            for (int[] d : FACES) {
                int x = x(p) + d[0], y = y(p) + d[1], z = z(p) + d[2];
                if (!inside(x, y, z)) continue;
                int n = index(x, y, z);
                if (reference[n] == 7) {
                    reference[n] = (byte) (depth + 1);
                    queue[tail++] = n;
                }
            }
        }
    }

    private void checkDistances() {
        for (int p = 0; p < reference.length; p++) {
            int actual = tree.cells[p];
            actual = actual < 0 ? -1 : actual > 6 ? 0 : actual;
            int expected = reference[p] == 7 ? 0 : reference[p];
            if (actual != expected) throw error("cell " + at(p) + " expected=" + expected + " actual=" + actual);
        }
    }

    private int hangVines() {
        int count = 0;
        int[] offsets = {-SIDE, 1, SIDE, -1};
        for (int i = tree.hanging - 1; i >= 0; i--) {
            int p = tree.vines[i];
            if (!tree.canHang(p) || obstructed[p]) continue;
            int f = tree.support(p);
            if (!tree.leaf(p + offsets[f]) && (!tree.attached(p + SLICE) || tree.support(p + SLICE) != f))
                throw error("floating strand " + at(p));
            tree.attach(p);
            count++;
        }
        return count;
    }

    private void collide() {
        int vines = hangVines();
        int roots = 0, top = 0;
        double cx = 0, cz = 0;
        for (int i = 0; i < tree.size; i++) {
            int p = tree.order[i];
            top = Math.max(top, y(p));
            if (i < tree.logs && y(p) == 0) {
                roots++;
                cx += x(p) + .5;
                cz += z(p) + .5;
            }
        }
        for (int i = 0; i < tree.logs; i++) {
            int p = tree.order[i];
            if (y(p) != 0) continue;
            for (int layer = 0; layer <= 1; layer++) {
                buried = layer == 1;
                TreeShape s = TreeScan.scan(this, x(p), 0, z(p), TreeLimits.NORMAL);
                int logs = tree.logs + layer * roots, leaves = tree.size - tree.logs;
                if (!s.ok() || s.logs != logs || s.leaves != leaves || s.attached != vines || s.size() != logs + leaves + vines
                        || s.baseY != -layer || s.topY != top || s.cx != cx / roots || s.cz != cz / roots)
                    throw error("root=" + at(p) + " buried=" + buried + " scan=" + TreeShape.statusName(s.status)
                            + " logs=" + s.logs + "/" + logs + " leaves=" + s.leaves + "/" + leaves);
                scans++;
                for (int[] hit : HITS) {
                    int vx = hit[0], vz = hit[1];
                    double[] dir = TreeFell.direction(vx, vz, x(p) + .5, z(p) + .5, s.cx, s.cz);
                    if (dir == null) throw error("missing direction " + at(p));
                    // Match TreeFellService.fellAtNow. Off-centre contact delivers less than 6 m/s.
                    double u = Math.max(0, vx * dir[0] + vz * dir[1]);
                    TreeVerdict v = TreeFell.decide(s, 40_000, u, 60_000, TreeFell.GIRTH_MAX);
                    double min = TreeFell.minSpeed(s, 40_000, 60_000);
                    if (!v.fell()) throw error("root=" + at(p) + " buried=" + buried + " hit=" + Arrays.toString(hit)
                            + " logs=" + logs + " girth=" + s.girth + " projected=" + u + " min=" + min + " " + v.reason());
                    if (u - min < minMargin) {
                        minMargin = u - min;
                        tightest = sample + " root=" + at(p) + " buried=" + buried + " hit=" + Arrays.toString(hit);
                    }
                    impacts++;
                }
            }
        }
    }

    private void check(String name, int size, int transform) {
        Arrays.fill(obstructed, false);
        sample = name + " size=" + size + " transform=" + transform;
        tree.grow(name, size, transform);
        tree.connect(p -> true);
        checkOrder();
        checkWood();
        distances(false);
        checkDistances();
        collide();
        variants++;

        sample += " obstructed";
        Arrays.fill(obstructed, false);
        for (int i = tree.logs; i < tree.size; i += 5) obstructed[tree.order[i]] = true;
        distances(true);
        tree.grow(name, size, transform);
        tree.connect(p -> !obstructed[p]);
        checkOrder();
        checkDistances();
        hangVines();
        clipped++;
    }

    public static void main(String[] args) {
        java.util.Set<String> routed = new java.util.HashSet<>();
        for (ForestCrown.Form form : ForestCrown.Form.values()) {
            int sizes = 0;
            for (int roll = 0; roll < 100; roll++) {
                routed.add(choose(form, roll));
                sizes |= 1 << scale(form, roll);
            }
            if ((sizes & 6) != 6) throw new AssertionError("missing sizes " + form);
        }
        if (!routed.equals(java.util.Set.of(NAMES))) throw new AssertionError("unreachable design " + routed);
        ArtisanChecks checks = new ArtisanChecks();
        int failed = 0;
        for (String name : NAMES) for (int size = 0; size < 3; size++) {
            int badTransforms = 0;
            for (int t = 0; t < 8; t++) {
                try {
                    checks.check(name, size, t);
                } catch (AssertionError failure) {
                    if (++badTransforms == 1) System.err.println(failure);
                    failed++;
                }
            }
        }
        if (failed > 0) throw new AssertionError(failed + " Artisan variants failed, first error per template and size shown");
        System.out.printf(Locale.ROOT,
                "PASS Artisan V7: %d templates, %d variants, %d obstructed crowns, %d scans, "
                        + "%d projected hits at 40 t, 6 m/s, min margin %.3f m/s (%s)%n",
                NAMES.length, checks.variants, checks.clipped, checks.scans, checks.impacts, checks.minMargin, checks.tightest);
    }
}
