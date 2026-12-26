package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CITY-1 result: the blocks to write (block state strings in a palette, "minecraft:air" clears), the street and plaza cells with
 * their paved level, and the houses with their doors. Insertion order is deterministic (same terrain, centre and seed → same plan).
 */
public final class CityPlan {
    public static final String AIR = "minecraft:air";
    /** Exact former tram placements, kept apart from decorative chains for built-town cleanup. */
    public final List<CityTramLink> legacyTramLinks = new ArrayList<>();

    void formerTramLink(int x, int y, int z, boolean alongX) {
        CityTramLink link = new CityTramLink(x, y, z, alongX);
        legacyTramLinks.add(link);
        set(x, y, z, link.state());
    }

    void retireTramLinks() {
        // Another pass may have overwritten a wire with a lamp or a building.
        legacyTramLinks.removeIf(link -> {
            if (!link.state().equals(get(link.x(), link.y(), link.z()))) return true;
            blocks.replaceInPlace(pack(link.x(), link.y(), link.z()), index.get(AIR));
            return false;
        });
    }

    public final int cx, cz, radius;
    public final List<String> palette = new ArrayList<>();
    private final Map<String, Integer> index = new HashMap<>();
    /** packed (x, y, z) → palette index; a later write replaces an earlier one. */
    public CityRegion region;
    public String emblem = "";
    public int markerX, markerY, markerZ;
    public final Map<Long, String[]> signs = new HashMap<>();
    private final CityWrites blocks = new CityWrites();

    /** Street / plaza cell → paved level; and its kind: 0 carriageway, 1 pavement, 2 plaza. */
    public final LinkedHashMap<Long, Integer> street = new LinkedHashMap<>();
    final CityColumns.IntMap kinds = new CityColumns.IntMap();
    public final Map<Long, Integer> streetKind = kinds;
    public final List<Street> streets = new ArrayList<>();
    public final List<House> houses = new ArrayList<>();
    /** CITY-4: cells under houses (a terraced neighbour's roof overhang stops at them) and cells of harbour works over water. */
    final CityColumns.SetView lotsCells = new CityColumns.SetView();
    public final java.util.Set<Long> lots = lotsCells, harbour = new java.util.HashSet<>();
    /** CITY-8 waterfronts: quay cells (paved apron between the quay street and the water), bridge deck cells over the water. */
    final CityColumns.SetView quayCells = new CityColumns.SetView();
    public final java.util.Set<Long> quay = quayCells, bridge = new java.util.HashSet<>();
    public int barges, lighthouses;
    /** CITY-8: a haven dug into the town (open water in the plan). */
    public final java.util.Set<Long> haven = new java.util.HashSet<>();
    /** CITY-8: puddles and small ponds inside the town (real terrain is full of them) that the city builds over as land. */
    public final java.util.Set<Long> ponds = new java.util.HashSet<>();
    /** CITY-5 naval base: dry dock basin cells, slipway deck cells, breakwater cells; the dock floor and quay level (MIN_VALUE: no base). */
    public final java.util.Set<Long> dock = new java.util.LinkedHashSet<>(), slipway = new java.util.LinkedHashSet<>(), breakwater = new java.util.LinkedHashSet<>();
    public int dockFloor = Integer.MIN_VALUE, navalLevel = Integer.MIN_VALUE;
    /** CITY-20 (user 11-04 "希望港口能更大一点"): the commercial pier's deck (stem and T-head), the naval base's own pier, its
     *  mooring quays out in the roads. */
    public final java.util.Set<Long> pier = new java.util.HashSet<>(), navalPier = new java.util.HashSet<>(), moorings = new java.util.HashSet<>();
    public final List<String> log = new ArrayList<>();

    public CityPlan(int cx, int cz, int radius) {
        this.cx = cx;
        this.cz = cz;
        this.radius = radius;
    }

