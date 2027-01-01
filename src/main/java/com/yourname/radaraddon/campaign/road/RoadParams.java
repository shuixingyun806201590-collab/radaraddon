package com.yourname.radaraddon.campaign.road;

/**
 * Planner and builder tuning (RD-1). Distances in blocks, grades as rise/run. Defaults are for the campaign zones
 * (nodes 2–8 km apart, T-72 class vehicles: GV-1 model table plans 26° slopes and 1-block steps, roads stay well under at 1:4).
 */
public final class RoadParams {
    /** A* grid cell (blocks). Coarse routing on generator noise; the centerline is refined to 1-block samples afterwards. */
    public int cell = 8;
    /** Use a 16-block lattice for 8-block A* scoring only. Profiles, water spans and construction stay exact. */
    public boolean cachedRouting;
    /** First free block over the sea, captured from the planning world before the worker starts. */
    public int routeSeaLevel = 63;
    /** Maximum road grade (rise/run); profile and router both honour it. 0.25 = 1:4 ≈ 14°. */
    public double maxGrade = 0.25;
    /** Earthwork the road may do per cell endpoint to meet the grade (blocks of cut or fill) before the move is impossible (cliff). */
    public int cutLimit = 6;
    /** Fill taller than this becomes a viaduct (bridge over dry ground) instead of an embankment. */
    public int fillLimit = 5;
    /** A one-block-deep stream is still a channel. Newly designed roads bridge it. */
    public int shallowFill = 0;
    /** Road heights are the first free block. Allow the pavement, soffit and two free blocks. */
    static final int LOW_DECK = 4;
    /** Longest bridge over water (blocks). A longer crossing is re-routed; if nothing else works the edge ends at both shores (ferry). */
    public int bridgeMaxSpan = 96;
    /**
     * RD-3 (user 10-30 "跨海大桥"): a crossing longer than bridgeMaxSpan that no detour avoids is still bridged up to this length
     * (piers to the sea floor); only longer water stays a ferry gap. 0 = RD-2 behaviour (every crossing over bridgeMaxSpan is a gap).
     */
    public int seaBridgeMaxSpan = OPEN;
    /** RD-13 (user 11-09 "彻底开放跨海桥"): no limit - any crossing no detour avoids is bridged, however long (was 800). */
    public static final int OPEN = 1_000_000;
    /**
     * RD-3 (user 10-30 reference: railway truss bridge): an elevated run at least trussMin long is a steel truss bridge (trussSpan
     * between 3-thick piers, truss panels on both sides, cross beams overhead); at most trussPerZone crossings longer than trussMin
     * per zone ("不能生成太多"), any more stay ferries.
     */
    public int trussMin = 300, trussSpan = 48, trussPerZone = OPEN;   // RD-13 (user 11-09 "彻底开放跨海桥"): as many as there are crossings (was 2)
    /** Half the paved width, in blocks (pavement = 2*halfWidth+1; shoulders add one each side). 2 → 5 paved + 2 shoulders = 7. */
    public int halfWidth = 2;
    /**
     * RD-3 (user 10-30: wide water must not block boats): water at least grandSpan long is crossed by a tall arch bridge whose deck
     * stands navClearance above the water (approaches climb at maxGrade); arches of grandArch samples between 3-thick piers.
     */
    public int grandSpan = 80, navClearance = 60, grandArch = 32;
    /**
     * RD-12 (user 11-09 "跨海桥还是经常生成在海平面上 把路堵住了"): where the ramps for navClearance do not fit (a town's way in near
     * the shore, a crossing whose ramps would make it longer than builtSpan), the channel is raised as high as they do fit, down to
     * navMin (each try three quarters of the last), before the water is crossed low.
     */
    public int navMin = 16;
    /** RD-3 round 12: a crossing gets the tall deck only when at least this share of it is water (open water, not a coast road). */
    public double openWater = 0.7;
    /** RD-3: dry pits up to pitWindow wide and deeper than pitDepth are bridged at rim level (tall arch viaduct) instead of descended. */
    public double pitWindow = 160;
    public int pitDepth = 12;
    /**
     * RD-3 (user 10-30 "埋得很深的路做成隧道"): a ground section with at least tunnelCover blocks of earth above its clearance is bored
     * as a lined tunnel with portals instead of an open cut; ridges up to tunnelWindow wide and tunnelMaxRise above the opened
     * profile are tunnelled under instead of climbed.
     */
    public int tunnelCover = 6, tunnelMaxRise = 48;
    /** RD-3 round 13: a gap of at most this many samples between two bores, with earth over the roof, is bored too. */
    public int tunnelGap = 24;
    /**
     * RD-3 round 13 (user: "the tunnel is too narrow, AI tanks cannot drive in, at least 8 wide"): clear half-width of a bore
     * (pavement, shoulders and verge: 2 * tunnelHalf + 1 = 9 wide, as wide as the road outside), lining one column further out.
     */
    public int tunnelHalf = 4;
    /** RD-3 (screenshots: overhangs over the cut): an open cut is dug to the ground surface up to this height above the road (was 2×cutLimit+clearance = 16, leaving earth hanging over the road); deeper ground is a tunnel. */
    public int openCutMax = 40;
    public double tunnelWindow = 256;
    /** RD-3: extra flat shoulder columns each side of a ground road (user: the hillside cut was too narrow). */
    public int verge = 1;
    /**
     * RD-3 (screenshot: "两侧高中间低的路面很窄"): where the bank stands higher, cutWiden more columns beyond the verge are cut flat at
     * road level, then batter columns step back 1:1 (no sheer wall at the shoulder).
     */
    public int cutWiden = 2, batter = 4;
    /**
     * RD-3 round 6 (screenshot: "只扩宽了一层…还是很窄"): the batter goes on past its 1:1 columns at 2:1 up to batterReach columns
     * (bank height batter + 2×(batterReach − batter) = 28) so a high bank is cut back to the hillside instead of left as a wall.
     */
    public int batterReach = 16;
    /**
     * RD-3 round 9 dressing (RoadDressing): pavement within townReach samples of a node is paved; beyond wildFrom its crown is
     * overgrown; lamp posts every lampSpacing samples within lampReach of a node or portalLamps of a tunnel portal; a rest stop about
     * every restEvery samples; a retaining wall retainHeight high at the foot of a cut deeper than retainDepth; one verge plant in
     * vergePlants columns of cut ground.
     */
    public int townReach = 120, wildFrom = 320, lampReach = 100, lampSpacing = 12, portalLamps = 40, restEvery = 1000, retainDepth = 10, retainHeight = 6, vergePlants = 4;
    /** RD-3: a bridge deck at most this high above the ground is carried on a solid abutment (fill down to the ground), not on piers. */
    public int abutment = 6;
    /** RD-3: trees (natural logs / leaves only) are felled this many columns beyond the verge, and from road level up to treeHeight. */
    public int treeReach = 3, treeHeight = 30;
    /** Free height kept above the pavement. */
    public int clearance = 4;
    /** Only pre-V9 builders use this spacing. V9 chooses by bridge type. */
    public int pierSpacing = 8;
    public boolean v9Bridges = true;
    /** Dips narrower than this (blocks along the road) are bridged at rim level; ridges narrower than it and lower than 2×cutLimit are cut through. */
    public double dipWindow = 48;
    /** Node access clearance outside the apron; branch contacts add a small deterministic offset. */
    public int ringOffset = 12;
    /** Last blocks of an edge next to a node are not built (the node's own pads sit there). */
    public int apron = 20;

