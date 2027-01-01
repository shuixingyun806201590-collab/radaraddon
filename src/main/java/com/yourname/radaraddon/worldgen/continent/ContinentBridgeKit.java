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
        kit.draw(span, along, lateral, deck, ground, water, facing(span.x1() - span.x0(), span.z1() - span.z0()));
        // A bank may project through the last few metres of the deck. Only trim the travel lane.
        if (Math.abs(lateral) < span.deckHalfWidth()) {
            for (int y = deck + 1; y <= ground && y < chunk.getMaxBuildHeight(); y++) {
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

        // Only grounded, dry abutments may fill the full width. No dams across shallow channels.
        if (end <= 1 && lat <= edge && water <= ground && deck - ground <= 7) fill(base, deck - 1, POLISHED);
        if (dist <= 4) pier(span.kind(), deck, ground, water, dist, lat);
        switch (span.kind()) {
            case H1 -> concreteBox(deck, water, offset, lat, facing);
            case H2 -> cableBridge(span, along, deck, offset, lat, facing);
            case H3, R3 -> canyon(span, along, deck, end, lat, facing);
            case R1 -> masonryArch(span, along, deck, water, lat, facing);
            case R2 -> warren(span, along, deck, lat, facing);
            default -> throw new IllegalArgumentException("Unknown bridge " + span.kind());
        }
        if (lat > edge) return;
        if (span.rail()) {
            // Gravel always has solid backing. Leave the centre clear for Create track and slope Beziers.
            if (lat <= 2) put(deck - 1, span.kind() == R1 ? POLISHED : STEEL);
            if (lat < edge) put(deck, lat <= 1 ? BALLAST : CAP);
            if (span.kind() != R2) {
                if (lat == edge) {
                    put(deck, span.kind() == R1 ? POLISHED : STEEL);
                    put(deck + 1, BridgeMaterial.bars(facing));
                }
                int pitch = span.kind() == R1 ? 20 : 18;
                if (along % pitch == (len % pitch) / 2) {
                    if (lat == edge) fill(deck + 1, deck + 7, BARS);
                    put(deck + 8, BridgeMaterial.bars(facing + 1));
                }
                if (lat == 0) put(deck + 7, BridgeMaterial.bars(facing));
            }
        } else {
            boolean ocean = span.kind() == H2;
            if (lat < edge) {
                boolean dashed = along % 7 < 3;
                boolean stripe = ocean ? lat == 0 || (lat == 3 && dashed) : lat == 0 && dashed;
                put(deck, stripe ? WHITE : ASPHALT);
            } else if (!ocean || dist > 2) {
                put(deck, POLISHED);
                put(deck + 1, GUARD);
                if (end > 1 && end % 12 == 0 && get(deck + 2) == null) put(deck + 2, WARM);
            }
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
            fill(base, foot - 1, STEEL);
            put(foot, CAP);
            if (kind != H1 && dist + bevel < breadth) put(foot + 1, STEEL);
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
                if (dist <= 3 && lat <= 7) fill(foot + 1, foot + 3, CAP);
                if (dist <= 1 && lat >= 5 && lat <= 7) fill(foot + 3, deck - 2, STEEL);
                if (dist <= 2 && lat >= 4 && lat <= 8) fill(deck - 6, deck - 2, CAP);
            }
            case R1 -> {
                if (lat <= 2) for (int y = foot + 1; y <= deck - 9; y++) {
                    int w = y <= foot + 3 || y >= deck - 12 ? 2 : 1;
                    if (dist <= w) put(y, y == foot + 3 || y == deck - 11 ? POLISHED : lat == 2 ? MASONRY : TUFF);
                }
            }
            case R2 -> {
                // The waterline nose recedes as it climbs up to the bearing.
                if (dist <= 2) {
                    int retreat = Math.max(0, lat - 3);
                    int cap = deck - 2 - (int) Math.ceil(retreat * Math.max(1, depth - 2) / 3.0);
                    fill(foot + 1, cap - 1, STEEL);
                    if (cap >= foot + 1) put(cap, CAP);
                }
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

    private void cableBridge(TrunkBridgeSpan span, int along, int deck, int offset, int lat, int facing) {
        int dist = Math.abs(offset);
        if (lat <= 6) {
            put(deck - 1, POLISHED);
            if (lat <= 4) {
                if (lat == 4 || dist <= 2) put(deck - 2, GREY);
                put(deck - BOX_DEPTH, lat < 4 ? GREY : corbel(facing + (offset > 0 ? 2 : 0)));
            }
        }
        if (dist <= 2) {
            // Two open A legs with a high transverse tie; the outer ribs step back above the tie.
            for (int h = -1; h < TOWER_HEIGHT; h++) {
                int side = towerSide(h);
                if (Math.abs(lat - side) <= 1 && dist <= (h < 35 ? 2 : 1))
                    put(deck + h, dist == 2 || lat > side ? POLISHED : GREY);
            }
            if (dist <= 1 && lat <= towerSide(35)) fill(deck + 34, deck + 35, GREY);
            if (dist == 0 && lat == 1) put(deck + TOWER_HEIGHT, RED);
            if (dist <= 1) return;
        }
        if (lat < 1 || lat > 6) return;
        // The two fans mirror each other. Clip the exact line against a column's half-cell
        // boundaries rather than sampling once per metre (steep inner stays would break apart).
        int reach = span.pierAlong(0) - 1;
        int stays = Math.max(3, Math.min(12, reach / 4));
        for (int i = 1; i <= stays; i++) {
            int arm = 5 + (int) Math.round((reach - 5.0) * i / stays);
            if (dist > arm) continue;
            int rise = 35 + 21 * i / stays;
            int lowH = Math.max(2, (int) Math.round(2 + (rise - 2) * (arm - dist - .5) / (arm - 1)));
            int highH = (int) Math.round(2 + (rise - 2) * (arm - dist + .5) / (arm - 1));
            for (int h = lowH; h <= highH; h++) {
                int side = 6 - (int) Math.round((6.0 - towerSide(rise)) * (h - 2) / (rise - 2));
                if (side == lat && get(deck + h) == null) put(deck + h, h == lowH ? BridgeMaterial.bars(facing) : CABLE);
            }
        }
    }

    private static int towerSide(int h) {
        return 7 - (int) Math.round(Math.max(0, h - 8) * 6.0 / (TOWER_HEIGHT - 9));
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
                put(rib, COPPER);
                put(rib - 1, along % 6 == 0 ? WEATHERED : STEEL);
                put(rib - 2, COPPER);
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
                fill(from, to, BridgeMaterial.bars(facing));
            }
        }
        if (lat < 2 && end % 12 == 0) put(rib - 1, steel ? STEEL : GREY);
    }

    private void masonryArch(TrunkBridgeSpan span, int along, int deck, int water, int lat, int facing) {
        if (lat > 3) return;
        int len = span.length(), left = 0, right = len;
        if (span.pierCount() > 0) {
            int first = span.pierAlong(0), pitch = span.pierPitch();
            int k = Math.floorDiv(along - first, pitch);
            if (k >= 0) left = span.pierAlong(k);
            if (k + 1 < span.pierCount()) right = span.pierAlong(k + 1);
        }
        int d = Math.min(along - left, right - along);
        double radius = Math.max(1, (right - left - 3) * .5);
        double dx = Math.min(radius, Math.abs(along - (left + right) * .5));
        int soffit = deck - 3 - (int) Math.round(radius - Math.sqrt(radius * radius - dx * dx));
        int bottom = Math.max(water + 2, soffit);
        if (bottom > deck - 1) return;
        // Recess the spandrel by one, with both the extrados and the intrados projecting.
        // The narrow window through each pier head is real air, seen from either side.
        for (int y = bottom; y < deck - 1; y++) {
            if (d == 0 && along != 0 && along != len && y >= deck - 8 && y <= deck - 4) continue;
            if (y == soffit) put(y, lat == 3 || dx < 2 ? POLISHED :
                    corbel(facing + (along - left < right - along ? 2 : 0)));
            else if (y == soffit + 1) put(y, MASONRY);
            else if (y == soffit + 2) put(y, lat == 3 ? POLISHED : TUFF);
            else if (lat <= 2) put(y, d == 1 ? POLISHED : MASONRY);
        }
        put(deck - 1, POLISHED);
    }

    private void warren(TrunkBridgeSpan span, int along, int deck, int lat, int facing) {
        if (lat > 4) return;
        int len = Math.max(1, span.length());
        int panels = 2 * Math.max(1, (int) Math.round(len / 14.0));
        double u = (double) along * panels / len;
        int k = (int) Math.floor(u);
        double ramp = (k & 1) == 0 ? u - k : 1 - (u - k);
        int height = 1 + (int) Math.round(9 * ramp);
        boolean joint = Math.abs(u - Math.rint(u)) <= 1.01 * panels / len;
        boolean upper = ((int) Math.round(u) & 1) != 0;
        boolean portal = Math.abs(u - Math.rint(u)) <= .51 * panels / len && upper;
        if (portal) put(deck + 10, STEEL);
        if (lat != 4) {
            if (lat == 3 || joint) put(deck - 1, STEEL);
            if (lat == 0) put(deck + 8, BridgeMaterial.bars(facing));
            if (portal && lat == 0) put(deck + 9, BARS);
            return;
        }
        fill(deck - 1, deck + 1, joint && !upper ? COPPER : STEEL);
        if (along >= len / panels && len - along >= len / panels)
            put(deck + 10, joint && upper ? COPPER : STEEL);
        fill(deck + Math.max(2, height - 1), deck + Math.min(9, height + 1), BridgeMaterial.bars(facing));
        if (joint) {
            if (upper) fill(deck + 9, deck + 10, portal ? COPPER : WEATHERED);
            else put(deck + 2, WEATHERED);
        }
    }
}
