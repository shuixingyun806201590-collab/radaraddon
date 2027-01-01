package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.Arrays;

import static com.yourname.radaraddon.worldgen.continent.BridgeMaterial.*;
import static com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan.*;

/**
 * One cross-section column, composed bottom-up without consulting adjacent chunks. A null cell
 * means leave the existing water, valley or lower road intact. Campaign sections consume this
 * same buffer after checking their ownership and construction protections, before placing tracks.
 */
public final class ContinentBridgeKit {
    private static final ThreadLocal<ContinentBridgeKit> SCRATCH = ThreadLocal.withInitial(ContinentBridgeKit::new);
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private BridgeMaterial[] data = new BridgeMaterial[128];
    private int base, used, low, high;

    public static BlockState state(BridgeMaterial material) { return BridgeBlocks.STATES[material.ordinal()]; }

    public static void place(ChunkAccess chunk, TrunkBridgeSpan span, int x, int z, int along, int lateral, int groundY) {
        place(chunk,span,x,z,along,lateral,groundY,false);
    }

    static void place(ChunkAccess chunk, TrunkBridgeSpan span, int x, int z, int along, int lateral, int groundY, boolean overRoad) {
        if ((x >> 4) != chunk.getPos().x || (z >> 4) != chunk.getPos().z
                || Math.abs(lateral) > span.halfWidth() || along < 0 || along > span.length()) return;
        int deck = span.deckY();
        ContinentBridgeKit kit = SCRATCH.get();
        BlockPos.MutableBlockPos q = kit.pos;
        int ground = Math.max(chunk.getMinBuildHeight() - 1, groundY);
        int water = ground;
        if (Math.abs(along - span.nearestPier(along)) <= 4 || Math.min(along, span.length()-along) <= 1) {
            // A water or air column above the actual bed must not be treated as support.
            while (ground >= chunk.getMinBuildHeight() && !chunk.getBlockState(q.set(x,ground,z)).blocksMotion()) ground--;
            water = ground;
            while (water + 1 < deck && !chunk.getFluidState(q.set(x, water + 1, z)).isEmpty()) water++;
        }
        kit.column(span, along, lateral, deck, ground, water, facing(span.x1() - span.x0(), span.z1() - span.z0()),
                x, z, span.diagonal());
        // Clear through the truss, including its open triangular side panels.
        if (Math.abs(lateral) <= span.deckHalfWidth()) {
            // The approach already limits deep excavation. Open thinner abutments all the way to daylight.
            for (int y = deck + 1; y <= ground && y < chunk.getMaxBuildHeight(); y++) {
                chunk.setBlockState(q.set(x, y, z), Blocks.AIR.defaultBlockState(), false);
            }
        }
        // At an overpass only the substructure yields to actual lower-lane columns.
        int bottom = overRoad ? Math.max(deck - 1, kit.lowY()) : kit.lowY();
        for (int y = Math.max(bottom, chunk.getMinBuildHeight());
             y <= kit.highY() && y < chunk.getMaxBuildHeight(); y++) {
            BridgeMaterial material = kit.get(y);
            if (material != null) chunk.setBlockState(q.set(x, y, z), state(material), false);
        }
    }

    /** N/E/S/W = 0/1/2/3, as used by the campaign road and rail builders. */
    public static int facing(double dx, double dz) {
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? 1 : 3;
        return dz > 0 ? 2 : 0;
    }

    public int lowY() { return low; }
    public int highY() { return high; }
    public BridgeMaterial get(int y) { return y < low || y > high ? null : data[y - base]; }

    private void put(int y, BridgeMaterial material) {
        if (y < base) return;
        data[y - base] = material;
        low = Math.min(low, y);
        high = Math.max(high, y);
    }

    private void fill(int from, int to, BridgeMaterial material) {
        for (int y = Math.max(from, base); y <= to; y++) put(y, material);
    }