    // ---- cost weights (per block of segment length) ----
    /** Cost of a block of new road on dry land (road reuse costs 1.0, so merging onto an existing road is preferred). */
    public double newRoadCost = 1.6;
    /** Deterministic per-cell noise added to the cost (× length) so a road across flat ground wanders a little instead of ruling a line. */
    public double wobble = 0.35;
    /** Extra cost at the grade limit, scaled by (grade/maxGrade)^2. */
    public double slopeWeight = 2.0;
    /** Cost per block of cut or fill height needed to keep the grade. */
    public double earthworkWeight = 3.0;
    /** Cost per block of causeway fill depth. */
    public double causewayWeight = 4.0;
    /** Cost per block of bridge length. */
    public double bridgeWeight = 7.0;
    /** Cost per block of viaduct (fill above fillLimit) length. */
    public double viaductWeight = 5.0;
    /** Redundant loops: a pair is added when its graph distance exceeds this many times its straight-line distance. */
    public double redundancyRatio = 1.7;
    /** Redundant edges at most this fraction of the vertex count. */
    public double redundancyShare = 0.5;
    /** A loop-closing edge whose route rides existing road for more than this share is dropped as already served. */
    public double servedShare = 0.6;
    /** Pairs longer than this are never routed directly. */
    public int maxEdgeLength = 9000;
    /** A* expansions before an edge is given up. */
    public int maxExpansions = 600_000;
    /**
     * Coarse-pass A* heuristic = straight distance × this. 1.0 is admissible, but new road costs ≥ newRoadCost per block, so
     * the search floods an ellipse round the pair. Weighted A* (route ≤ this × optimum) only picks the corridor; the fine pass
     * re-routes inside it. RD-2 sweep (16 full-size zones + the 1024² gates): coarse 3 / fine 2 keeps every quality gate;
     * fine 2.5–3 breaks the heading-kink gate.
     */
    public double heuristicWeight = 3.0;
    /** Heuristic weight inside the corridor (the coarse pass already chose the way; the fine pass only refines it). */
    public double fineHeuristicWeight = 2.0;
    /**
     * Both passes of a loop-closing pair: whether the loop is "served" by roads already planned (servedShare) needs the
     * near-optimal route, which a greedy search misses (it would build a parallel road and a second bridge, RD-1 reuse gate).
     * 1.6 = newRoadCost: exact on new ground, only optimistic-by-design where existing road (1.0/block) is reused.
     */
    public double loopHeuristicWeight = 1.6;
    /**
     * Generator columns a coarse search may fetch per coarse cell of straight distance (at least 3000). Running out while
     * looking for a way round with crossings ≤ bridgeMaxSpan means "no short crossing": the pair is routed as a ferry.
     */
    public int coarseProbesPerCell = 64;
    /** RD-3: a pair whose coarse search found no short crossing is searched once more with this many times the budget (a way round a bay) before it becomes a ferry. */
    public int coastDetourFactor = 3;
    /** Coarse-grid expansions cap (expansions over memoised cells are cheap; {@link #coarseProbesPerCell} is the real limit). */
    public int coarseMaxExpansions = 60_000;
    /** Corridor half-width in coarse cells; a miss retries once at the wide half-width, never the whole zone. */
    public int corridor = 2, corridorWide = 6;
    /** Generator columns one edge may use before it is given up as unroutable (≈ 100 s at 2.5 ms per column). */
    public int maxEdgeProbes = 40_000;
    /** Re-routes allowed when a water crossing exceeds bridgeMaxSpan. */
    public int rerouteTries = 3;
    /** Douglas–Peucker tolerance (blocks) before spline smoothing. */
    public double simplifyTolerance = 6.0;

