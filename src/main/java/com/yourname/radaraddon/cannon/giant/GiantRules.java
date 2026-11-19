package com.yourname.radaraddon.cannon.giant;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ROT-2b placement rules of the giant rotary cannon: a line-by-line port of {@code check_build} in
 * {@code art/cbc_rotary_cannon_20261117/build_giant_kit.py} (the messages are the same strings as {@code kit_rules.json};
 * {@code tools/ai/rotary/giant_rules_check.py} compares both on the same builds). No Minecraft types: the world scan
 * ({@link GiantScan}) turns blocks into kinds first.
 * <p>Kinds of gun blocks: receiver_casing, power_input, spine, clamp_spine, barrel_thin / barrel_wide / barrel_large,
 * feeder, magazine, mount_adapter. World blocks (not part of the gun): shaft, cbc_mount, taov_companion.
 */
public final class GiantRules {
    /** Loader length (blocks): z cells 0..3. */
    public static final int RL = 4;
    /** Mount adapter row under the loader; CBC cannon_mount row (CBC assembles the block at mount + 2). */
    public static final int ADAPTER_CY = -2, MOUNT_CY = -4;
    /** Shaft : rotor (8-tooth pinion on the 32-tooth ring gear). */
    public static final int GEAR_RATIO = 4;
    /** Rotor cap (rpm): 8 barrels x 30 rpm = 4 rounds/s (user 11-17: at most about 4 rounds a second; was 45 = 6/s). */
    public static final float ROTOR_MAX_RPM = 30f;

    public static final String CASING = "receiver_casing", INPUT = "power_input", SPINE = "spine", CLAMP = "clamp_spine",
            FEEDER = "feeder", MAGAZINE = "magazine", ADAPTER = "mount_adapter", SHAFT = "shaft", MOUNT = "cbc_mount",
            COMPANION = "taov_companion";

    /** Barrel kinds in order of width: kind, CBCMS name (as in the rules), width in px. */
    public static final String[] BARREL_KINDS = {"barrel_thin", "barrel_wide", "barrel_large"};
    public static final String[] BARREL_NAMES = {"细钢单管炮管", "宽钢单管炮管", "超宽钢单管炮管"};
    public static final int[] BARREL_PX = {6, 8, 10};

    /** The 8 barrel slots around the spine and their angles (deg, from +x toward +y). */
    public static final int[][] SLOTS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    public static final int[] SLOT_DEG = {0, 45, 90, 135, 180, 225, 270, 315};
    public static final int[][] CORNERS = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
    /** Feeder cells (middle of a loader face, layer z 1) and their feed angles (bolts fully back there). */
    public static final GiantCell[] FEED_CELLS = {new GiantCell(2, 0, 1), new GiantCell(0, 2, 1), new GiantCell(-2, 0, 1), new GiantCell(0, -2, 1)};
    public static final int[] FEED_DEG = {0, 90, 180, 270};

    private GiantRules() {}

    public static boolean isBarrel(String kind) {
        return barrelIndex(kind) >= 0;
    }

    public static int barrelIndex(String kind) {
        for (int i = 0; i < BARREL_KINDS.length; i++) if (BARREL_KINDS[i].equals(kind)) return i;
        return -1;
    }

    /** Slot index 0..7 of (cx, cy), or -1. */
    public static int slotIndex(int cx, int cy) {
        for (int i = 0; i < SLOTS.length; i++) if (SLOTS[i][0] == cx && SLOTS[i][1] == cy) return i;
        return -1;
    }

    public static int feedIndex(GiantCell c) {
        for (int i = 0; i < FEED_CELLS.length; i++) if (FEED_CELLS[i].equals(c)) return i;
        return -1;
    }

    static boolean isCorner(int cx, int cy) {
        for (int[] c : CORNERS) if (c[0] == cx && c[1] == cy) return true;
        return false;
    }