    /** Absolute block Y values. The local deck can follow the grade of a branch line. */
    public void draw(TrunkBridgeSpan span, int along, int lateral, int deck, int ground, int water, int facing) {
        draw(span, along, lateral, deck, ground, water, facing, span.diagonal());
    }

    /** Campaign curves are unrolled along their arc, so preserve the original alignment separately. */
    public void draw(TrunkBridgeSpan span, int along, int lateral, int deck, int ground, int water, int facing, boolean diagonal) {
        column(span, along, lateral, deck, ground, water, facing, span.blockX(along,lateral), span.blockZ(along,lateral), diagonal);
    }

    private void column(TrunkBridgeSpan span, int along, int lateral, int deck, int ground, int water, int facing,
                        int x, int z, boolean diagonal) {
        Arrays.fill(data, 0, used, null);
        base = Math.min(deck, ground + 1);
        if (ground < deck - 1 && (span.kind() != R3 && span.kind() != H3)) base = ground - 3;
        low = deck + 1;
        high = deck - 1;
        used = deck - base + span.topY() - span.deckY() + 1;
        if (data.length < used) data = new BridgeMaterial[used];
        int lat = Math.abs(lateral), len = span.length();
        if (lat > span.halfWidth() || along < 0 || along > len) return;
        int end = Math.min(along, len - along);
        int offset = along - span.nearestPier(along);
        int dist = Math.abs(offset);
        int edge = span.deckHalfWidth(diagonal);
        boolean truss = span.kind() == R1 || span.kind() == R2;

        if (end <= 1 && lat <= edge && span.kind() != H3 && span.kind() != R3) {
            // Keep the passage between the bearings open on tall approaches.
            if (water <= ground && deck - ground <= 4) fill(base, deck - 1, POLISHED);
            else {
                // End posts sit directly over the bearing, including the outer chord of a skew truss.
                if (truss ? lat >= edge - 1 : lat == edge - 1 || lat == edge - 2)
                    fill(base, deck - 3, POLISHED);
                fill(deck - 2, deck - 1, POLISHED);
            }
        }
        if (dist <= 4) pier(span, deck, ground, water, dist, lat, edge);
        switch (span.kind()) {
            case H1 -> concreteBox(deck, water, offset, lat, facing);
            case H2 -> cableBridge(span, along, deck, offset, lateral, facing, x, z);
            case H3, R3 -> canyon(span, along, deck, end, lat, facing);
            case R1, R2 -> {
                if (lat <= edge) {
                    put(deck - 1, WEB);
                    put(deck, CAP);
                    if (lat < RAIL_EDGE) return;
                    if (end == 0 || diagonal && end == 1) {
                        fill(deck + 1, deck + 7, CAP);
                    } else if (diagonal) {
                        // A two-cell chord cannot lose its only column on a diagonal grid.
                        // Carry a height change through both levels, even on a corner step.
                        put(deck + 7, CAP);
                        int step = along % 24;
                        int h = webHeight(step), previous = webHeight((step+23)%24);
                        fill(deck + Math.min(h,previous), deck + Math.max(h,previous), CAP);
                    } else if (lat == edge) {
                        int step = along % 16;
                        put(deck + 7 - Math.round(7 * Math.min(step,16-step) / 8f), CAP);
                        put(deck + 7, CAP);
                    }
                }
                return;
            }
            default -> throw new IllegalArgumentException("Unknown bridge " + span.kind());
        }
        if (lat > edge) return;
        if (span.rail()) {
            put(deck - 1, STEEL);
            put(deck, lat <= 1 ? BALLAST : CAP);
            if (lat == edge) put(deck + 1, SLAB);
        } else if (lat < edge) {
            put(deck, lat == 0 && along % 7 < 3 ? WHITE : ASPHALT);
        } else if (span.kind() == H2) {
            put(deck, GUARD);
            if (along % 12 == 0) fill(deck + 1, deck + 2, POLISHED);
            else put(deck + 1, SLAB);
        } else {
            put(deck, POLISHED);
            put(deck + 1, GUARD);
            if (end > 1 && end % 12 == 0 && get(deck + 2) == null) put(deck + 2, WARM);
        }
    }

