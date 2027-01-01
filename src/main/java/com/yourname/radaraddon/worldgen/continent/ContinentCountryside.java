package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;

/**
 * One stable land use per jittered 22 x 22 chunk district. Parcel rows and lanes use world
 * coordinates, independent of chunk order. Everything with a roof, canopy or cantilever has
 * a complete, surveyed footprint inside ONE chunk. A rejected site never produces a fragment.
 */
final class ContinentCountryside {
    static final int CELL = 352, BLOCKED = Integer.MIN_VALUE;
    enum Use { NONE, GRAIN, PASTURE, TIMBER, QUARRY, SPIRES, RUIN }
    enum Material {
        LANE("gravel"), TRAIL("coarse_dirt"), ROOTS("rooted_dirt"), MOSS("moss_block"), HAY("hay_block"),
        FURROW("farmland[moisture=7]"), IRRIGATION("stone_brick_slab[type=bottom,waterlogged=true]"),
        GRAIN("wheat[age=7]"), GREEN("wheat[age=5]"), BEET("beetroots[age=3]"), CARROT("carrots[age=7]"),
        BUSH("oak_leaves[persistent=true]"), NEEDLES("spruce_leaves[persistent=true]"), PLANK("spruce_planks"),
        STUMP("spruce_log"), LOG("spruce_log[axis=x]"), POST("stripped_spruce_log"),
        RAIL("spruce_fence"), RAIL_X("spruce_fence[east=true,west=true]"), RAIL_Z("spruce_fence[north=true,south=true]"),
        RED("red_terracotta"), WHITE("white_terracotta"), ROOF("deepslate_tiles"), COPPER("exposed_cut_copper"),
        GLASS("light_blue_stained_glass"), LAMP("ochre_froglight"), METAL("polished_deepslate"),
        ROPE("chain"), SPOOL("stripped_dark_oak_log[axis=z]"), BEAM("stripped_spruce_log[axis=x]"),
        ROCK("stone"), PALE("calcite"), ASH("andesite"), FACE("tuff"), DARK("basalt"), BRICK("stone_bricks"),
        RUBBLE("cobblestone"), OLD("mossy_stone_bricks"), GOLD("dandelion"), DAISY("oxeye_daisy"),
        GRASS("grass"), FERN("fern"), SLAB("cobblestone_slab"), TIMBER("oak_planks"), POPPY("poppy"),
        SAND("sand"), SILT("clay"), MUD("mud"), SEDGE("sugar_cane"), MOSSY("mossy_cobblestone"),
        SHRUB("azalea_leaves[persistent=true]"), PEBBLE("andesite_slab"), WATER_GRASS("seagrass"),
        LILY("lily_pad"), TALL_GRASS("tall_grass[half=lower]"), TALL_GRASS_TOP("tall_grass[half=upper]"),
        LARGE_FERN("large_fern[half=lower]"), LARGE_FERN_TOP("large_fern[half=upper]"),
        BLUET("azure_bluet"), CORNFLOWER("cornflower"), ALLIUM("allium"),
        WORN("cracked_stone_bricks"), BEACON("lantern"), CAP("deepslate_tile_slab"),
        DRIFT_X("stripped_spruce_log[axis=x]"), DRIFT_Z("stripped_spruce_log[axis=z]"),
        RUST("red_sandstone"), TERRA("terracotta"), OCHRE("orange_terracotta"),
        SLATE("deepslate"), MORAINE("diorite"), CHALK("calcite"),
        ASH_SOIL("blackstone"), DEAD("dead_bush"), SPARK("glow_lichen[down=true]");

        final String id;
        Material(String path) { id = "minecraft:" + path; }
    }

    interface Output {
        void put(int x, int y, int z, Material block);
    }

    record Site(Use use, int x, int z, int width, int depth, long key) {
        boolean touches(int bx, int bz) {
            return use != Use.NONE && abs(bx + 8 - x) <= width + 8 && abs(bz + 8 - z) <= depth + 8;
        }
    }

