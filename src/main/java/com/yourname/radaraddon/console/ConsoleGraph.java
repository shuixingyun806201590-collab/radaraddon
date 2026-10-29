package com.yourname.radaraddon.console;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * 线缆图（TK-007 §3.3 / §3.5）：边表 + 拓扑序缓存 + 全量求值。纯 Java，不碰世界（世界经 {@link ConsoleGraphHost}）。
 * <ul>
 *   <li>节点 = 部件实例（面板偏移 + 左下格）；核心端口座不是节点：核心 OUT 是源、核心 IN 是汇，
 *       所以"核心 OUT → 部件 → 核心 IN"不算环（登记在 TK-007 §13）。环只可能经接线端子链形成，接线时 DFS 拒绝。</li>
 *   <li>扇入 1 / 扇出 8 / 类型严格相等 / 192 上限 / 同一对端口幂等。</li>
 *   <li>求值每 tick 全量：按"源节点拓扑序 + 插入序"处理每条线，确定性；图变化才重算顺序。
 *       E 类型按源端口上升沿出 1 tick 脉冲（同一源的扇出共享同一次判定）。</li>
 *   <li>线程：只在服务端主线程调用（不变量 5）；客户端只持有边表用于渲染。</li>
 * </ul>
 */
public final class ConsoleGraph {

    public static final int MAX_CABLES = 192;
    public static final int MAX_FANOUT = 8;
    public static final int MAX_FANIN = 1;

    private final List<ConsoleCable> cables = new ArrayList<>();
    /** 求值顺序（cables 下标）；图变化后重算 */
    private int[] order = new int[0];
    private boolean orderDirty = true;
    /** 成环 / 坏存档里无法排序的线（求值时删除） */
    private final Set<Integer> unordered = new HashSet<>();
    private int version;

    /** E 源端口上一 tick 的电平（上升沿检测） */
    private final Map<ConsoleCableEnd, Double> prevLevel = new HashMap<>();
    private final Map<ConsoleCableEnd, Double> nowLevel = new HashMap<>();
    private final ConsoleCoreInputs inputs = new ConsoleCoreInputs();
    private final double[] prevCoreIn = new double[ConsoleCorePorts.CODES];
    private boolean primed;

    public ConsoleGraph() {
        java.util.Arrays.fill(prevCoreIn, Double.NaN);
    }

    // ------------------------------------------------------------------ 查询

    public int size() {
        return cables.size();
    }

    public boolean isEmpty() {
        return cables.isEmpty();
    }

    public List<ConsoleCable> cables() {
        return Collections.unmodifiableList(cables);
    }

    /** 每次增删 +1（客户端据此重建顶点缓存）。 */
    public int version() {
        return version;
    }

    /** 最近一次 {@link #evaluate} 的核心 IN 端口值。 */
    public ConsoleCoreInputs inputs() {
        return inputs;
    }

    public int fanOut(ConsoleCableEnd out) {
        int n = 0;
        for (ConsoleCable c : cables) if (c.out().equals(out)) n++;
        return n;
    }

    @Nullable
    public ConsoleCable inbound(ConsoleCableEnd in) {
        for (ConsoleCable c : cables) if (c.in().equals(in)) return c;
        return null;
    }

    public boolean contains(ConsoleCableEnd out, ConsoleCableEnd in) {
        for (ConsoleCable c : cables) if (c.out().equals(out) && c.in().equals(in)) return true;
        return false;
    }

    public List<ConsoleCable> touching(ConsoleCableEnd end) {
        List<ConsoleCable> out = new ArrayList<>();
        for (ConsoleCable c : cables) if (c.touches(end)) out.add(c);
        return out;
    }

    // ------------------------------------------------------------------ 接线（TK-007 §3.3）