    /** Test-only mutation switch (0 = production). Each constant re-creates one old/wrong behaviour so a check can prove it fails. */
    public int mutation;
    public static final int MUT_NONE = 0, MUT_NO_GRADE = 1, MUT_NO_BRIDGE_LIMIT = 2, MUT_NO_REDUNDANCY = 3, MUT_NO_BLOCKED = 4,
            MUT_NO_SMOOTH = 5, MUT_NO_REUSE = 6, MUT_NO_INCREMENTAL = 7, MUT_NO_APRON = 8,
            // RD-2 root causes of the in-game stall (each re-creates the RD-1 behaviour):
            /** floor and surface fetched as two generator columns (two getBaseHeight calls) instead of one. */
            MUT_SPLIT_COLUMN = 9,
            /** the coarse router prices 32-block cells as if they were 8 blocks (grades ×4: false cliffs, coarse misses). */
            MUT_COARSE_AS_FINE = 10,
            /** a corridor miss or the last bridge re-route searches the whole zone on the fine grid. */
            MUT_FULL_GRID = 11,
            /** admissible heuristic (×1.0) against ≥1.6 per block: the search floods an ellipse. */
            MUT_ADMISSIBLE_H = 12,
            // RD-3 in-game fixes (each re-creates the RD-2 behaviour):
            /** a separated pair keeps its ferry gaps (no sea bridge). */
            MUT_NO_SEA_BRIDGE = 13,
            /** only the clearance band over the pavement is cleared: trees beside and canopy over the road stay. */
            MUT_NO_TREE = 14,
            /** a cut leaves the plants that stood on the removed ground floating (tall grass over the cut). */
            MUT_FLOATING_PLANTS = 15,
            /** no verge and no batter: the shoulder meets a sheer bank. */
            MUT_NARROW = 16,
            /** wide water is crossed at the old deck height (water + 2): a boat cannot pass under. */
            MUT_LOW_DECK = 17,
            /** no tunnels: a deep cut is an open trench (overhang left above its cap), ridges are climbed. */
            MUT_NO_TUNNEL = 18,
            /** no truss: a 300–800 block crossing is a row of stone arches and the per-zone limit is off. */
            MUT_NO_TRUSS = 19,
            /** open cuts capped at 2×cutLimit+clearance again (earth left hanging over the road) and no half-slab at steps. */
            MUT_OVERHANG = 20,
            /** no ring roads: every edge stops at its node's apron and the roads round a node never meet. */
            MUT_NO_RING = 21,
            /** RD-3 round 6: the batter stops after its 1:1 columns (a wall stands behind it) and soft columns missed by the rounded
             *  cross-sections on a diagonal are left standing (pillars in the cut). */
            MUT_SHORT_BATTER = 22,
            /** RD-3 round 9: no dressing (one pavement material, bare cut ground, no lamps, signs, lights, rest stops, walls, checkpoints). */
            MUT_PLAIN = 23,
            /** RD-3 round 10: dressing ignores the other roads (a lamp post of one road on the lane of a branch that joins it). */
            MUT_DRESS_ON_ROADS = 24,
            /** Old constant-radius arcs instead of terrain-routed access branches. */
            MUT_REGULAR_LINKS = 25,
            /** Late roads ignore the installed battery envelope and end at the old fixed apron. */
            MUT_NO_BATTERY_APRON = 26,
            /** RD-3 round 11: tunnel cover is read (and cached) in chunks that are not loaded (build height = deep cover). */
            MUT_TRUST_UNLOADED = 27,
            /** RD-3 round 12: every wide water run is tall, also along a coast and where the ramps run into the node. */
            MUT_TALL_ANYWHERE = 28,
            /** RD-3 round 13: short gaps in the cover split a tunnel into pieces, each with its own portals. */
            MUT_TUNNEL_GAPS = 29,
            /** RD-3 round 13: a bore only pavement and shoulders wide (7), arch down to 4 at its sides, as before. */
            MUT_NARROW_TUNNEL = 30,
            /** RD-3 round 13: a water channel shorter than grandSpan is crossed low (round 12), not kept navClearance up. */
            MUT_SHORT_CHANNEL_LOW = 31,
            /** RD-3 round 13b: no narrows search: a pair with no crossing of at most bridgeMaxSpan goes straight to the ferry search. */
            MUT_NO_NARROWS = 32,
            /** RD-3 round 13b: a tall crossing stays tall even when its ramps make the elevated run longer than builtSpan. */
            MUT_TALL_OVERLONG = 33,
            /** RD-4: every section passes verification (edges are built without a virtual run, as before). */
            MUT_BUILD_UNVERIFIED = 34,
            /** RD-4: a re-plan retires started edges too (a built road changes, as before). */
            MUT_RETIRE_STARTED = 35,
            // RD-5 in-game fixes (each re-creates the old behaviour):
            /** a kept ferry pair is routed again on every re-plan (a second ferry and its land stretches beside the first). */
            MUT_FERRY_REROUTE = 36,
            /** a bridge's rails, posts and truss panels stand on another road's pavement where two roads share a deck. */
            MUT_RAIL_ON_ROAD = 37,
            // RD-7 (user 11-03 screenshot: step slabs under flowers, stray slabs on the grass, none where a bridge meets the road); 38 is
            // left to RD-6's MUT_SHORT_SEA (fix/rd6-roads-reach) so the two branches merge without renumbering
            /** every section lays its whole footprint over its neighbours' (the later one wins: a clear, topsoil or a verge flower over
             *  a step slab, one sample's pavement over another's) and a road's batter, topsoil and verge plants land on another road. */
            MUT_SECTION_OVERLAP = 39,
            /** step slabs by the old per-sample rule: samples i±1 only, ground pavement only (strays at the ends of the row, none on a
             *  diagonal step, a bridge ramp or where a deck meets the road). */
            MUT_SAMPLE_STEPS = 40,
            /** RD-8 (user 11-03 "把路口两条路高度不同的台阶也做了"): RD-7's junctions again: both roads lay a column their hard widths
             *  share (the later one wins, at its own height) and no step slab where either column lies on another road's hard width. */
            MUT_NO_JUNCTION_MERGE = 41,
            /** RD-9 (user 11-03 "把已建好的路接缝补半砖也做了"): a road built before the other road at its junction is never laid again
             *  there (no seam pass when the other road's section is built, no one-time pass over an existing world). */
            MUT_NO_SEAM_REPAIR = 42,
            /** CITY-31 (user 11-05 "开始做自动刷出了"): a town's own way in is a vertex like any other: its apron left unbuilt, a gap
             *  between the road's end and the town's main street. */
            MUT_NO_TOWN_GATE = 43,
            /** RD-10 (user 11-05 "首都的技术和思想得运用在路和铁路上 比如说主动修改地形"): a road on fill walled sheer at its shoulder as
             *  before, no bank. */
            MUT_FILL_WALLS = 44,
            /** RD-10: the retaining wall at the foot of a deep cut one short of the step behind it, no railing on it. */
            MUT_BARE_RETAIN = 45,
            /** RD-10 (GV-20 bench: the strait truss joins its east viaduct on a 45° bend, two deck columns on the outer side never laid,
             *  the hull of either AI vehicle cannot cross): the deck's curve-gap pass once, as before (one column out from a laid one). */
            MUT_DECK_ONE_PASS = 46,
            /** RD-12: the channel navClearance up or none (a crossing whose ramps do not fit lies on the water, as before). */
            MUT_NAV_FULL_ONLY = 47,
            /** RD-12 (user 11-09 "少部分桥没能生成"): on a ferry edge every wide water span is left a gap, as before, not only the crossing too long to build. */
            MUT_FERRY_GAPS_ALL = 48,
            /** RD-12 (user 11-09 "和城市衔接的路会上下断开"): a road reaching a town's own way in is not held to the level its main street begins at. */
            MUT_NO_GATE_PIN = 49,
            /** RD-13 (user 11-09 "跨海桥是直线和斜线 不要弯弯扭扭的"): a bridge follows the route's cells over the water as before (no straight stretches). */
            MUT_WINDING_BRIDGES = 50,
            /** RD-13 (user 11-09 "彻底开放跨海桥"): sea bridges limited again (800 blocks at most, 2 truss crossings a zone; longer water a ferry). */
            MUT_SEA_LIMITS = 51,
            /** RD-13: the centerline takes a sample's profile from the spline parameter, as before (a long straight bridge's ramps came early). */
            MUT_SPLINE_PROFILE = 52,
            /** User 11-12 real-ground bench: a road over a drop of 2 that no bank reaches (water first) is not walled, as before (only 3). */
            MUT_SHORE_FACE = 53,
            /** User 11-12 real-ground bench: a bank's edge as before: no railing where it stops over ground falling away, no wall where it fills nothing. */
            MUT_SHORT_BANK = 54,
            /** User 11-12 real-ground bench: a column tied between two samples keeps the first even where it is soft ground for it (a hole in a viaduct's deck at a bend). */
            MUT_SOFT_TIE = 55;


