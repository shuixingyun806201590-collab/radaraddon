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
        if ((x >> 4) != chunk.getPos().x || (z >> 4) != chunk.getPos().z
                || Math.abs(lateral) > span.halfWidth() || along < 0 || along > span.length()) return;
        int deck = span.deckY();
        ContinentBridgeKit kit = SCRATCH.get();
        BlockPos.MutableBlockPos q = kit.pos;
        int ground = Math.max(chunk.getMinBuildHeight() - 1, groundY);
        int water = ground;
        if (Math.abs(along - span.nearestPier(along)) <= 4) {
            while (water + 1 < deck && !chunk.getFluidState(q.set(x, water + 1, z)).isEmpty()) water++;
        }
        kit.draw(span, along, lateral, deck, ground, water, facing(span.x1() - span.x0(), span.z1() - span.z0()),
                span.kind() == H2 ? kit.stayColumn(span, along, x, z) : 0);
        // Clear through the truss, including its open triangular side panels.
        if (Math.abs(lateral) <= span.deckHalfWidth()) {
            int clearance = span.rail() ? 7 : 6;
            for (int y = deck + 1; y <= Math.min(ground,deck+clearance) && y < chunk.getMaxBuildHeight(); y++) {
                chunk.setBlockState(q.set(x, y, z), Blocks.AIR.defaultBlockState(), false);
            }
        }
        for (int y = Math.max(kit.lowY(), chunk.getMinBuildHeight());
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
        // Branch layouts are expressed in the straightened centreline coordinate system.
        draw(span, along, lateral, deck, ground, water, facing,
                span.kind() == H2 ? stayColumn(span, along, along, lateral) : 0);
    }

    void draw(TrunkBridgeSpan span, int along, int lateral, int deck, int ground, int water, int facing, long stays) {
        Arrays.fill(data, 0, used, null);
        base = Math.min(deck, ground + 1);
        low = deck + 1;
        high = deck - 1;
        used = deck - base + span.topY() - span.deckY() + 1;
        if (data.length < used) data = new BridgeMaterial[used];
        int lat = Math.abs(lateral), len = span.length();
        if (lat > span.halfWidth() || along < 0 || along > len) return;
        int end = Math.min(along, len - along);
        int offset = along - span.nearestPier(along);
        int dist = Math.abs(offset);
        int edge = span.deckHalfWidth();

        if (end <= 1 && lat <= edge && span.kind() != H3 && span.kind() != R3) {
            // Keep the passage between the bearings open on tall approaches.
            if (water <= ground && deck - ground <= 4) fill(base, deck - 1, POLISHED);
            else {
                if (lat == edge - 1 || lat == edge - 2) fill(base, deck - 3, POLISHED);
                fill(deck - 2, deck - 1, POLISHED);
            }
        }
        if (dist <= 4) pier(span.kind(), deck, ground, water, dist, lat);
        switch (span.kind()) {
            case H1 -> concreteBox(deck, water, offset, lat, facing);
            case H2 -> cableBridge(deck, offset, lat, facing, stays);
            case H3, R3 -> canyon(span, along, deck, end, lat, facing);
            case R1, R2 -> {
                if (lat <= edge) {
                    put(deck - 1, WEB);
                    put(deck, CAP);
                    if (lat == edge) {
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
            if (span.kind() == H2 && lat == 0 && end > 0 && along % 18 == 0) {
                fill(deck + 1, deck + 3, POST);
                put(deck + 4, ROD);
            }
        } else if (span.kind() == H2) {
            put(deck, GUARD);
            if (along % 12 == 0) {
                // An oblique deck anchor may round onto this post. Keep its top pane.
                put(deck + 1, POLISHED);
                if (get(deck + 2) != CABLE) put(deck + 2, POLISHED);
            } else put(deck + 1, SLAB);
        } else {
            put(deck, POLISHED);
            put(deck + 1, GUARD);
            if (end > 1 && end % 12 == 0 && get(deck + 2) == null) put(deck + 2, WARM);
        }
    }

    /** Pointed cutwaters have a long axis across the deck. Step back both at the nose and at the cap. */
    private void pier(int kind, int deck, int ground, int water, int dist, int lat) {
        int foot = Math.min(deck - 3, Math.max(ground + 2, water + 1));
        int width = switch (kind) {
            case H2 -> 9;
            case R1 -> 5;
            default -> 6;
        };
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
                    int side = 3 + Math.round(3f * (y-foot) / depth);
                    if (lat == side || lat == side + 1) put(y, POLISHED);
                }
            }
            case R1, R2 -> {
                if (dist <= 1 && lat <= 1) fill(foot + 1, deck - 3, POLISHED);
                if (dist <= 2 && lat <= (kind == R1 ? 3 : 4)) put(deck - 2, CAP);
            }
        }
    }

    private void concreteBox(int deck, int water, int offset, int lat, int facing) {
        if (lat > 5) return;
        int dist = Math.abs(offset);
        int depth = dist <= 5 ? 4 : dist <= 7 ? 3 : dist <= 10 ? 2 : 1;
        if (lat > 3) depth = 1;
        // Rounded haunches face back towards the pier. A shallow stream keeps two cells of headroom.
        int keel = Math.max(deck - depth, water + 3);
        if (keel > deck - 1) return;
        if (lat == 0 && depth > 2) put(deck - 1, GREY); // hollow core
        else fill(keel + 1, deck - 1, lat == 3 ? POLISHED : GREY);
        put(keel, dist == 0 || lat == 5 ? POLISHED : corbel(facing + (offset > 0 ? 2 : 0)));
    }

    // Project only the endpoints. Rounding each inverse-transformed column separately
    // would duplicate and omit cells on oblique spans. Reuse both tower masks per worker.
    private static final int RADIUS = 42, SIDE = RADIUS * 2 + 1;
    private TrunkBridgeSpan lastSpan;
    private long[] stayMasks;

    long stayColumn(TrunkBridgeSpan span, int along, int x, int z) {
        if (Math.abs(along-span.nearestPier(along)) > RADIUS) return 0;
        double dx = span.x1() - span.x0(), dz = span.z1() - span.z0();
        double len = Math.hypot(dx,dz);
        if (len < MIN_CABLE_LENGTH - .5) return 0;
        dx /= len;
        dz /= len;
        if (lastSpan != span) {
            if (stayMasks == null) stayMasks = new long[2 * SIDE * SIDE];
            else Arrays.fill(stayMasks, 0);
            for (int tower = 0; tower < 2; tower++) {
                double px = span.pierAlong(tower)*dx, pz = span.pierAlong(tower)*dz;
                for (int dir=-1; dir<=1; dir+=2) for (int side=-1; side<=1; side+=2) {
                    for (int i=0; i<STAYS; i++) {
                        int h=stayHeight(i), r=side*(towerSide(h)+1), arm=dir*stayArm(i);
                        raster(tower, dx, dz, px-Math.round(px), pz-Math.round(pz),
                                -r*dz, r*dx, h, arm*dx-side*6*dz, arm*dz+side*6*dx);
                    }
                }
            }
            lastSpan = span;
        }
        int tower = along*2 <= span.length() ? 0 : 1;
        int u = x-span.x0()-(int)Math.round(span.pierAlong(tower)*dx);
        int v = z-span.z0()-(int)Math.round(span.pierAlong(tower)*dz);
        if (Math.abs(u)>RADIUS || Math.abs(v)>RADIUS) return 0;
        return stayMasks[(tower*SIDE + u+RADIUS)*SIDE + v+RADIUS];
    }

    // 3-D Bresenham with sub-block endpoints. Rounding both ends to whole blocks
    // first can bring two oblique stays onto adjacent faces near the tower.
    private void raster(int tower,double axisX,double axisZ,double px,double pz,double x0,double z0,int h,double x1,double z1) {
        final int unit = 65536;
        int x=(int)Math.round((px+x0)*unit), z=(int)Math.round((pz+z0)*unit);
        int dx=(int)Math.round((px+x1)*unit)-x, dz=(int)Math.round((pz+z1)*unit)-z;
        int n=Math.max(h-2,(Math.max(Math.abs(dx),Math.abs(dz))+unit-1)/unit);
        int scale=n*unit;
        boolean socket=false;
        for(int t=n; t>=0; t--) {
            int u=Math.floorDiv(x*n+dx*t+scale/2,scale);
            int v=Math.floorDiv(z*n+dz*t+scale/2,scale);
            int y=h-((h-2)*t+n/2)/n;
            // Retain the exact anchor height but never leave the socket after entering it.
            if (Math.abs(Math.round((u-px)*axisX+(v-pz)*axisZ)) <= 1) socket=true;
            else if (socket) continue;
            stayMasks[(tower*SIDE + u+RADIUS)*SIDE + v+RADIUS] |= 1L << y;
        }
    }

    private void cableBridge(int deck, int offset, int lat, int facing, long column) {
        int dist = Math.abs(offset);
        if (lat <= 5) {
            put(deck - 1, POLISHED);
            if (lat <= 4) {
                if (lat == 4 || dist <= 2) put(deck - 2, GREY);
                put(deck - BOX_DEPTH, lat < 4 ? GREY : corbel(facing + (offset > 0 ? 2 : 0)));
            }
        }
        if (dist <= 1) {
            for (int h = 0; h < TOWER_HEIGHT; h++) {
                int side = towerSide(h);
                if (lat == side || lat == side + 1) put(deck + h, dist == 0 ? GUARD : POLISHED);
                if ((h == 26 || h == 37) && lat < side) put(deck + h, GUARD);
            }
            if (dist == 0 && lat == 1) {
                put(deck + TOWER_HEIGHT - 1, GLASS);
                put(deck + TOWER_HEIGHT, RED);
            }
        }
        if ((column & 4) != 0) fill(deck, deck + 1, POLISHED);
        for (; column != 0; column &= column - 1) {
            int y = deck + Long.numberOfTrailingZeros(column);
            // Opposite fans share a concrete socket inside the leg, never a glass pane.
            if (get(y) == null) put(y, dist <= 1 ? GUARD : CABLE);
        }
    }

    private void canyon(TrunkBridgeSpan span, int along, int deck, int end, int lat, int facing) {
        boolean steel = span.kind() == R3;
        int len = span.length(), rib = deck + span.archY(along) - span.deckY();
        if (lat <= span.deckHalfWidth()) put(deck - 1, steel ? STEEL : POLISHED);
        if (end < 4 && lat <= 4) {
            // Embed each springing in the side wall. Never continue a support down into the canyon.
            fill(rib - 6, rib - 2, steel ? STEEL : MASONRY);
            put(rib - 1, POLISHED);
        }
        if (lat == 2 || lat == 3) {
            if (steel) {
                put(rib, CAP);
                put(rib - 1, along % 6 == 0 ? BRACE : STEEL);
                put(rib - 2, CAP);
            } else {
                fill(rib - 1, rib, POLISHED);
                put(rib - 2, corbel(facing + (along * 2 > len ? 0 : 2)));
            }
            if (lat == 3 && end % 6 == 0) fill(rib + 1, deck - 2, steel ? STEEL : GREY);
            if (steel && lat == 2) {
                int step = end % 6;
                // Diagonal braces in the dark-steel spandrel frames.
                int drop = Math.max(0, deck - 2 - rib);
                int from = Math.max(rib + 1, deck - 2 - (step + 1) * drop / 6);
                int to = deck - 2 - step * drop / 6;
                fill(from, to, CAP);
            }
        }
        if (lat < 2 && end % 12 == 0) put(rib - 1, steel ? STEEL : GREY);
    }
}