    static int center(int x) { return floorDiv(x, CELL) * CELL + CELL / 2; }
    static long mix(long s, int x, int z) {
        long k = s ^ (x * 0x9e3779b97f4a7c15L) ^ (z * 0xc2b2ae3d27d4eb4fL);
        k = (k ^ k >>> 30) * 0xbf58476d1ce4e5b9L;
        k = (k ^ k >>> 27) * 0x94d049bb133111ebL;
        return k ^ k >>> 31;
    }

    // Sample climate at the SAME point for the entire district. Low erosion marks the mountain belt.
    static Site site(long seed, int cx, int cz, double erosion, double forest, double coast) {
        return site(seed, cx, cz, erosion, forest, coast, false);
    }

    static Site site(long seed, int cx, int cz, double erosion, double forest, double coast, boolean modern) {
        long k = mix(seed ^ 0x77db93a6414c27d1L, cx, cz);
        int r = floorMod(k, 100);
        boolean hills = erosion < .19;
        Use use = coast < 60 || erosion > .47 ? Use.NONE :
                r < 4 ? Use.RUIN :
                r < (hills ? 17 : 6) ? Use.SPIRES :
                r < (hills ? 25 : 9) ? (modern && !hills ? Use.NONE : Use.QUARRY) :
                r < (hills ? 34 : forest > -.16 ? 23 : 13) ? Use.TIMBER :
                hills ? Use.NONE :
                r < 31 ? Use.PASTURE :
                r < (forest > -.16 ? 42 : 56) ? Use.GRAIN : Use.NONE;
        int x = cx + 8 + 16 * ((int)(k >>> 8 & 7) - 4);
        int z = cz + 8 + 16 * ((int)(k >>> 13 & 7) - 4);
        int w = switch (use) {
            case GRAIN -> 94 + (int)(k >>> 16 & 15);
            case PASTURE -> 74;
            case TIMBER -> 63;
            case QUARRY -> 48;
            case SPIRES -> 42;
            case RUIN -> 16;
            default -> 0;
        };
        return new Site(use, x, z, w, use == Use.GRAIN ? 76 + (int)(k >>> 23 & 31) :
                use == Use.PASTURE ? 56 : w, k);
    }

    // Smooth patches, independent of the district grid.
    static double patch(long seed, int x, int z, int size) {
        int a = floorDiv(x,size), b = floorDiv(z,size);
        double u = floorMod(x,size)/(double)size, v = floorMod(z,size)/(double)size;
        u *= u*(3-2*u); v *= v*(3-2*v);
        return ((1-v)*((1-u)*(mix(seed,a,b)&65535)+u*(mix(seed,a+1,b)&65535))
                +v*((1-u)*(mix(seed,a,b+1)&65535)+u*(mix(seed,a+1,b+1)&65535)))/65535;
    }

    // V8: the same bars cross the waterline, so a sand spit continues into the shallows.
    private static double shoal(long seed, int x, int z) {
        return patch(seed, x, z, 17) * .68 + patch(~seed, x, z, 6) * .32;
    }

    // V8 only. Reuse the water survey: [3] is clamp(.60 * river width,64,128),
    // not the width itself. A lake rim has no river-width meaning. The dry gradient
    // uses bank rise above the usual one-block shelf, never the depth of a channel.
    static double reach(long seed, int x, int y, int z, double[] water) {
        double wide = water[5] == 1 ? ramp(64,110,water[3]) : .55;
        double low = 1 - ramp(66,106,water[2]);
        double grade = max(0, y-water[2]-1) / max(3,water[0]);
        double offset = .18 * (patch(seed ^ 0x30b2fc75L,x,z,49)-.5);
        return min(1,max(0,.52*wide + .48*low - .34*ramp(.07,.58,grade) + offset));
    }

    private static double ramp(double a, double b, double value) {
        double t = min(1,max(0,(value-a)/(b-a)));
        return t*t*(3-2*t);
    }