    /** Batter columns beyond the flat cutWiden shelf (RD-3 round 6). */
    public int batterCols() {
        return mut(MUT_SHORT_BATTER) ? batter : Math.max(batter, batterReach);
    }

    /** Bank height above the road at batter column k (1-based): 1:1 for the first batter columns, then 2:1. */
    public int bankRise(int k) {
        return k <= batter ? k : batter + 2 * (k - batter);
    }

    /** Longest water crossing that is built as a bridge (sea bridge when beyond bridgeMaxSpan). */
    public int builtSpan() {
        if (mut(MUT_SEA_LIMITS)) return Math.max(bridgeMaxSpan, Math.min(seaBridgeMaxSpan, 800));
        return mut(MUT_NO_SEA_BRIDGE) ? bridgeMaxSpan : Math.max(bridgeMaxSpan, seaBridgeMaxSpan);
    }

    /** Shoulder columns of a ground road beyond the pavement (1 + verge). */
    /** Clear half-width of a tunnel bore (round 13: tunnelHalf; the mutation restores pavement + shoulders). */
    public int boreHalf() {
        return mut(MUT_NARROW_TUNNEL) ? halfWidth + 1 : tunnelHalf;
    }

    public int shoulders() {
        return mut(MUT_NARROW) ? 1 : 1 + verge;
    }