    /** Pointed cutwaters have a long axis across the deck. Step back both at the nose and at the cap. */
    private void pier(TrunkBridgeSpan span, int deck, int ground, int water, int dist, int lat, int edge) {
        int kind = span.kind();
        int foot = Math.min(deck - 3, Math.max(ground + 2, water + 1));
        int width = span.halfWidth();
        int breadth = kind == H2 ? 4 : kind == H1 ? 2 : 3;
        int bevel = Math.max(0, lat - (width - breadth));
        if (dist + bevel <= breadth) {
            BridgeMaterial toe = kind == R1 || kind == R2 ? CAP : STEEL;
            fill(base, foot - 1, toe);
            put(foot, kind == H2 ? STEEL : CAP);
            if (kind != H1 && dist + bevel < breadth) put(foot + 1, toe);
        }
        int depth = deck - foot;
        switch (kind) {
            case H1 -> {
                // A narrow stem opens into two separate V arms in the longitudinal elevation.
                int fork = Math.max(1, Math.min(10, depth - 5)), knee = deck - 4 - fork;
                if (dist <= 1 && lat <= 1) fill(foot + 1, knee, POLISHED);
                if (lat <= 1) for (int y = Math.max(foot + 1, knee); y <= deck - 4; y++) {
                    int arm = (int) Math.round(3.5 * (y - knee) / fork);
                    if (Math.abs(dist - arm) <= 1) put(y, dist == arm ? GREY : POLISHED);
                }
            }
            case H2 -> {
                if (dist <= 1) for (int y = foot + 1; y < deck; y++) {
                    int side = LEG_BASE - 1 + Math.round((legCentre(0)-LEG_BASE) * (y-foot) / (float)depth);
                    if (lat >= side && lat <= side + 2) put(y, POLISHED);
                }
            }
            case R1, R2 -> {
                if (dist <= 1 && lat <= 1) fill(foot + 1, deck - 3, POLISHED);
                if (dist <= 2 && lat <= edge) put(deck - 2, CAP);
            }
        }
    }

    private void concreteBox(int deck, int water, int offset, int lat, int facing) {
        if (lat > ROAD_EDGE) return;
        int dist = Math.abs(offset);
        int depth = dist <= 5 ? 4 : dist <= 7 ? 3 : dist <= 10 ? 2 : 1;
        if (lat > ROAD_EDGE - 2) depth = 1;
        // Rounded haunches face back towards the pier. A shallow stream keeps two cells of headroom.
        int keel = Math.max(deck - depth, water + 3);
        if (keel > deck - 1) return;
        if (lat == 0 && depth > 2) put(deck - 1, GREY); // hollow core
        else fill(keel + 1, deck - 1, lat == ROAD_EDGE - 2 ? POLISHED : GREY);
        put(keel, dist == 0 || lat == ROAD_EDGE ? POLISHED : corbel(facing + (offset > 0 ? 2 : 0)));
    }

    private static int webHeight(int step) {
        return 7 - Math.round(7 * Math.min(step,24-step) / 12f);
    }

    private static boolean projected(TrunkBridgeSpan span, int along, int side, int x, int z) {
        return span.blockX(along,side)==x && span.blockZ(along,side)==z;
    }