    static void shallows(Output out, long seed, int x, int bed, int z, int depth,
                         boolean marine, boolean lilyClear, double reach) {
        // The surveyed substrate is gravel. Never replace the last water layer with seagrass.
        if (depth < 1 || depth > 10) return;
        double bar = shoal(seed, x, z);
        double delta = ramp(.50,.88,reach), head = 1-ramp(.10,.48,reach);
        if (bar > .65 + .28*head - .26*delta) out.put(x, bed, z, Material.SAND);
        else if (bar < .14 + .20*delta - .14*head && !marine) out.put(x, bed, z, Material.SILT);
        if (depth > 6) return;
        long k = mix(seed ^ 0x591ea73dL, x, z);
        double reeds = patch(seed ^ 0x71dcL, x, z, 12);
        if (depth >= 2 && reeds > .60 + .31*head - .22*delta && (k & 7) < 4 + 2*delta)
            out.put(x, bed + 1, z, Material.WATER_GRASS);
        if (lilyClear && !marine && depth <= 3 && reeds > .77 + .22*head - .22*delta
                && (k >>> 5 & 31) < 1 + 4*delta)
            out.put(x, bed + depth + 1, z, Material.LILY);
    }

    // A contiguous inner bar, then a 7..32-block herb ecotone fading into native cover.
    static boolean floodplain(Output out, long seed, int x, int y, int z, double edge, boolean soil,
                              boolean sand, boolean reed, boolean lowerReed, double reach) {
        if (edge < 0 || edge >= 32) return false;
        long k = mix(seed ^ 0x591ea73dL, x, z);
        if ((k >>> 48) < 65536 * ramp(7,32,edge)) return false;
        double reeds = patch(seed ^ 0x71dcL, x, z, 12);
        double delta = ramp(.50,.88,reach), head = 1-ramp(.10,.48,reach);
        if (reed && edge < 2 && reeds > .63 + .30*head - .29*delta && (k & 7) < 4 + 3*delta) {
            // Both rooting positions have a verified support and adjacent water source.
            int root = lowerReed ? y : y + 1;
            int height = 1 + (int)((k >>> 7) % 3);
            for (int i = 0; i < height; i++) out.put(x, root + i, z, Material.SEDGE);
            return true;
        }
        double bar = shoal(seed, x, z);
        if (edge < (.55 + 4.7*head + 6.2*delta) * (.55 + .45*reeds) + .95*bar) {
            // Scoured cobble/andesite shelves give way to short gravel bars, then
            // broad sand and silt. Preserve grass between the middle reach's bars.
            if (bar < .68*head) {
                out.put(x,y,z,reeds < .30 ? Material.MOSSY : bar < .36 ? Material.ASH : Material.RUBBLE);
            } else if (bar < .31 + .65*head - .30*delta) {
                out.put(x,y,z,Material.LANE);
            } else if (delta > 0 && bar < .41*delta) {
                out.put(x,y,z,bar < .26*delta ? Material.SILT : Material.MUD);
            } else if (!sand && bar > .82 - .43*delta + .17*head) {
                out.put(x,y,z,Material.SAND);
            }
        } else if (soil) {
            double colony = .77*reeds + .23*(1-bar) - .25*head + .07*delta;
            if (colony > .47 && (k >>> 4 & 255) < min(200,(colony-.47)*660)) {
                boolean fern = bar < .43 && delta < .72;
                if ((k >>> 12 & 7) < 2 && head < .55) {
                    out.put(x, y + 1, z, fern ? Material.LARGE_FERN : Material.TALL_GRASS);
                    out.put(x, y + 2, z, fern ? Material.LARGE_FERN_TOP : Material.TALL_GRASS_TOP);
                } else if (colony > .66 && !fern && (k >>> 16 & 7) < 4) {
                    out.put(x, y + 1, z, reeds > .82 ? Material.BLUET : bar > .73 ? Material.CORNFLOWER : Material.DAISY);
                } else out.put(x, y + 1, z, fern ? Material.FERN : Material.GRASS);
            }
        }
        return true;
    }

    // V3–V7 keep their original materials and distribution on newly generated chunks.
    static void margin(Output out,long seed,int x,int y,int z,int depth,boolean marine) {
        double bar = patch(seed,x,z,16)*.72+patch(~seed,x,z,6)*.28;
        if (bar>.59) out.put(x,y,z,marine || bar>.74 ? Material.SAND : Material.SILT);
        else if (bar<.32) out.put(x,y,z,marine ? Material.ASH : Material.MUD);
        if (depth>=2 && depth<=6 && bar>.41 && bar<.64 && (mix(seed,x,z)&3)!=0)
            out.put(x,y+1,z,Material.WATER_GRASS);
    }