    /** A street centreline sampled every block: x, z, unit direction, paved level; kind 0 main, 1 side. */
    /** CITY-9: the town's character (its main and second palette, its favourite gable), for the checks and the log. */
    public String character = "";
    /** CITY-30: the town's style by its ground (CityIdentity.STYLES: plain, hill, coast, river). */
    public String style = "";
    /** CITY-11: the town's name, kind (CityIdentity.TYPES) and province (CityIdentity.PROVINCES). */
    public String name = "", kind = "", province = "";
    /** CITY-14: a town on the sea (its harbour and lighthouse besides its kind's works). */
    public boolean seaPort;
    /** CITY-12: the town's landmark designs and tree kinds, for the checks and the log. */
    public String skyline = "";
    /** CITY-11 round 2: a fortress town's fort ruin: its star's columns; its ground with the open ground round it (not the
     *  town's); its middle, level and the length of its footpath to a street. */
    public final java.util.Set<Long> fort = new java.util.HashSet<>(), fortZone = new java.util.HashSet<>();
    public int fortX, fortZ, fortFloor, fortPath;
    /** Each column's level under the fort and its ditch (it follows the hill). */
    public final java.util.Map<Long, Integer> fortLevel = new java.util.HashMap<>();
    /** CITY-17: the town's railway station (its track's outer end is where the railway goes on), null when none fitted. */
    public CityStation station;
    /** CITY-21 (user 11-04 "还需要你做个机场 类似于二战的柏林首都机场"): the capital's airport (null: none) and its runway's cells. */
    public CityAirport airport;
    public final java.util.Set<Long> runway = new java.util.HashSet<>();
    /** CITY-22: one block of each airport facility as the airport wrote it (the checks find each still standing). */
    public final java.util.List<CityAirport.Mark> airportMarks = new java.util.ArrayList<>();
    /** CITY-21 §11: the banks round the airport's field (CityEarthworks: cell -> {top, kind, natural ground, water}), for the checks. */
    public final java.util.Map<Long, int[]> airportBanks = new java.util.LinkedHashMap<>();
    /** CITY-24 (user 11-05 "首都带一个中央广场 一个地标 类似于巴黎一样 或者柏林"): the capital's round square (radius 0: none), its middle
     *  and level; its landmark ("arc", "gate"; "" none) and the cells it stands on; the avenues out of the square. */
    public int squareRadius, squareX, squareZ, squareLevel, avenues;
    public String landmark = "";
    public final java.util.Set<Long> monument = new java.util.HashSet<>();
    /** CITY-34: the columns the town builds on (every column its plan writes before the grade's and the fields'; v40). */
    final CityColumns.SetView footprintCells = new CityColumns.SetView();
    public final java.util.Set<Long> footprint = footprintCells;
    /** CITY-34: the fringe's fields, pastures, orchards, allotments, glasshouses and farmsteads (CityFarms). */
    final CityColumns.SetView farmCells = new CityColumns.SetView();
    public final java.util.Set<Long> farm = farmCells;
    /**
     * CITY-36: the columns of the land round the town its nature layer plants (CityNature: trees, shrubs, reeds, pads, boulders, dry
     * plants; v42). The game writes them softly: only into air, plants and loose ground, and fells nothing there (the land's own
     * trees stand), so a wood the town was sited by keeps its trees and the layer fills only the open ground.
     */
    final CityColumns.SetView natureCells = new CityColumns.SetView();
    public final java.util.Set<Long> nature = natureCells;
    /** Transient capability for newly planned banks. Never reinterpret a pre-v56 soft placement. */
    public boolean layeredNature;
    /** CITY-36: what the nature layer laid by kind (CityNature.KINDS); null where it laid nothing (before v42). */
    public int[] natureCount;
    /** CITY-37: the town's building sites (CitySites): lots where a house is going up, at its stage. */
    public final List<CitySites.Site> sites = new ArrayList<>();
    /** CITY-37: the lots the planner found that could take a site (before the cap). */
    public int siteLots;
    /** CITY-39: the gap streets the planner laid into ground far from every other street (v45). */
    public int gapStreets;
    /** CITY-41: the buildings in the blocks' yards (workshops, stables, storehouses; v47). */
    public final List<CityYards.Yard> yards = new ArrayList<>();
    /** CITY-41: the yard paths' cells (paved as front paths; a way on foot, not a street: CITY-39's reach is from the streets). */
    public final java.util.Set<Long> yardPaths = new java.util.HashSet<>();
    /** CITY-36: the turf of the town's earthworks (cut, fill, slopes; packed positions), in the land's own (v42: sand in a desert). */
    public final java.util.Set<Long> earthTurf = new java.util.HashSet<>();
    /** CITY-25: the anti-aircraft positions {kind (CityFlak: 0 heavy, 1 light), x, z, level, the top of the gun} (PL-016 S4a: every town). */
    public final List<int[]> flak = new ArrayList<>();
    /**
     * PL-016 S4a: the guns' muzzles {x, y, z, kind (0 a heavy gun, 1 an autocannon), site (its position's index in {@link #flak})}: the
     * air block over each barrel's top, where the campaign's shells are made (the guns are never assembled). A gun's id is its index.
     */
    public final List<int[]> guns = new ArrayList<>();
    /** CITY-26: the ground the town was planned on (graded first; null: as it lies), for the checks. */
    public CityGrading.Surface graded;
    /** CITY-26: the shore columns walled with a parapet (CityShores), for the checks. */
    public final java.util.Set<Long> embankment = new java.util.HashSet<>();
    /** CITY-26: the naval base's ground on land (its dock, walls, slipway, aprons), for the checks. */
    public final java.util.Set<Long> naval = new java.util.HashSet<>();
    /** CITY-27: the great port's water (a bay's or an estuary's, CityBays) and its kind ("" none, "bay", "estuary"), for the checks. */
    public final java.util.Set<Long> portWater = new java.util.HashSet<>();
    public String portKind = "";
    /** CITY-27: its quay (the strip along the shore), its piers' decks, its moles and breakwater, every freighter's hull columns. */
    public final java.util.Set<Long> portQuay = new java.util.HashSet<>(), portPiers = new java.util.HashSet<>(), moles = new java.util.HashSet<>();
    public final List<java.util.Set<Long>> ships = new ArrayList<>();
    /** CITY-27: its portal cranes, harbour lights, piers, warehouses (the port street's harbour buildings). */
    public int cranes, portLights, piers, moleHeads;
    /** CITY-29: the two-level quay: the lower quay along the water (sea + 2), the upper quay at the port street's level, the upper
     *  cells at the top of the wall between them, the stairs' steps (walked) and their side walls. */
    public final java.util.Set<Long> lowerQuay = new java.util.HashSet<>(), upperQuay = new java.util.HashSet<>(), quayWall = new java.util.HashSet<>(),
            quayStairs = new java.util.HashSet<>(), stairWalls = new java.util.HashSet<>();
    public int stairs;
    /** CITY-29: the marina's pontoons (walked, at the water) and its boats' hulls; its fingers. */
    public final java.util.Set<Long> marina = new java.util.HashSet<>();
    public final List<java.util.Set<Long>> boats = new ArrayList<>();
    public int fingers;
    /** CITY-27: the port streets (along the shore behind the quay): laid for the port, and the town's that the quay meets. */
    public final List<Street> portStreets = new ArrayList<>(), portFronts = new ArrayList<>();
    /** CITY-28: the port's freight line off the station's track: its Create curves (RailBuild.curves: ax, ay, az, bx, by, bz, s1xyz,
     *  s2xyz, a1x, a1z, a2x, a2z, kind; the junction's first), its track blocks {x, y, z, heading, turn}, the columns it took. */
    public final List<double[]> railCurves = new ArrayList<>();
    public final List<int[]> railTrack = new ArrayList<>();
    public final java.util.Set<Long> rail = new java.util.HashSet<>();
    /** CITY-35: the freight line's own earthworks beside its formation (its cuts and banks; a bank along the water is its own shore). */
    public final java.util.Set<Long> railWorks = new java.util.HashSet<>();
    /** CITY-28: the blocks the game binds to a track: {x, y, z, track dx, dy, dz (from the block), TargetDirection 0/1, kind 0 a
     *  train station, 1 a buffer stop}; the goods station's name ("" none); its siding {x, z, heading, length, track y}, its level
     *  crossings, its length. */
    public final List<int[]> railBinds = new ArrayList<>();
    public String freightName = "";
    public int[] siding;
    public int railCrossings, railOverbridges;
    public double railLength;