    private void cableBridge(TrunkBridgeSpan span, int along, int deck, int offset, int lateral, int facing, int x, int z) {
        int dist=Math.abs(offset), lat=Math.abs(lateral), pier=along-offset;
        int sign=lateral<0 ? -1 : 1;
        if (lat <= ROAD_EDGE) {
            put(deck - 1, POLISHED);
            if (lat < ROAD_EDGE) {
                if (lat == ROAD_EDGE - 1 || dist <= 2) put(deck - 2, GREY);
                put(deck - BOX_DEPTH, lat < ROAD_EDGE - 1 ? GREY : corbel(facing + (offset > 0 ? 2 : 0)));
            }
        }
        if (dist <= 2) {
            for (int h = 0; h < TOWER_HEIGHT; h++) {
                int side = towerSide(h);
                boolean leg = dist <= 1 && lat >= side && lat <= side + 2;
                if (!leg && lat > 0 && span.diagonal() && Math.abs(lat-side-1) <= 2) {
                    int centre=sign*legCentre(h);
                    leg=Math.abs(x-span.blockX(pier,centre))<=1 && Math.abs(z-span.blockZ(pier,centre))<=1;
                }
                if (leg) put(deck + h, dist == 0 ? GUARD : POLISHED);
                if (dist <= 1 && (h==26 || h==27 || h==37 || h==38) && lat < side) put(deck+h, GUARD);
            }
            for (int i=0; i<STAYS; i++) {
                int h=stayHeight(i);
                if (projected(span,pier,sign*legCentre(h),x,z)) put(deck+h, ANCHOR);
            }
            // Inverse projection can skip one station on an oblique grid.
            if (lat <= 2 && (projected(span,pier,-1,x,z) || projected(span,pier,1,x,z))) {
                if (get(deck + TOWER_HEIGHT - 2) == null) put(deck + TOWER_HEIGHT - 2, GUARD);
                put(deck + TOWER_HEIGHT - 1, GLASS);
                put(deck + TOWER_HEIGHT, RED);
            }
        }
        // Exactly one solid socket at each projected foot. The entire free span is client geometry.
        if (Math.abs(lat-STAY_SIDE) <= 1 && dist >= 9 && dist <= 41) {
            int i=(dist-8)/5;
            int a=pier+Integer.signum(offset)*stayArm(i);
            int ax=span.blockX(a,sign*STAY_SIDE), az=span.blockZ(a,sign*STAY_SIDE);
            if (x==ax && z==az) {
                fill(deck,deck+1,POLISHED);
                put(deck+STAY_RISE,ANCHOR);
            } else if (lat==STAY_SIDE) {
                // Rounding can leave a one-cell gap inboard of an oblique socket.
                int dx=span.x1()-span.x0(), dz=span.z1()-span.z0();
                boolean inward = Math.abs(dz)>Math.abs(dx)
                        ? z==az && x==ax+sign*Integer.signum(dz)
                        : x==ax && z==az-sign*Integer.signum(dx);
                if (inward) put(deck,POLISHED);
            }
        }
    }

    private void canyon(TrunkBridgeSpan span, int along, int deck, int end, int lat, int facing) {
        boolean steel = span.kind() == R3;
        int len = span.length(), rib = deck + span.archY(along) - span.deckY();
        if (lat <= span.deckHalfWidth()) put(deck - 1, steel ? STEEL : POLISHED);
        int outer = span.archSide(), inner = outer - 1;
        if (end < 4 && lat <= outer + 1) {
            // Embed each springing in the side wall. Never continue a support down into the canyon.
            fill(rib - 6, rib - 2, steel ? STEEL : MASONRY);
            put(rib - 1, POLISHED);
        }
        if (lat == inner || lat == outer) {
            if (steel) {
                put(rib, CAP);
                put(rib - 1, along % 6 == 0 ? BRACE : STEEL);
                put(rib - 2, CAP);
            } else {
                fill(rib - 1, rib, POLISHED);
                put(rib - 2, corbel(facing + (along * 2 > len ? 0 : 2)));
            }
            if (lat == outer && end % 6 == 0) fill(rib + 1, deck - 2, steel ? STEEL : GREY);
            if (steel && lat == inner) {
                int step = end % 6;
                // Diagonal braces in the dark-steel spandrel frames.
                int drop = Math.max(0, deck - 2 - rib);
                int from = Math.max(rib + 1, deck - 2 - (step + 1) * drop / 6);
                int to = deck - 2 - step * drop / 6;
                fill(from, to, CAP);
            }
        }
        if (lat < inner && end % 12 == 0) put(rib - 1, steel ? STEEL : GREY);
    }
}