    /**
     * 两端口顺序不限（先点的可以是 IN）。返回 {@link ConsoleFeedbackPacket} 码：
     * {@code CONNECTED} 新建、{@code EXISTS} 已有（幂等）、否则错误码，图不变。
     * 同台 / 通电 / 端口存在由调用方（{@code ConsoleCables}）先判。
     */
    public int connect(ConsolePort a, ConsolePort b) {
        if (a == null || b == null) return ConsoleFeedbackPacket.NO_PORT;
        if (a.output() == b.output()) return ConsoleFeedbackPacket.DIR_MISMATCH;
        ConsolePort out = a.output() ? a : b;
        ConsolePort in = a.output() ? b : a;
        if (out.type() != in.type() || !ConsoleSignal.connectable(out.type())) return ConsoleFeedbackPacket.TYPE_MISMATCH;
        if (out.end().equals(in.end())) return ConsoleFeedbackPacket.CYCLE;
        if (contains(out.end(), in.end())) return ConsoleFeedbackPacket.EXISTS;
        if (inbound(in.end()) != null) return ConsoleFeedbackPacket.FANIN_FULL;
        if (fanOut(out.end()) >= MAX_FANOUT) return ConsoleFeedbackPacket.FANOUT_FULL;
        if (cables.size() >= MAX_CABLES) return ConsoleFeedbackPacket.LIMIT;
        if (wouldCycle(out.end(), in.end())) return ConsoleFeedbackPacket.CYCLE;
        cables.add(new ConsoleCable(out.end(), in.end(), out.type()));
        changed();
        return ConsoleFeedbackPacket.CONNECTED;
    }

    /** 加边 out→in 后是否成环（只看部件节点；核心端是源/汇）。 */
    public boolean wouldCycle(ConsoleCableEnd out, ConsoleCableEnd in) {
        if (out.core() || in.core()) return false;
        if (out.sameOwner(in)) return true;
        Map<Long, List<Long>> adj = adjacency();
        long target = out.ownerKey();
        ArrayDeque<Long> stack = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        stack.push(in.ownerKey());
        while (!stack.isEmpty()) {
            long n = stack.pop();
            if (n == target) return true;
            if (!seen.add(n)) continue;
            for (long m : adj.getOrDefault(n, Collections.emptyList())) stack.push(m);
        }
        return false;
    }

    public boolean remove(ConsoleCable cable) {
        boolean r = cables.remove(cable);
        if (r) changed();
        return r;
    }

    /** 删掉端点正好是这个端口的所有线。 */
    public List<ConsoleCable> removePort(ConsoleCableEnd end) {
        return removeIf(c -> c.touches(end));
    }

    /** 删掉落在这个部件（任意端口）上的所有线。 */
    public List<ConsoleCable> removeOwner(ConsoleCableEnd owner) {
        return removeIf(c -> c.touchesOwner(owner));
    }

    /** 拆面板（TK-007 1.5）：端点在该面板的线全删。 */
    public List<ConsoleCable> removePanel(int dx, int dy, int dz) {
        return removeIf(c -> c.touchesPanel(dx, dy, dz));
    }

    public List<ConsoleCable> removeIf(Predicate<ConsoleCable> pred) {
        List<ConsoleCable> gone = new ArrayList<>();
        for (int i = cables.size() - 1; i >= 0; i--) {
            if (pred.test(cables.get(i))) gone.add(0, cables.remove(i));
        }
        if (!gone.isEmpty()) changed();
        return gone;
    }

    public void clear() {
        if (cables.isEmpty()) return;
        cables.clear();
        changed();
    }

    /** 客户端整体替换（包 3）。 */
    public void replaceAll(List<ConsoleCable> fresh) {
        cables.clear();
        if (fresh != null) for (ConsoleCable c : fresh) if (c != null && cables.size() < MAX_CABLES) cables.add(c);
        changed();
    }

    private void changed() {
        orderDirty = true;
        version++;
        prevLevel.keySet().removeIf(e -> fanOut(e) == 0);
    }

    // ------------------------------------------------------------------ 拓扑序（图变才重算）