    /** CITY-24: the square and its landmark in the player's words ("" when there is none), for the chat when the capital is planned. */
    public String squareWords() {
        if (squareRadius == 0) return "";
        int dx = squareX - cx, dz = squareZ - cz, d = (int) Math.round(Math.hypot(dx, dz));
        String where = d <= 8 ? "城中心" : "中心以" + (Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? "东" : "西") : (dz > 0 ? "南" : "北")) + " " + d + " 格";
        String what = landmark.equals("arc") ? "，正中是凯旋门（巴黎式）" : landmark.equals("gate") ? "，正中是勃兰登堡门（柏林式）" : "";
        long heavy = flak.stream().filter(f -> f[0] == 0).count(), light = flak.size() - heavy;
        return "，" + where + "是直径 " + (2 * squareRadius + 1) + " 格的圆形广场" + what + (avenues > 0 ? "，" + avenues + " 条大道从广场伸出" : "")
                + (flak.isEmpty() ? "" : "，街边有 " + heavy + " 座重型、" + light + " 座轻型高射炮阵地");
    }

    /** CITY-30: the town's style in the player's words ("" for a plain town's, its province's own). */
    public String styleWords() {
        if (region != null) return "（" + region.description() + (emblem.isEmpty() ? "" : " · " + emblem) + "）";
        int i = java.util.Arrays.asList(CityIdentity.STYLES).indexOf(style);
        return i <= 0 ? "" : "（" + CityIdentity.STYLES_ZH[i] + "）";
    }

    /** CITY-27/28/29: the great port (its two-level quay, its marina) and its freight line in the player's words ("" when there is none), for the chat. */
    public String portWords() {
        if (portKind.isEmpty() || portQuay.isEmpty()) return "";
        return "，" + (portKind.equals("bay") ? "海湾" : "河口") + "大港（" + piers + " 条突堤、" + cranes + " 台门吊"
                + (upperQuay.isEmpty() ? "" : "、上下两层码头（" + stairs + " 道石阶）") + (marina.isEmpty() ? "" : "、游艇码头（" + boats.size() + " 条船）") + "）"
                + (siding == null ? "" : "，货运支线从车站接出 " + Math.round(railLength) + " 格到" + freightName);
    }

    public static final class Street {
        public final int kind;
        public final double[] x, z, dx, dz;
        public final int[] level;

        Street(int kind, double[] x, double[] z, double[] dx, double[] dz, int[] level) {
            this.kind = kind; this.x = x; this.z = z; this.dx = dx; this.dz = dz; this.level = level;
        }

        public int n() {
            return x.length;
        }
    }

    /** A house: footprint {x0, z0, x1, z1}, floor y, front facing (0 N, 1 E, 2 S, 3 W), door block and the street cell outside it. */
    public static final class House {
        public final String type;
        public final int[] rect;
        public final int floor, facing, doorX, doorY, doorZ, outX, outZ, height;

        /** CITY-8: the columns of a house turned to its street (CityAngled; its rect is only their bounds), null for a compass lot. */
        public final java.util.Set<Long> cells;

        House(String type, int[] rect, int floor, int facing, int doorX, int doorY, int doorZ, int outX, int outZ, int height) {
            this(type, rect, floor, facing, doorX, doorY, doorZ, outX, outZ, height, null);
        }

        House(String type, int[] rect, int floor, int facing, int doorX, int doorY, int doorZ, int outX, int outZ, int height, java.util.Set<Long> cells) {
            this.type = type; this.rect = rect; this.floor = floor; this.facing = facing; this.doorX = doorX; this.doorY = doorY; this.doorZ = doorZ;
            this.outX = outX; this.outZ = outZ; this.height = height; this.cells = cells;
        }
    }

    void set(int x, int y, int z, String id) {
        Integer i = index.get(id);
        if (i == null) { i = palette.size(); palette.add(id); index.put(id, i); }
        long k = pack(x, y, z);
        blocks.put(k, i);
    }

    /** Block state string at (x, y, z), or null when the plan leaves it alone. */
    public String get(int x, int y, int z) {
        int i = blocks.get(pack(x, y, z));
        return i < 0 ? null : palette.get(i);
    }

    static final ThreadLocal<Runnable> WORKER = new ThreadLocal<>();

    public static void checkpoint() {
        Runnable checkpoint = WORKER.get();
        if (checkpoint != null) checkpoint.run();
    }

    /** The planner executor alone opts in. No waits on server or world generation threads. */
    public static void runWorker(Runnable work, Runnable checkpoint) {
        WORKER.set(checkpoint);
        try { work.run(); }
        finally { WORKER.remove(); }
    }

    // Insert distinct columns in exactly their first write order. Outside the
    // grade square (e.g. an airport approach) keep the unbounded original path.
    java.util.function.LongPredicate collectFootprint(int x0, int z0, int n) {
        java.util.BitSet seen = new java.util.BitSet(n * n);
        forEach((x, y, z, id) -> {
            int i = x - x0, j = z - z0;
            if (i >= 0 && j >= 0 && i < n && j < n) {
                if (seen.get(i * n + j)) return;
                seen.set(i * n + j);
            }
            footprintCells.add(cell(x, z));
        });
        // The immediately following grading pass walks this same square.
        // Keep the public set and its iteration order for all later users.
        return cell -> {
            int i = cellX(cell) - x0, j = cellZ(cell) - z0;
            return i >= 0 && j >= 0 && i < n && j < n ? seen.get(i * n + j) : footprintCells.contains(cell);
        };
    }

    // No boxed Long per block. Only distance is consumed, never BFS tie order.
    int[] columnDistances(java.util.Set<Long> reserved, int x0, int z0, int n,
                          int[][] steps, int limit, int outside) {
        int[] dist = new int[n * n];
        java.util.Arrays.fill(dist, outside);
        forEach((x, y, z, id) -> {
            int i = x - x0, j = z - z0;
            if (i >= 0 && j >= 0 && i < n && j < n) dist[i * n + j] = 0;
        });
        for (long c : reserved) {
            int i = cellX(c) - x0, j = cellZ(c) - z0;
            if (i >= 0 && j >= 0 && i < n && j < n) dist[i * n + j] = 0;
        }
        int[] queue = new int[dist.length];
        int tail = 0;
        for (int i = 0; i < dist.length; i++) if (dist[i] == 0) queue[tail++] = i;
        Runnable checkpoint = WORKER.get();
        for (int head = 0; head < tail; head++) {
            if ((head & 16383) == 0 && checkpoint != null) checkpoint.run();
            int k = queue[head], i = k / n, j = k % n;
            if (dist[k] >= limit) continue;
            for (int[] d : steps) {
                int a = i + d[0], b = j + d[1];
                if (a < 0 || b < 0 || a >= n || b >= n || dist[a * n + b] != outside) continue;
                dist[a * n + b] = dist[k] + 1;
                queue[tail++] = a * n + b;
            }
        }
        return dist;
    }

    public void copyIndex(int[] xs, int[] ys, int[] zs, int[] ids) {
        blocks.copyIndex(xs, ys, zs, ids);
    }

    public int size() {
        return blocks.size();
    }

    /** Visits every block in write order: (x, y, z, block state string). */
    public void forEach(BlockVisitor v) {
        blocks.visit(v, palette);
    }

    public interface BlockVisitor {
        void visit(int x, int y, int z, String id);
    }

    public boolean natureAt(int x, int z) { return natureCells.contains(cell(x, z)); }
    public boolean farmAt(int x, int z) { return farmCells.contains(cell(x, z)); }

    public Integer streetLevel(int x, int z) {
        return street.get(cell(x, z));
    }

    public static long cell(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    public static int cellX(long c) {
        return (int) (c >> 32);
    }

    public static int cellZ(long c) {
        return (int) c;
    }

    public static long pack(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | (y & 0xFFFL);
    }

    public static int unpackX(long k) {
        return (int) (k >> 38);
    }

    public static int unpackZ(long k) {
        return (int) (k << 26 >> 38);
    }

    public static int unpackY(long k) {
        return (int) (k << 52 >> 52);
    }
}