    /**
     * @param at    gun blocks by cell (iteration order = message order)
     * @param world shafts / CBC mount / TAOV companion around it
     */
    public static GiantRuleResult check(Map<GiantCell, String> at, Map<GiantCell, String> world) {
        List<String> err = new ArrayList<>(), warn = new ArrayList<>();
        int missing = 0;
        for (int x = -1; x <= 1; x++)
            for (int y = -1; y <= 1; y++)
                for (int z = 0; z < RL; z++) {
                    String t = at.get(new GiantCell(x, y, z));
                    if (!CASING.equals(t) && !INPUT.equals(t)) missing++;
                }
        if (missing > 0) err.add("机匣外壳没放满 3×3×4（还缺 " + missing + " 块），装弹机不成型");
        List<GiantCell> inputs = cellsOf(at, INPUT);
        for (GiantCell c : inputs)
            if (!isCorner(c.cx(), c.cy()) || c.z() != RL - 1)
                err.add("动力输入 " + c.compact() + " 只能放在装弹机最后一层的 4 个角上");
        for (Map.Entry<GiantCell, String> e : world.entrySet()) {
            GiantCell c = e.getKey();
            if (SHAFT.equals(e.getValue()) && c.z() == RL && Math.abs(c.cx()) <= 1 && Math.abs(c.cy()) <= 1
                    && !INPUT.equals(at.get(new GiantCell(c.cx(), c.cy(), RL - 1))))
                warn.add("传动轴 " + c.text() + " 接不上：后板上只有动力输入（后层四个角）有轴口");
        }
        List<GiantCell> adapters = cellsOf(at, ADAPTER);
        for (GiantCell c : adapters)
            if (c.cx() != 0 || c.cy() != ADAPTER_CY || c.z() < 0 || c.z() >= RL)
                err.add("炮座接口 " + c.text() + " 要挂在装弹机底面正中那一列下面：(0," + ADAPTER_CY + ",z)，z = 0.." + (RL - 1));
        if (adapters.size() > 1)
            err.add("只能有一个炮座接口（现在 " + adapters.size() + " 个）：CBC 炮座只拿它上面第 2 格当俯仰中心");
        List<GiantCell> mounts = cellsOf(world, MOUNT);
        if (!mounts.isEmpty()) {
            GiantCell mz = mounts.get(0);
            if (mounts.size() > 1) err.add("一门炮只能装在一个 CBC 火炮底座上");
            if (adapters.isEmpty())
                err.add("装 CBC 火炮底座要先在装弹机底面正中下面放炮座接口 (0," + ADAPTER_CY + ",z)，底座放在接口正下方两格");
            else if (!mz.equals(new GiantCell(0, MOUNT_CY, adapters.get(0).z())))
                err.add("CBC 火炮底座 " + mz.text() + " 要在炮座接口正下方两格 " + new GiantCell(0, MOUNT_CY, adapters.get(0).z()).text()
                        + "：CBC 只收底座上方第 2 格的方块");
            GiantCell gap = mz.offset(0, 1, 0);
            if (at.containsKey(gap) || world.containsKey(gap))
                err.add("底座和炮座接口之间那一格 " + gap.text() + " 要空着：CBC 自己的转台和叉架在那里");
            for (Map.Entry<GiantCell, String> e : world.entrySet()) {
                GiantCell c = e.getKey();
                if (SHAFT.equals(e.getValue()) && c.z() == RL && Math.abs(c.cx()) <= 1 && Math.abs(c.cy()) <= 1)
                    warn.add("装在炮座上不用接轴（炮是装配体，轴的动力传不进去）；炮一转向就会扫到 " + c.text() + " 的轴，先拆掉");
            }
            for (Map.Entry<GiantCell, String> e : world.entrySet()) {
                GiantCell c = e.getKey();
                if (COMPANION.equals(e.getValue())
                        && !(c.cy() == mz.cy() && Math.abs(c.cx() - mz.cx()) + Math.abs(c.z() - mz.z()) == 1))
                    err.add("TAOV cannon_companion " + c.text() + " 要放在火炮底座旁边同一层（它的左手边对着底座）");
            }
        } else {
            List<GiantCell> driven = new ArrayList<>();
            for (GiantCell c : inputs) if (SHAFT.equals(world.get(new GiantCell(c.cx(), c.cy(), RL)))) driven.add(c);
            if (inputs.isEmpty())
                err.add("单独搭（不上火炮底座）至少要一个动力输入（装弹机最后一层的角上，替换那里的机匣外壳）");
            else if (driven.isEmpty())
                err.add("单独搭要通入传动轴：Create 传动轴放在动力输入正后面那一格，顺着炮管方向插进后板的轴口");
            for (GiantCell c : inputs)
                if (!driven.isEmpty() && !driven.contains(c))
                    warn.add("动力输入 " + c.text2() + " 后面没接轴（这个角不出力，其它角照常带）");
            if (world.containsValue(COMPANION))
                err.add("TAOV cannon_companion 只跟着 CBC 火炮底座走：没有底座就没有结构炮塔");
        }
        List<GiantCell> feeders = cellsOf(at, FEEDER);
        if (feeders.isEmpty()) err.add("需要一个供弹器（装弹机某一面正中、第 2 层）");
        else if (feeders.size() > 1) err.add("只能有一个供弹器（现在 " + feeders.size() + " 个）：闭锁机只在一个方向退到底");
        for (GiantCell c : feeders)
            if (feedIndex(c) < 0)
                err.add("供弹器 " + c.text() + " 要放在装弹机某一面正中、第 2 层（z=1）：那里正对闭锁机退到底时炮弹躺的位置");
        List<GiantCell> mags = cellsOf(at, MAGAZINE);
        for (GiantCell c : mags)                                // behind the loader (z >= RL) the 3x3 is free (user 11-17)
            if (Math.abs(c.cx()) <= 1 && Math.abs(c.cy()) <= 1 && c.z() < RL) err.add("弹药库 " + c.text() + " 压在炮身 / 炮管的 3×3 范围里");
        if (mags.isEmpty()) {
            warn.add("没有弹药库：只能手动或用动力臂往供弹器里放炮弹");
        } else if (feeders.size() == 1 && feedIndex(feeders.get(0)) >= 0) {
            Set<GiantCell> seen = connectedMagazine(mags, feeders.get(0));
            if (seen.isEmpty()) err.add("弹药库要贴着供弹器（外面、两边、前后哪面都行），再一块挨一块连过去");
            else if (seen.size() < mags.size()) err.add("有 " + (mags.size() - seen.size()) + " 块弹药库没和供弹器连在一起");
        }
        int n = spineLength(at);
        List<int[]> cols = new ArrayList<>();                 // slot index, barrel index
        for (Map.Entry<GiantCell, String> e : at.entrySet()) {
            GiantCell c = e.getKey();
            int kind = barrelIndex(e.getValue());
            if (kind < 0) continue;
            int slot = slotIndex(c.cx(), c.cy());
            if (c.z() > -1 || slot < 0) {
                err.add("炮管 " + c.compact() + " 只能放在机匣前方、主轴周围 8 个槽位");
                continue;
            }
            if (-c.z() > n) err.add("炮管 " + c.compact2() + " 第 " + (-c.z()) + " 节超出主轴（主轴只有 " + n + " 节）");
            int behind = barrelIndex(at.get(c.offset(0, 0, 1)));
            if (c.z() < -1 && behind < 0) err.add("炮管 " + c.compact2() + " 第 " + (-c.z()) + " 节和后面不连续");
            else if (c.z() < -1 && behind != kind)
                err.add("炮管 " + c.compact2() + " 一列要同一种粗细（第 " + (-c.z()) + " 节是" + BARREL_NAMES[kind] + "，后一节是"
                        + BARREL_NAMES[behind] + "）");
            if (c.z() == -1) cols.add(new int[]{slot, kind});
        }
        if (cols.size() < 2) err.add("至少 2 列炮管");
        double lx = 0, ly = 0;
        Set<Integer> widths = new HashSet<>();
        for (int[] col : cols) {
            double a = Math.toRadians(SLOT_DEG[col[0]]);
            lx += Math.cos(a);
            ly += Math.sin(a);
            widths.add(col[1]);
        }
        if (Math.hypot(lx, ly) > .01) warn.add("炮管分布不对称：转子偏重");
        if (widths.size() > 1) warn.add("各列炮管粗细不同");
        int run = 0;
        for (int i = 1; i <= n; i++) {
            run = CLAMP.equals(at.get(new GiantCell(0, 0, -i))) ? 0 : run + 1;
            if (run > 3) {
                warn.add("第 " + (i - 3) + "–" + i + " 节连续 4 节没有管箍（散布变大）");
                break;
            }
        }
        return new GiantRuleResult(err, warn);
    }

