package com.yourname.radaraddon.cannon.giant;

import com.simibubi.create.content.kinetics.base.IRotate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ROT-2b: reads the blocks around a gun part into {@link GiantRules} kinds and runs the rules. Finds the 3x3x4 loader,
 * its axis (the 4-long side, horizontal) and which end is the muzzle end (the one with a spine in front of its centre;
 * without a spine, the power inputs' rear faces say which end is the back). Only reads loaded chunks.
 * Top-level class (called from block placement / server tick).
 */
public final class GiantScan {
    static final int MAX_SEARCH = 600, MAX_SPINE = 64, MAX_MAGAZINE = 128;

    private GiantScan() {}

    @Nullable
    static String kindOf(BlockState st) {
        Block b = st.getBlock();
        if (b == GiantRegistry.CASING.get()) return GiantRules.CASING;
        if (b == GiantRegistry.DRIVE.get()) return GiantRules.INPUT;
        if (b == GiantRegistry.SPINE.get()) return GiantRules.SPINE;
        if (b == GiantRegistry.CLAMP_SPINE.get()) return GiantRules.CLAMP;
        if (b == GiantRegistry.FEEDER.get()) return GiantRules.FEEDER;
        if (b == GiantRegistry.ADAPTER.get()) return GiantRules.ADAPTER;
        if (b == GiantRegistry.AMMO_BOX.get()) return GiantRules.MAGAZINE;
        int k = GiantIds.barrelKind(st);
        return k >= 0 ? GiantRules.BARREL_KINDS[k] : null;
    }

    static boolean isLoader(String kind) {
        return GiantRules.CASING.equals(kind) || GiantRules.INPUT.equals(kind);
    }

    @Nullable
    static String kindAt(Level level, BlockPos p) {
        return level.isLoaded(p) ? kindOf(level.getBlockState(p)) : null;
    }

    /** null when start is not near any loader block. */
    @Nullable
    public static GiantScanResult scan(Level level, BlockPos start) {
        BlockPos seed = findLoader(level, start);
        if (seed == null) return null;
        List<BlockPos> loader = new ArrayList<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(seed));
        Set<BlockPos> seen = new HashSet<>();
        while (!todo.isEmpty() && loader.size() < 80) {
            BlockPos p = todo.pop();
            if (!seen.add(p) || !isLoader(kindAt(level, p))) continue;
            loader.add(p);
            for (Direction d : Direction.values()) todo.add(p.relative(d));
        }
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (BlockPos p : loader) {
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        int dx = x1 - x0 + 1, dy = y1 - y0 + 1, dz = z1 - z0 + 1;
        boolean fits = dy <= 3 && (dx <= 3 && dz <= 4 || dx <= 4 && dz <= 3);
        boolean box = loader.size() == 36 && dy == 3 && (dx == 3 && dz == 4 || dx == 4 && dz == 3);
        if (!box) {
            String why = fits ? "机匣外壳没放满 3×3×4（还缺 " + (36 - loader.size()) + " 块），装弹机不成型"
                    : "装弹机要正好 3×3×4（现在 " + dx + "×" + dy + "×" + dz + "）";
            return failed(why);
        }
        Direction.Axis axis = dz == 4 ? Direction.Axis.Z : Direction.Axis.X;
        int cxw = x0 + 1, cyw = y0 + 1, czw = z0 + 1;
        BlockPos lowEnd = axis == Direction.Axis.Z ? new BlockPos(cxw, cyw, z0) : new BlockPos(x0, cyw, czw);
        BlockPos highEnd = axis == Direction.Axis.Z ? new BlockPos(cxw, cyw, z1) : new BlockPos(x1, cyw, czw);
        Direction lowOut = axis == Direction.Axis.Z ? Direction.NORTH : Direction.WEST;
        boolean spineLow = isSpine(kindAt(level, lowEnd.relative(lowOut))), spineHigh = isSpine(kindAt(level, highEnd.relative(lowOut.getOpposite())));
        Direction forward;
        if (spineLow && spineHigh) return failed("装弹机两端都有主轴：只能一端有（那一端是炮口）");
        else if (spineLow) forward = lowOut;
        else if (spineHigh) forward = lowOut.getOpposite();
        else {
            forward = null;
            for (BlockPos p : loader) {
                BlockState st = level.getBlockState(p);
                if (st.getBlock() == GiantRegistry.DRIVE.get()) {
                    Direction f = st.getValue(BlockStateProperties.HORIZONTAL_FACING);
                    if (f.getAxis() == axis) forward = f.getOpposite();
                    break;
                }
            }
            if (forward == null) return failed("在装弹机一端的正中放一节主轴（决定炮口朝哪边）");
        }
        GiantFrame frame = new GiantFrame(forward == lowOut ? lowEnd : highEnd, forward);
        return read(level, frame);
    }

    static boolean isSpine(@Nullable String k) {
        return GiantRules.SPINE.equals(k) || GiantRules.CLAMP.equals(k);
    }

    static GiantScanResult failed(String why) {
        return new GiantScanResult(null, GiantRules.map(), GiantRules.map(), new GiantRuleResult(List.of(why), List.of()), null);
    }

    @Nullable
    static BlockPos findLoader(Level level, BlockPos start) {
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(start));
        Set<BlockPos> seen = new HashSet<>();
        while (!todo.isEmpty() && seen.size() < MAX_SEARCH) {
            BlockPos p = todo.pop();
            if (!seen.add(p)) continue;
            String k = kindAt(level, p);
            if (k == null && !p.equals(start)) continue;
            if (isLoader(k)) return p;
            for (Direction d : Direction.values()) todo.add(p.relative(d));
            if (k != null && GiantRules.isBarrel(k))                 // diagonal barrel slots touch only other barrels
                for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) {
                    todo.add(p.offset(a, b, 0));
                    todo.add(p.offset(0, a, b));
                    todo.add(p.offset(a, 0, b));
                }
        }
        return null;
    }

    /** Fills the rule maps for a gun with this frame and checks them. */
    static GiantScanResult read(Level level, GiantFrame f) {
        Map<GiantCell, String> at = GiantRules.map(), world = GiantRules.map();
        for (int z = 0; z < GiantRules.RL; z++)
            for (int x = -1; x <= 1; x++)
                for (int y = -1; y <= 1; y++) put(at, level, f, new GiantCell(x, y, z), true);
        int n = 0;
        while (n < MAX_SPINE && isSpine(kindAt(level, f.pos(0, 0, -n - 1)))) {
            put(at, level, f, new GiantCell(0, 0, -n - 1), true);
            n++;
        }
        for (int z = -1; z >= -(n + 2); z--)
            for (int[] s : GiantRules.SLOTS) {
                GiantCell c = new GiantCell(s[0], s[1], z);
                String k = kindAt(level, f.pos(c));
                if (k != null && GiantRules.isBarrel(k)) at.put(c, k);
            }
        List<GiantCell> feeders = new ArrayList<>();
        for (int z = 0; z < GiantRules.RL; z++)
            for (int i = -1; i <= 1; i++)
                for (GiantCell c : new GiantCell[]{new GiantCell(2, i, z), new GiantCell(-2, i, z), new GiantCell(i, 2, z), new GiantCell(i, -2, z)})
                    if (GiantRules.FEEDER.equals(kindAt(level, f.pos(c)))) {
                        at.put(c, GiantRules.FEEDER);
                        feeders.add(c);
                    }
        ArrayDeque<GiantCell> todo = new ArrayDeque<>();
        for (GiantCell c : feeders)
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) todo.add(c.offset(d[0], d[1], d[2]));
        int mags = 0;
        while (!todo.isEmpty() && mags < MAX_MAGAZINE) {
            GiantCell c = todo.pop();
            if (at.containsKey(c) || !GiantRules.MAGAZINE.equals(kindAt(level, f.pos(c)))) continue;
            at.put(c, GiantRules.MAGAZINE);
            mags++;
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) todo.add(c.offset(d[0], d[1], d[2]));
        }
        for (int z = 0; z < GiantRules.RL; z++) {
            GiantCell a = new GiantCell(0, GiantRules.ADAPTER_CY, z);
            if (GiantRules.ADAPTER.equals(kindAt(level, f.pos(a)))) at.put(a, GiantRules.ADAPTER);
            GiantCell m = new GiantCell(0, GiantRules.MOUNT_CY, z);
            BlockPos mp = f.pos(m);
            if (level.isLoaded(mp) && GiantIds.isCbcMount(level.getBlockState(mp))) {
                world.put(m, GiantRules.MOUNT);
                GiantCell gap = m.offset(0, 1, 0);
                BlockPos gp = f.pos(gap);
                if (!at.containsKey(gap) && level.isLoaded(gp) && !level.getBlockState(gp).isAir()) world.put(gap, "occupied");
            }
        }
        for (int x = -1; x <= 1; x++)
            for (int y = -1; y <= 1; y++) {
                GiantCell c = new GiantCell(x, y, GiantRules.RL);
                BlockPos p = f.pos(c);
                if (!level.isLoaded(p)) continue;
                BlockState st = level.getBlockState(p);
                if (st.getBlock() instanceof IRotate r && r.hasShaftTowards(level, p, st, f.forward())) world.put(c, GiantRules.SHAFT);
            }
        GiantRuleResult rules = GiantRules.check(at, world);
        return new GiantScanResult(f, at, world, rules, rules.ok() ? layout(level, f, at, world, n) : null);
    }

    static void put(Map<GiantCell, String> at, Level level, GiantFrame f, GiantCell c, boolean any) {
        String k = kindAt(level, f.pos(c));
        if (k != null) at.put(c, k);
    }

    static GiantLayout layout(Level level, GiantFrame f, Map<GiantCell, String> at, Map<GiantCell, String> world, int spine) {
        int feeder = 0, drives = 0, adapterZ = -1;
        long clamps = 0;
        for (Map.Entry<GiantCell, String> e : at.entrySet()) {
            GiantCell c = e.getKey();
            switch (e.getValue()) {
                case GiantRules.FEEDER -> feeder = GiantRules.feedIndex(c);
                case GiantRules.INPUT -> {
                    for (int i = 0; i < GiantRules.CORNERS.length; i++)
                        if (GiantRules.CORNERS[i][0] == c.cx() && GiantRules.CORNERS[i][1] == c.cy()) drives |= 1 << i;
                }
                case GiantRules.ADAPTER -> adapterZ = c.z();
                case GiantRules.CLAMP -> clamps |= 1L << (-c.z() - 1);
                default -> { }
            }
        }
        List<GiantColumn> cols = new ArrayList<>();
        for (int s = 0; s < GiantRules.SLOTS.length; s++) {
            GiantCell first = new GiantCell(GiantRules.SLOTS[s][0], GiantRules.SLOTS[s][1], -1);
            int kind = GiantRules.barrelIndex(at.get(first));
            if (kind < 0) continue;
            int len = 0;
            while (GiantRules.barrelIndex(at.get(first.offset(0, 0, -len))) == kind) len++;
            cols.add(new GiantColumn(s, kind, len, GiantIds.id(level.getBlockState(f.pos(first)).getBlock())));
        }
        return new GiantLayout(f.forward(), feeder, drives, adapterZ, spine, clamps, cols, world.containsValue(GiantRules.MOUNT));
    }
}