    static void shoreline(Output out,long seed,int x,int y,int z,double edge,boolean soil,boolean sand,boolean reed) {
        long k=mix(seed,x,z);
        double grove=patch(seed,x,z,22)*.7+patch(~seed,x,z,7)*.3;
        double stones=patch(seed^78169,x,z,7)+.24*patch(seed,x,z,3);
        if (reed && grove>.43 && (k&3)!=0) {
            int height=1+(int)((k>>>5)%3);
            for(int i=1;i<=height;i++)out.put(x,y+i,z,Material.SEDGE);
        } else if (stones>.82 && edge<12) {
            out.put(x,y,z,stones>.99 ? Material.FACE : Material.LANE);
            if (stones>.94) {
                out.put(x,y+1,z,soil ? Material.MOSSY : Material.ASH);
                if (stones>1.04)out.put(x,y+2,z,(k&1)==0 ? Material.ROCK : Material.PEBBLE);
            } else if ((k&3)!=0) out.put(x,y+1,z,Material.PEBBLE);
        } else if (soil && grove>.62 && edge>2 && (k&7)!=0) {
            out.put(x,y+1,z,(k&4)==0 ? Material.SHRUB : Material.BUSH);
            if (grove>.75 && (k&1)==0)out.put(x,y+2,z,Material.BUSH);
        } else if (edge<3+grove*4 && (sand || grove<.44)) {
            if (!sand || grove<.28)out.put(x,y,z,sand ? Material.LANE : grove<.23 ? Material.SILT : Material.MUD);
        } else if (soil && (k&3)<2) {
            out.put(x,y+1,z,(k&28)==0 ? Material.DAISY : grove>.5 ? Material.FERN : Material.GRASS);
        }
    }

    // Read-only surroundings of the dry survey. Missing columns and river banks stay BLOCKED.
    static final int PAD = 6, W = 16 + 2 * PAD;
    private final int[] h = new int[W * W];
    private final boolean[] soil = new boolean[W * W];
    final boolean[] bank = new boolean[W * W];
    // Only a V8 site needs a footprint mask for the meadow pass. A failed survey reserves nothing.
    boolean[] used;
    private final Site site;
    private final int bx, bz;
    private final Output out;
    private int floor;

    ContinentCountryside(Site site, int bx, int bz, Output out) {
        this.site = site;
        this.bx = bx;
        this.bz = bz;
        this.out = out;
        java.util.Arrays.fill(h, BLOCKED);
    }

    int padding(boolean modern) {
        return switch (site.use) {
            case QUARRY -> modern ? PAD : 0;
            case GRAIN, PASTURE -> 1;
            default -> 0;
        };
    }

    private static int index(int x, int z) {
        return (z + PAD) * W + x + PAD;
    }

    void sample(int x, int z, int y, boolean fertile) {
        int i = index(x, z);
        h[i] = y;
        soil[i] = fertile;
    }

    private void set(int x, int y, int z, Material material) {
        if ((x | z) < 0 || x >= 16 || z >= 16) return;
        if (used != null) used[z * 16 + x] = true;
        out.put(bx + x, y, bz + z, material);
    }

    private boolean level(int x, int z, int rx, int rz, int tolerance, boolean fertile) {
        int lo = Integer.MAX_VALUE, hi = BLOCKED;
        for (int u = x - rx; u <= x + rx; u++) for (int v = z - rz; v <= z + rz; v++) {
            int i = index(u, v);
            if (h[i] == BLOCKED || bank[i] || fertile && !soil[i]) return false;
            hi = max(hi, h[i]);
            lo = min(lo, h[i]);
        }
        floor = hi;
        return hi - lo <= tolerance;
    }

    void decorate() {
        decorate(false);
    }