    /** Spine sections in front of the loader (spine or clamp spine, continuous from z -1). */
    public static int spineLength(Map<GiantCell, String> at) {
        int n = 0;
        while (true) {
            String t = at.get(new GiantCell(0, 0, -n - 1));
            if (!SPINE.equals(t) && !CLAMP.equals(t)) return n;
            n++;
        }
    }

    /** Magazine cells connected (face to face) to the feeder. */
    public static Set<GiantCell> connectedMagazine(List<GiantCell> mags, GiantCell feeder) {
        Set<GiantCell> seen = new LinkedHashSet<>();
        ArrayDeque<GiantCell> todo = new ArrayDeque<>();
        for (GiantCell c : mags) if (c.manhattan(feeder) == 1) todo.add(c);
        while (!todo.isEmpty()) {
            GiantCell c = todo.pop();
            if (!seen.add(c)) continue;
            for (GiantCell q : mags) if (q.manhattan(c) == 1 && !seen.contains(q)) todo.add(q);
        }
        return seen;
    }

    static List<GiantCell> cellsOf(Map<GiantCell, String> m, String kind) {
        List<GiantCell> out = new ArrayList<>();
        for (Map.Entry<GiantCell, String> e : m.entrySet()) if (kind.equals(e.getValue())) out.add(e.getKey());
        return out;
    }

    /** Convenience for tests: a mutable ordered map. */
    public static Map<GiantCell, String> map() {
        return new LinkedHashMap<>();
    }
}