    private Map<Long, List<Long>> adjacency() {
        Map<Long, List<Long>> adj = new LinkedHashMap<>();
        for (ConsoleCable c : cables) {
            if (c.out().core() || c.in().core()) continue;
            adj.computeIfAbsent(c.out().ownerKey(), k -> new ArrayList<>()).add(c.in().ownerKey());
        }
        return adj;
    }

    /** 求值顺序：核心源线先（插入序），其余按源节点拓扑序、同节点按插入序。成环的线进 {@link #unordered}。 */
    public int[] order() {
        if (!orderDirty) return order;
        unordered.clear();
        // 节点首次出现序（确定性 tie-break）
        Map<Long, Integer> first = new LinkedHashMap<>();
        for (ConsoleCable c : cables) {
            if (!c.out().core()) first.putIfAbsent(c.out().ownerKey(), first.size());
            if (!c.in().core()) first.putIfAbsent(c.in().ownerKey(), first.size());
        }
        Map<Long, List<Long>> adj = adjacency();
        Map<Long, Integer> indeg = new HashMap<>();
        for (long n : first.keySet()) indeg.put(n, 0);
        for (List<Long> outs : adj.values()) for (long m : outs) indeg.merge(m, 1, Integer::sum);
        // Kahn：每轮取入度 0 里首次出现序最小的
        Map<Long, Integer> topo = new HashMap<>();
        List<Long> ready = new ArrayList<>();
        for (long n : first.keySet()) if (indeg.get(n) == 0) ready.add(n);
        int idx = 0;
        while (!ready.isEmpty()) {
            long best = ready.get(0);
            for (long n : ready) if (first.get(n) < first.get(best)) best = n;
            ready.remove(best);
            topo.put(best, idx++);
            for (long m : adj.getOrDefault(best, Collections.emptyList())) {
                int d = indeg.merge(m, -1, Integer::sum);
                if (d == 0) ready.add(m);
            }
        }
        List<int[]> keyed = new ArrayList<>();
        for (int i = 0; i < cables.size(); i++) {
            ConsoleCable c = cables.get(i);
            int src = c.out().core() ? -1 : topo.getOrDefault(c.out().ownerKey(), Integer.MAX_VALUE);
            int dst = c.in().core() ? -1 : topo.getOrDefault(c.in().ownerKey(), Integer.MAX_VALUE);
            if (src == Integer.MAX_VALUE || dst == Integer.MAX_VALUE) {
                unordered.add(i);
                continue;
            }
            keyed.add(new int[]{src, i});
        }
        keyed.sort((x, y) -> x[0] != y[0] ? Integer.compare(x[0], y[0]) : Integer.compare(x[1], y[1]));
        order = new int[keyed.size()];
        for (int i = 0; i < keyed.size(); i++) order[i] = keyed.get(i)[1];
        orderDirty = false;
        return order;
    }

    // ------------------------------------------------------------------ 全量求值（TK-007 §3.5 第 2 步）