    void decorate(boolean modern) {
        used = modern ? new boolean[256] : null;
        int u = bx + 8 - site.x, v = bz + 8 - site.z;
        if (site.touches(bx, bz)) {
            if (u == 0 && v == 0) {
                if (site.use == Use.GRAIN && level(8,8,7,7,3,true)) { granary(); return; }
                if (!modern && site.use == Use.QUARRY && level(8,8,7,6,5,false)) { derrick(); return; }
                if (site.use == Use.SPIRES && level(8,8,7,3,7,false)) { arch(); return; }
                if (site.use == Use.RUIN && level(8,8,5,5,3,false)) { ruin(); return; }
            }
            if (site.use == Use.PASTURE && u == 0 && v == 0 ||
                    site.use == Use.GRAIN && u == -16 && v == 0 ||
                    site.use == Use.TIMBER && u == 0 && v == 0) {
                if (level(8,8,6,7,3,true)) { barn(site.use == Use.TIMBER); return; }
            }
        }
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int i = index(x, z), y = h[i];
            if (y == BLOCKED) continue;
            int dx = bx + x - site.x, dz = bz + z - site.z;
            int a = abs(dx), b = abs(dz);
            long k = mix(site.key, bx + x, bz + z);
            if (bank[i]) {
                if (modern) continue;
                if (soil[i] && (k & 3) == 0) {
                    set(x, y + 1, z, (k & 16) == 0 ? Material.FERN : (k & 64) == 0 ? Material.DAISY : Material.GRASS);
                } else if ((k & 63) == 1) set(x,y+1,z,Material.SLAB);
                continue;
            }
            if (a > site.width || b > site.depth) continue;
            switch (site.use) {
                case GRAIN, PASTURE -> {
                    if (soil[i] && gentle(x,z,y)) {
                        int inset = min(site.width-a, site.depth-b);
                        if (modern && min(a,b) > 3 && inset >= 2 && inset <= 5
                                && patch(site.key,bx+x,bz+z,12) > .22*(inset-2)) {
                            // Keep the fence and inner trail intact. A wavering verge
                            // interrupts the straight, saturated outer row of crops.
                            if ((k & 7) < 4) set(x,y+1,z,Material.GRASS);
                        } else parcel(x,y,z,dx,dz,k);
                    }
                }
                case TIMBER -> {
                    if (a <= 2 || b <= 2) set(x,y,z,(k & 3) == 0 ? Material.TRAIL : Material.LANE);
                    else if (soil[i] && (k & 3) == 0) set(x,y,z,Material.ROOTS);
                }
                case QUARRY -> {
                    if (modern) outcrop(x,y,z,dx,dz,k);
                    else quarry(x,y,z,dx,dz,k);
                }
                case SPIRES -> spire(x,y,z,dx,dz,k);
                case RUIN -> {
                    if ((k & 7) == 0 && a + b < 16) set(x,y,z,(k & 8) == 0 ? Material.MOSS : Material.OLD);
                }
                default -> {}
            }
        }
        if (site.use == Use.TIMBER && abs(u) < site.width && abs(v) < site.depth) forest(u,v);
    }

    private boolean gentle(int x, int z, int y) {
        int i = index(x, z);
        return gentleStep(h[i-1], y) && gentleStep(h[i+1], y)
                && gentleStep(h[i-W], y) && gentleStep(h[i+W], y);
    }

    private static boolean gentleStep(int neighbour, int y) {
        return neighbour != BLOCKED && abs(y - neighbour) <= 1;
    }

    private void parcel(int x, int y, int z, int dx, int dz, long k) {
        int a = abs(dx), b = abs(dz);
        boolean pasture = site.use == Use.PASTURE;
        int u = (site.key & 1) == 0 ? dx : dz, v = (site.key & 1) == 0 ? dz : dx;
        int sx = site.width - a, sz = site.depth - b;
        if (a <= 1 || b <= 1) {
            set(x,y,z,(k & 3) == 0 ? Material.TRAIL : Material.LANE);
        } else if (sx == 0 || sz == 0 || pasture && (a == 3 || b == 3) && min(a,b) >= 3) {
            boolean alongZ = sx == 0 || a == 3;
            if (!pasture && (k & 15) < 12) set(x,y+1,z,Material.BUSH);
            else if (min(a,b) >= 3) set(x,y+1,z,(alongZ ? b : a) % 8 == 0 ? Material.POST :
                    alongZ ? Material.RAIL_Z : Material.RAIL_X);
        } else if (pasture) {
            if (a % 31 < 3 && b % 26 < 3) {
                set(x,y+1,z,Material.HAY);
                if (b % 26 == 1) set(x,y+2,z,Material.HAY);
            } else if ((k & 7) == 0) set(x,y+1,z,(k & 24) == 0 ? Material.GOLD : Material.GRASS);
        } else if (abs(v) % 34 < 2 || min(sx,sz) == 1) {
            set(x,y,z,Material.TRAIL);
        } else if (u % 9 == 0) {
            // The rim is surveyed across chunk boundaries. Only the centre column is written.
            boolean enclosed = level(x,z,1,1,0,true);
            set(x,y,z,enclosed ? Material.IRRIGATION : Material.TRAIL);
        } else {
            int plot = floorMod((site.key >>> 32) + floorDiv(v,34) + 3L * floorDiv(u,54), 6);
            Material crop = switch (plot) {
                case 0 -> Material.BEET;
                case 1 -> Material.CARROT;
                case 2 -> Material.GREEN;
                default -> (k & 31) == 0 ? Material.GREEN : Material.GRAIN;
            };
            set(x,y,z,Material.FURROW);
            set(x,y+1,z,crop);
        }
    }

    // V8: follow the existing slope. Never excavate or build a new ridge. Relief comes
    // from the dry survey, so a level pocket in a mountain district still stays a meadow.
    private void outcrop(int x, int y, int z, int dx, int dz, long k) {
        int i = index(x, z);
        int rise = 0, fall = 0;
        boolean uphill = false;
        for (int d = 0; d < 4; d++) {
            int stride = d == 0 ? -1 : d == 1 ? 1 : d == 2 ? -W : W;
            for (int n = 1; n <= PAD; n++) {
                int j = i + n * stride;
                if (h[j] == BLOCKED || bank[j]) break;
                int delta = h[j] - y;
                if (n == 1 && delta > 0) uphill = true;
                rise = max(rise, delta);
                fall = max(fall, -delta);
            }
        }
        if (max(rise, fall) < 2) return;
        int wx = bx + x, wz = bz + z;
        double u = dx / 40., v = dz / 40.;
        double strike = (site.key & 1) == 0 ? u + v * .55 : v - u * .55;
        double band = patch(site.key, wx, wz, 18) * .65 + patch(~site.key, wx, wz, 6) * .35;
        double exposure = band + min(.22, .055 * (rise + fall - 2))
                - .55 * (u*u*u*u + v*v*v*v) - .32 * strike * strike;
        if (exposure < .29) return;
        if (exposure < .44) {
            if ((k & 3) != 0) set(x,y,z,soil[i] ? (k & 4) == 0 ? Material.TRAIL : Material.MOSS : Material.LANE);
        } else if (exposure < .63 || fall == 0) {
            set(x,y,z,(k & 7) < 2 ? Material.MOSSY : Material.LANE);
            // One half-height ledge at most, and only against a real uphill neighbour.
            if (uphill && (k >>> 7 & 7) == 0) set(x,y+1,z,Material.PEBBLE);
        } else {
            int layer = floorMod(y + floorDiv(wx - 2 * wz, 31), 9);
            set(x,y,z,layer < 2 ? Material.FACE : layer < 5 || (k & 7) == 0 ? Material.ASH : Material.ROCK);
        }
    }

    // Legacy V3–V7 industrial cutting and waste benches.
    private void quarry(int x,int y,int z,int dx,int dz,long k) {
        double r = hypot(dx, dz * 1.16) + sin(dz*.32)*1.5 + sin(dx*.4)*1.3;
        if (r > 42) return;
        boolean road = abs(dz) < 4 || abs(dx) < 3;
        int height = road ? 0 : r < 16 ? 0 : r < 23 ? 2 : r < 31 ? 5 : r < 37 ? 7 : 3;
        set(x,y,z,(k & 3) == 0 ? Material.ASH : Material.LANE);
        for (int i = 1; i <= height; i++) {
            Material rock = i == 4 ? Material.PALE : i == 6 ? Material.FACE :
                    (k & 3) == 0 ? Material.ASH : Material.ROCK;
            set(x,y+i,z,rock);
        }
        if (r < 15 && !road && abs(dx) > 7 && abs(dz) % 7 < 3) {
            for (int i = 1; i <= 2; i++) set(x,y+i,z,Material.BRICK);
        }
    }

    // Discontinuous satellites around a central stone window. Weathering and bands vary by column.
    private void spire(int x,int y,int z,int dx,int dz,long k) {
        int tall = 0;
        for (int n = 0; n < 9; n++) {
            long q = mix(site.key,n,37);
            double a = n*.69813 + (q & 7)*.034, radius = 16 + (q >>> 9 & 15);
            double r = hypot(dx - cos(a)*radius, dz - sin(a)*radius);
            double w = 2.8 + (q >>> 6 & 7)*.45;
            if (r < w) tall = max(tall, (int)((10 + (q >>> 18 & 15)) * (1 - pow(r/w,3.3))));
        }
        if (tall == 0) return;
        set(x,y,z,Material.FACE);
        for (int i = 1; i <= tall; i++) set(x,y+i,z,
                i == tall ? (k & 3) == 0 ? Material.MOSS : Material.ASH :
                floorMod(y+i,7) == 0 ? Material.PALE :
                (k & 3) == 0 ? Material.ASH : Material.ROCK);
    }

    private void forest(int u,int v) {
        if ((abs(u) == 16 && abs(v) <= 16 || abs(v) == 16 && u == 0)
                && level(8,8,6,6,3,true)) {
            for (int z : new int[]{4,11}) {
                for (int i = 0; i < 3; i++) for (int x = 3; x <= 13-i; x++) {
                    for (int j = -2+i; j <= 2-i; j++) {
                        int y = h[index(x, z+j)];
                        for (int g = y+1; g <= floor; g++) set(x,g,z+j,Material.TRAIL);
                        set(x,floor+1+i,z+j,Material.LOG);
                    }
                }
            }
            return;
        }
        for (int x : new int[]{4,12}) for (int z : new int[]{4,12}) {
            if (abs(u+x-8) <= 2 || abs(v+z-8) <= 2 || !level(x,z,3,3,4,true)) continue;
            long k = mix(site.key,bx+x,bz+z);
            int y = h[index(x, z)];
            boolean clear = (k & 3) == 0 || abs(u) < 29 && abs(v) < 29;
            int top = clear ? 1 : 10 + (int)(k >>> 12 & 7);
            for (int i = 1; i <= top; i++) set(x,y+i,z,Material.STUMP);
            if (clear) continue;
            for (int i = 5; i <= top + 1; i++) {
                int r = i == top + 1 ? 0 : min(3,1+(top-i)/4) - (i%3 == 0 && top-i > 2 ? 1 : 0);
                for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) {
                    if ((a != 0 || b != 0 || i > top) && a*a+b*b <= r*r+1)
                        set(x+a,y+i,z+b,Material.NEEDLES);
                }
            }
        }
    }

    private void base(int x,int z,Material cap) {
        int ground = h[index(x, z)];
        for (int i = ground; i < floor; i++) set(x,i,z,Material.RUBBLE);
        set(x,floor,z,cap);
    }

    private void barn(boolean logging) {
        for (int x = 2; x <= 14; x++) for (int z = 1; z <= 15; z++) {
            int a = abs(x-8), b = abs(z-8);
            int roof = 11 - a;
            base(x,z,a > 5 || b > 6 ? Material.LANE : Material.TIMBER);
            if (a <= 5 && b <= 6) {
                for (int i = 1; i < roof; i++) {
                    if (a == 5 && b % 3 == 0 || b == 6 && a == 3) set(x,floor+i,z,Material.STUMP);
                    else if (b == 6 && a <= 2 && i <= 4) continue;
                    else if (b == 6 || a == 5) {
                        Material wall = i == 5 ? Material.WHITE : i == 3 && a == 5 || i == 7 && a <= 1 ? Material.GLASS :
                                logging ? Material.PLANK : Material.RED;
                        set(x,floor+i,z,wall);
                    } else if (a >= 3 && i <= 2) set(x,floor+i,z,logging ? Material.LOG : Material.HAY);
                }
            }
            set(x,floor+roof,z,a == 0 ? Material.COPPER : Material.ROOF);
        }
        for (int z : new int[]{2,14}) set(8,floor+5,z,Material.LAMP);
    }

    private void granary() {
        for (int x = 1; x <= 15; x++) for (int z = 1; z <= 15; z++) {
            int dx = min(abs(x-4),abs(x-12)), dz = abs(z-8);
            int r2 = dx*dx+dz*dz;
            base(x,z,r2 <= 12 ? Material.BRICK : Material.LANE);
            if (r2 <= 12) {
                for (int i = 1; i <= 17; i++) if (r2 >= 6 || i == 17) {
                    set(x,floor+i,z,i <= 2 ? Material.BRICK : i % 6 == 4 ? Material.RED : Material.WHITE);
                }
                int cap = 20 - (int)(sqrt(r2)*.8);
                set(x,floor+cap,z,Material.COPPER);
            }
        }
        for (int x = 4; x <= 12; x++) {
            set(x,floor+21,8,Material.METAL);
            set(x,floor+22,8,Material.RAIL_X);
        }
        for (int i = 1; i <= 24; i++) {
            set(8,floor+i,8,Material.METAL);
            set(8,floor+i,7,i % 8 == 0 ? Material.LAMP : Material.STUMP);
        }
    }

    private void derrick() {
        for (int x = 1; x <= 15; x++) for (int z = 2; z <= 14; z++) base(x,z,Material.LANE);
        for (int i = 1; i <= 20; i++) {
            for (int x = 5; x <= 9; x++) for (int z = 6; z <= 10; z++) {
                if (i <= 2 || i == 16 || i == 17) set(x,floor+i,z,Material.METAL);
                else if ((x == 5 || x == 9) && (z == 6 || z == 10)) set(x,floor+i,z,Material.STUMP);
                else if (i <= 16 && ((z == 6 || z == 10) && x == 5 + i%5 ||
                        (x == 5 || x == 9) && z == 6 + i%5)) set(x,floor+i,z,Material.COPPER);
            }
        }
        for (int x = 1; x <= 15; x++) {
            set(x,floor+20,8,Material.BEAM);
            set(x,floor+21,8,Material.BEAM);
            if (x < 4) set(x,floor+19,8,Material.METAL);
        }
        set(14,floor+20,8,Material.SPOOL);
        for (int i = 6; i <= 19; i++) set(14,floor+i,8,Material.ROPE);
        for (int x = 13; x <= 15; x++) set(x,floor+5,8,Material.BRICK);
    }

    private void arch() {
        for (int x = 1; x <= 15; x++) for (int z = 5; z <= 11; z++) {
            int a = abs(x-8), b = abs(z-8);
            int crown = 28 - a*a/10 - b*2;
            int spring = a > 4 ? h[index(x, z)]-floor : 21 - a*a/2 + b;
            for (int y = spring; y <= crown; y++) set(x,floor+y,z,y == crown ? Material.MOSS :
                    floorMod(floor+y,7) == 0 ? Material.PALE :
                    (mix(site.key,x,y+z)&3) == 0 ? Material.ASH : Material.ROCK);
        }
    }

    private void ruin() {
        for (int x = 3; x <= 13; x++) for (int z = 3; z <= 13; z++) {
            int a = abs(x-8), b = abs(z-8);
            long k = mix(site.key,x,z);
            base(x,z,(k&3) == 0 ? Material.MOSS : Material.OLD);
            int top = x < 8 ? 8 + (int)(k&3) : 2 + (int)(k&3);
            if (a == 5 || b == 5) for (int i = 1; i <= top; i++) {
                if (z == 13 && a < 2 && i <= 3 || a == 5 && b == 2 && i >= 3 && i <= 4) continue;
                set(x,floor+i,z,(mix(k,x,i)&3) == 0 ? Material.BRICK : Material.OLD);
            }
        }
        for (int i = 1; i <= 14; i++) set(5,floor+i,5,Material.STUMP);
        for (int i = 0; i < 4; i++) set(5+i,floor+14,5,Material.BEAM);
        for (int i = 10; i <= 13; i++) set(8,floor+i,5,Material.ROPE);
        set(8,floor+9,5,Material.LAMP);
    }
}
