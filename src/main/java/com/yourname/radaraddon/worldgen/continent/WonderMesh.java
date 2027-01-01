package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;

/** Immutable view of the captured guide. No level, block registry, chunk or neighbour requests. */
public final class WonderMesh {
    private final ContinentGuide guide;
    private final ZoneDistanceTable table;
    private final WonderLayout layout;
    private static final ThreadLocal<Column> LOCAL = ThreadLocal.withInitial(Column::new);

    public WonderMesh(ContinentGuide guide, ZoneDistanceTable table) {
        this.guide = guide;
        this.table = table;
        this.layout = WonderLayout.forGuide(guide);
    }

    public boolean intersects(int x0, int z0, int x1, int z1) {
        return layout.intersects(x0, z0, x1, z1);
    }

    public int family(int x, int z) {
        if (!guide.v9()) return -1;
        WonderSite s = layout.at(x,z,480);
        return WonderApproach.family(s,x,z,WonderApproach.edge(s,x,z));
    }

    /** Borrowed until the worker's next query. Scratch never holds a guide or a site. */
    public static final class Column {
        private final WonderColumn shape = new WonderColumn(), neighbour = new WonderColumn();
        private final double[] water = new double[6];
        private int ceiling;

        private Column() {}

        public int ceiling() { return ceiling; }
        public int top() { return shape.top; }

        /** Topmost union after FINAL, including WonderSurface's reserved dry cuts and open pools. */
        public int surface(int nativeTop) {
            if (nativeTop > WonderColumn.CEILING) return nativeTop;
            if (shape.waterTop > 0 && shape.opening == shape.lintel) return shape.top;
            return Math.max(shape.top, Math.min(nativeTop, shape.limit));
        }
    }

    private int sample(WonderSite site, int x, int z, WonderColumn shape, double[] water) {
        shape.sample(site, x, z, WonderLayout.bank(guide.water(x, z, water), water));
        return shape.top;
    }

    // terrain() caps h at 1.11. Keep this bound inclusive like WonderColumn.top.
    private static int bound(WonderSite site) {
        return Math.min(WonderColumn.CEILING, site.base() + (int)Math.ceil(1.11 * site.height()));
    }

    public Column column(int x, int z) {
        WonderSite site = layout.at(x, z, 0);
        return site == null ? null : column(site, x, z);
    }

    private Column column(WonderSite site, int x, int z) {
        if (table.distance(x, z) > ContinentRegion.INNER) return null;
        Column c = LOCAL.get();
        int top = sample(site, x, z, c.shape, c.water);
        if (top < 64) return null;
        c.ceiling = Math.max(top, bound(site));
        return c;
    }

    public int ceiling(int x, int z, int ordinary) {
        WonderSite site = layout.at(x, z, 0);
        if (site == null || table.distance(x, z) > ContinentRegion.INNER) return ordinary;
        return Math.max(ordinary, bound(site));
    }

    /** Zero means no visible local water. Leave underground streams beneath lintels out of the height field. */
    public int water(int x, int z) {
        WonderSite site = layout.at(x, z, 0);
        if (site == null || site.haven() == null && !site.exposedStream()) return 0;
        Column c = column(site, x, z);
        return c != null && c.shape.opening == c.shape.lintel && c.shape.waterTop > c.top() ? c.shape.waterTop : 0;
    }

    /** Sample the actual cap, not the interpolated triangle's strata. Reject relief buried under native terrain. */
    public int colour(int x, int z, double meshTop, double step) {
        WonderSite site = layout.at(x, z, 0);
        double edge = WonderApproach.edge(site,x,z);
        if (guide.v9() && edge >= 0) {
            site = layout.at(x,z,480);
            return nativeColour(site,x,z,meshTop,WonderApproach.edge(site,x,z));
        }
        if (site == null) return 0;
        Column c = column(site, x, z);
        if (c == null || meshTop > c.top() + Math.max(1, step)) {
            if (c != null && (c.shape.waterTop > 0 || c.shape.limit < WonderColumn.CEILING)) return 0;
            return nativeColour(site,x,z,meshTop,edge);
        }
        WonderColumn s = c.shape;
        // Only these material branches read cliff. Match finish()'s single-block apron, even at a tile seam.
        if (s.apron || s.family == 3 || s.family == 4 || s.family == 6) {
            s.exposure(sample(site, x-1, z, c.neighbour, c.water), sample(site, x+1, z, c.neighbour, c.water),
                    sample(site, x, z-1, c.neighbour, c.water), sample(site, x, z+1, c.neighbour, c.water));
        }
        return rgb(s.material(s.top));
    }

    private int nativeColour(WonderSite site,int x,int z,double meshTop,double edge) {
        if (site == null || !guide.v9() || table.distance(x,z) > ContinentRegion.INNER) return 0;
        return rgb(WonderApproach.nativeCap(guide,site,x,(int)Math.round(meshTop),z,edge,LOCAL.get().water));
    }

    /** Texture-inspired diffuse swatches. Do not collapse basalt, ice, terracottas etc. to a biome's grass. */
    static int rgb(WonderColumn.Rock rock) {
        return switch (rock) {
            case AIR, WATER -> 0;
            case STONE, GRAVEL -> 0x807f7e;
            case GREY -> 0x898989;
            // A cool ash undertone keeps dark volcanic caps distinct under the mesh art palette's
            // neutral-stone correction (it otherwise lifts near-greys towards the same stone).
            case BLACK -> 0x2f2334;
            case BASALT -> 0x494658;
            case SLATE -> 0x51485a;
            case PALE -> 0x48494f;
            case TUFF -> 0x6d7066;
            case WHITE -> 0xe2e0d8;
            case CHALK -> 0xbebdbd;
            case ICE -> 0x93b9fa;
            case BLUE -> 0x729ffe;
            case SNOW -> 0xf4f9fa;
            case RUST -> 0xba6321;
            case OCHRE -> 0xa35425;
            case RED -> 0x985e43;
            case SUN -> 0xba8523;
            case SALT -> 0xd2b2a1;
            case BROWN -> 0x4d3324;
            case SANDSTONE -> 0xd8ca93;
            case SAND -> 0xdbcfa3;
            case GRANITE -> 0x966856;
            case LAVA_ROCK -> 0x913f18;
            case MOSS, CARPET -> 0x596e2d;
            case LICHEN, FILM, EAST, WEST, NORTH, SOUTH -> 0x70785a;
            case GRASS, FERN -> 0x73a349;
            case SOIL, ROOTS, COARSE -> 0x926748;
            case MUD -> 0x403b3f;
            case OAK -> 0x3c2e1a;
            case FIR -> 0x43321f;
            case BIRCH -> 0xd8d6ce;
            case BARK -> 0x735634;
            case LEAF, VINE -> 0x587c32;
            case SHADE -> 0x345525;
            case NEEDLES -> 0x386049;
            case FLOWER, AZALEA -> 0x817051;
            case PINK, BLOOM, SPORE -> 0xe6a9bd;
            case VIOLET -> 0x8964bf;
            case CYAN -> 0x335b4b;
            case LIGHT, PEARL, STAR -> 0xb7dbd6;
            case GREEN -> 0x63a396;
            case OBSIDIAN -> 0x201a2d;
            case ROSE -> 0xa14e4e;
            case GLOW, FRUIT, BERRIES -> 0xe99543;
        };
    }
}