    /**
     * 服务端主线程每 tick 一次。坏线（端口没了 / 类型变了 / 成环）当场删除并回调 {@link ConsoleGraphHost#dropped}；
     * 面板区块未加载的线跳过不删。返回核心 IN 端口值（未接线 = 默认）。
     */
    public ConsoleCoreInputs evaluate(ConsoleGraphHost host) {
        int[] ord = order();
        inputs.reset();
        nowLevel.clear();
        List<ConsoleCable> bad = new ArrayList<>();
        List<String> why = new ArrayList<>();
        for (int i : unordered) {
            bad.add(cables.get(i));
            why.add("cycle");
        }
        for (int i : ord) {
            ConsoleCable c = cables.get(i);
            if (host.unloaded(c.out()) || host.unloaded(c.in())) continue;
            ConsolePort src = resolve(host, c.out(), true, c.type());
            ConsolePort dst = resolve(host, c.in(), false, c.type());
            if (src == null || dst == null) {
                bad.add(c);
                why.add(src == null ? "source port gone" : "sink port gone");
                continue;
            }
            double raw = c.out().core() ? host.coreOut(ConsoleCorePorts.of(c.out())) : host.readPart(c.out(), src);
            double v;
            if (c.type() == ConsoleSignal.E) {
                Double seen = nowLevel.get(c.out());
                if (seen == null) {
                    nowLevel.put(c.out(), raw);
                    seen = raw;
                }
                double prev = prevLevel.getOrDefault(c.out(), 0d);
                v = seen != 0 && prev == 0 ? 1 : 0;
            } else {
                v = dst.clamp(raw);
            }
            if (c.in().core()) {
                int code = c.in().code();
                inputs.values[code] = v;
                inputs.fed[code] = true;
            } else {
                host.writePart(c.in(), dst, v);
            }
        }
        // 上升沿：本 tick 看过的源更新电平；没看过的（线被跳过/删掉）清零，下次再接会重新出脉冲
        prevLevel.clear();
        prevLevel.putAll(nowLevel);
        for (int k = 0; k < ConsoleCorePorts.CODES; k++) {
            ConsoleCorePorts.Spec s = ConsoleCorePorts.byCode(k);
            if (s == null || s.output()) continue;
            double now = inputs.values[k];
            inputs.changed[k] = s.type() == ConsoleSignal.E ? now != 0
                    : (!primed || Double.isNaN(prevCoreIn[k]) || prevCoreIn[k] != now);
            prevCoreIn[k] = now;
        }
        primed = true;
        if (!bad.isEmpty()) {
            for (int i = 0; i < bad.size(); i++) {
                if (cables.remove(bad.get(i))) host.dropped(bad.get(i), why.get(i));
            }
            changed();
        }
        return inputs;
    }

    /** 端点 → 端口；方向 / 类型不再匹配 → null。 */
    @Nullable
    public static ConsolePort resolve(ConsoleGraphHost host, ConsoleCableEnd end, boolean output, ConsoleSignal type) {
        ConsolePort p;
        if (end.core()) {
            ConsoleCorePorts.Spec s = ConsoleCorePorts.of(end);
            p = s == null ? null : s.port();
        } else {
            p = host.partPort(end);
        }
        if (p == null || p.output() != output || p.type() != type) return null;
        return p;
    }

    /** 断线后把输出部件的该 IN 端口写回默认值（未接线的部件不起作用）。 */
    public static void resetInput(ConsoleGraphHost host, ConsoleCable cable) {
        if (cable == null || cable.in().core() || host.unloaded(cable.in())) return;
        ConsolePort p = host.partPort(cable.in());
        if (p != null && !p.output()) host.writePart(cable.in(), p, p.dflt());
    }

    // ------------------------------------------------------------------ NBT / 网络

    public ListTag toNbt() {
        ListTag list = new ListTag();
        for (ConsoleCable c : cables) list.add(c.toNbt());
        return list;
    }

    /** 读档：坏条目丢弃并经 {@code warn} 报告（调用方 warnOnce）；超过上限的丢弃。返回丢弃条数。 */
    public int load(@Nullable ListTag list, @Nullable Consumer<String> warn) {
        cables.clear();
        int dropped = 0;
        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                Tag raw = list.get(i);
                ConsoleCable c = raw instanceof CompoundTag t ? ConsoleCable.fromNbt(t) : null;
                if (c == null || cables.size() >= MAX_CABLES || contains(c.out(), c.in())
                        || inbound(c.in()) != null || fanOut(c.out()) >= MAX_FANOUT) {
                    dropped++;
                    if (warn != null) warn.accept("cable " + i + (c == null ? " malformed" : " violates fan-in/out or limit") + ", dropped");
                    continue;
                }
                cables.add(c);
            }
        }
        changed();
        return dropped;
    }

    public void write(FriendlyByteBuf buf) {
        int n = Math.min(cables.size(), MAX_CABLES);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) cables.get(i).write(buf);
    }

    /** 超过 192 / 非法端点 → {@link IllegalArgumentException}。 */
    public static List<ConsoleCable> read(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_CABLES) throw new IllegalArgumentException("console cable count " + n);
        List<ConsoleCable> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(ConsoleCable.read(buf));
        return out;
    }
}