    public boolean mut(int m) {
        return mutation == m;
    }

    public int stepBlocks() {
        return (int) Math.ceil(1.0 / maxGrade);
    }

    /** Long mainland trunks: prefer forward progress. Leave loops, terrain costs and span checks alone. */
    public void continental() {
        heuristicWeight = 5.0;
        fineHeuristicWeight = 4.0;
    }

    public RoadParams copy() {
        RoadParams p = new RoadParams();
        p.v9Bridges = v9Bridges;
        p.cachedRouting = cachedRouting;
        p.routeSeaLevel = routeSeaLevel;
        p.cell = cell; p.maxGrade = maxGrade; p.cutLimit = cutLimit; p.fillLimit = fillLimit; p.shallowFill = shallowFill;
        p.bridgeMaxSpan = bridgeMaxSpan; p.seaBridgeMaxSpan = seaBridgeMaxSpan; p.trussMin = trussMin; p.trussSpan = trussSpan; p.trussPerZone = trussPerZone; p.grandSpan = grandSpan; p.openWater = openWater; p.navClearance = navClearance; p.navMin = navMin; p.grandArch = grandArch; p.pitWindow = pitWindow; p.pitDepth = pitDepth; p.tunnelCover = tunnelCover; p.tunnelGap = tunnelGap; p.tunnelHalf = tunnelHalf; p.openCutMax = openCutMax; p.tunnelMaxRise = tunnelMaxRise; p.tunnelWindow = tunnelWindow; p.verge = verge; p.cutWiden = cutWiden; p.batter = batter; p.batterReach = batterReach; p.townReach = townReach; p.wildFrom = wildFrom; p.lampReach = lampReach; p.lampSpacing = lampSpacing; p.portalLamps = portalLamps; p.restEvery = restEvery; p.retainDepth = retainDepth; p.retainHeight = retainHeight; p.vergePlants = vergePlants; p.abutment = abutment; p.treeReach = treeReach; p.treeHeight = treeHeight; p.halfWidth = halfWidth; p.clearance = clearance; p.pierSpacing = pierSpacing; p.apron = apron; p.ringOffset = ringOffset; p.dipWindow = dipWindow;
        p.newRoadCost = newRoadCost; p.wobble = wobble; p.slopeWeight = slopeWeight; p.earthworkWeight = earthworkWeight; p.causewayWeight = causewayWeight;
        p.bridgeWeight = bridgeWeight; p.viaductWeight = viaductWeight; p.redundancyRatio = redundancyRatio; p.redundancyShare = redundancyShare; p.servedShare = servedShare;
        p.maxEdgeLength = maxEdgeLength; p.maxExpansions = maxExpansions; p.rerouteTries = rerouteTries; p.simplifyTolerance = simplifyTolerance;
        p.heuristicWeight = heuristicWeight; p.fineHeuristicWeight = fineHeuristicWeight; p.loopHeuristicWeight = loopHeuristicWeight; p.coarseProbesPerCell = coarseProbesPerCell; p.coastDetourFactor = coastDetourFactor; p.coarseMaxExpansions = coarseMaxExpansions; p.corridor = corridor; p.corridorWide = corridorWide; p.maxEdgeProbes = maxEdgeProbes;
        p.mutation = mutation;
        return p;
    }
}
