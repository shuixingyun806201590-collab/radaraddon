package com.yourname.radaraddon.bench;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PL-008 A0 空战测量（每轮一个）。只在 FIGHT 收数；用全知数据（弹的 target_ship/launch_ship NBT、
 * 损伤事件的来源实体类型），这些只用于测量，不进 AI。
 *
 * <p>数据流（BenchRunner，服务端线程）：发射钩子 → {@link BenchAcmGate} → {@link #noteLaunch}；
 * 每 {@link #SAMPLE_TICKS} 拍：{@link #sampleEngagement} + 对每枚在飞的弹 {@link #sampleMissile}
 * 或 {@link #missileGone}，然后 {@link #step}（按到达顺序结算排队的损伤/损失，再给结束满
 * {@link #GRACE_TICKS} 拍的弹定"生还"）；轮末 {@link #endRound}。
 *
 * <p>口径：
 * <ul>
 *   <li>aamLaunched：本队基准船打出的空空弹实体数。</li>
 *   <li>aamHits：至少伤到一条敌方基准船的本队空空弹枚数（一枚只算一次）。</li>
 *   <li>aamFratricide：至少伤到一条己方基准船的本队空空弹枚数。</li>
 *   <li>aamKills：击落敌机、且该船最后一次受伤来自本队空空弹的次数。</li>
 *   <li>inboundEvents：瞄着本队某架（弹的 target_ship）且离它 ≤ {@link #INBOUND_RANGE} 格的敌弹枚数。</li>
 *   <li>inboundSurvived：其中已结束（从世界消失）、没伤到本队任何船、且结束前被瞄的那架没先损失的枚数。
 *       轮末仍在飞的不算。</li>
 *   <li>killedByAam/Gun/Other：本队损失按该船最后一次受伤（{@link #KILL_WINDOW} 拍内，不含 SINK）的武器大类分；
 *       没有就算 Other。</li>
 *   <li>gunHits：本队机炮（{@link BenchAcmWeapon#GUN}）打到敌方基准船的损伤条数；友伤、空来源 hitscan、空空弹都不算。
 *       训练适应度用，不进锁死的 -acm.csv。</li>
 *   <li>firstShotTick：FIGHT 内本队第一枚空空弹的拍数，没有为 -1。</li>
 *   <li>engagementTicks：本队有船与敌船相距 ≤ {@link #ENGAGE_RANGE} 格的拍数（按采样间隔计）。</li>
 *   <li>meanLaunchRange：发射点到目标船的平均距离（目标在发射当拍采样），没有为 -1。</li>
 * </ul>
 */
public final class BenchAcmTally {
    public static final int SAMPLE_TICKS = 5;
    public static final double INBOUND_RANGE = 1500.0;
    public static final double ENGAGE_RANGE = 3000.0;
    /** 弹消失后等这么多拍再定生还；损伤与弹对号时，结束拍与事件拍相差不超过它。 */
    public static final int GRACE_TICKS = 20;
    /** 击落归因：损失前这么多拍内的最后一次受伤才算数（同 ShipDamageLedger.ATTACKER_WINDOW）。 */
    public static final int KILL_WINDOW = 600;

    private static final int BLUE = 0;
    private static final int RED = 1;

    private boolean fighting;
    private int fightTick;
    private final Map<Long, String> teamOf = new HashMap<>();
    private final Map<String, BenchAcmMissile> missiles = new LinkedHashMap<>();
    private final Set<String> knownAamTypes = new HashSet<>();
    private final List<BenchAcmEvent> pending = new ArrayList<>();
    private final Set<Long> lost = new HashSet<>();
    private final Map<Long, Integer> lostTick = new HashMap<>();
    private final Map<Long, String> lastCls = new HashMap<>();
    private final Map<Long, Integer> lastTick = new HashMap<>();
    private final Map<Long, String> lastCredit = new HashMap<>();

    private final int[] launched = new int[2];
    private final int[] hits = new int[2];
    private final int[] kills = new int[2];
    private final int[] fratricide = new int[2];
    private final int[] inbound = new int[2];
    private final int[] survived = new int[2];
    private final int[] killedAam = new int[2];
    private final int[] killedGun = new int[2];
    private final int[] killedOther = new int[2];
    private final int[] gunHits = new int[2];
    private final int[] firstShot = {-1, -1};
    private final int[] engage = new int[2];
    private final double[] rangeSum = new double[2];
    private final int[] rangeN = new int[2];
    /** Loaded AAM racks at FIGHT start (team sum). */
    private final int[] ammoStart = new int[2];
    private int unmatchedAamDamage;

    public void bind(long shipId, String team) {
        if (shipId <= 0L || team == null) return;
        teamOf.put(shipId, team);
    }

    /** Add starting AAM racks for a team (call at FIGHT start, once per ship). */
    public void addAmmoStart(String team, int count) {
        int s = idx(team);
        if (s < 0 || count <= 0) return;
        ammoStart[s] += count;
    }

    public void setFighting(boolean on) {
        this.fighting = on;
    }

    public boolean fighting() {
        return fighting;
    }

    public void setFightTick(int tick) {
        this.fightTick = tick;
    }

    public String teamOf(long shipId) {
        return teamOf.get(shipId);
    }

    /** 收一枚弹。FIGHT 外、发射船不是本轮蓝/红基准船、同一枚重复 → 不收。返回是否收下。 */
    public boolean noteLaunch(BenchAcmLaunch l) {
        if (!fighting || l == null || l.missileId() == null) return false;
        String side = teamOf.get(l.launcherShip());
        int s = idx(side);
        if (s < 0 || missiles.containsKey(l.missileId())) return false;
        missiles.put(l.missileId(), new BenchAcmMissile(l.missileId(), l.launcherShip(), side, l.entityType(),
                l.x(), l.y(), l.z(), fightTick, l.targetShip()));
        launched[s]++;
        if (firstShot[s] < 0) firstShot[s] = fightTick;
        if (l.entityType() != null && !l.entityType().isEmpty()) knownAamTypes.add(l.entityType());
        return true;
    }

    public boolean tracking(String missileId) {
        return missiles.containsKey(missileId);
    }

    /** 还在飞（没判消失）的弹 id，按发射顺序。 */
    public List<String> activeMissiles() {
        List<String> out = new ArrayList<>();
        for (BenchAcmMissile m : missiles.values()) if (!m.ended) out.add(m.id);
        return out;
    }

    public long targetOf(String missileId) {
        BenchAcmMissile m = missiles.get(missileId);
        return m == null ? 0L : m.target;
    }

    /**
     * 一枚在飞弹的采样。target 为弹当前 NBT 里的 target_ship（0 = 不变）；targetPos 为该目标船的位置，
     * 不是本轮基准船或未加载时传 null。
     */
    public void sampleMissile(String missileId, long target, double mx, double my, double mz, double[] targetPos) {
        if (!fighting) return;
        BenchAcmMissile m = missiles.get(missileId);
        if (m == null || m.ended) return;
        if (target != 0L) m.target = target;
        if (targetPos == null || targetPos.length < 3 || m.target == 0L) return;
        int s = idx(m.side);
        if (m.launchRange < 0.0) {
            m.launchRange = dist(m.lx, m.ly, m.lz, targetPos);
            rangeSum[s] += m.launchRange;
            rangeN[s]++;
        }
        if (m.inboundSide == null) {
            String tSide = teamOf.get(m.target);
            int t = idx(tSide);
            if (t >= 0 && t != s && dist(mx, my, mz, targetPos) <= INBOUND_RANGE) {
                m.inboundSide = tSide;
                m.inboundTarget = m.target;
                inbound[t]++;
            }
        }
    }

    /** 弹已从世界消失（爆炸、自毁、超时、被拦截都算）。 */
    public void missileGone(String missileId) {
        BenchAcmMissile m = missiles.get(missileId);
        if (m == null || m.ended) return;
        m.ended = true;
        m.endTick = fightTick;
    }

    /** livePos：本轮还在的基准船 id → {x,y,z}。ticks：本次采样代表的拍数。 */
    public void sampleEngagement(Map<Long, double[]> livePos, int ticks) {
        if (!fighting || livePos == null || ticks <= 0) return;
        boolean blue = false;
        boolean red = false;
        double r2 = ENGAGE_RANGE * ENGAGE_RANGE;
        for (Map.Entry<Long, double[]> a : livePos.entrySet()) {
            int sa = idx(teamOf.get(a.getKey()));
            if (sa < 0 || a.getValue() == null) continue;
            for (Map.Entry<Long, double[]> b : livePos.entrySet()) {
                int sb = idx(teamOf.get(b.getKey()));
                if (sb < 0 || sb == sa || b.getValue() == null) continue;
                if (dist2(a.getValue(), b.getValue()) <= r2) {
                    if (sa == BLUE) blue = true;
                    else red = true;
                }
            }
        }
        if (blue) engage[BLUE] += ticks;
        if (red) engage[RED] += ticks;
    }

    /** 只排队目标是本轮基准船的 FIGHT 内损伤；SINK 也排（结算时跳过，损失走 {@link #noteLost}）。 */
    public void noteDamage(long targetShipId, long attackerShipId, String sourceType, String kind, double amount) {
        if (!fighting || amount == 0.0 || !teamOf.containsKey(targetShipId)) return;
        pending.add(new BenchAcmEvent(false, targetShipId, attackerShipId, sourceType == null ? "" : sourceType,
                kind == null ? "" : kind, amount, "", fightTick));
    }

    public void noteLost(long targetShipId, long attackerShipId, String reason) {
        if (!fighting || !teamOf.containsKey(targetShipId)) return;
        pending.add(new BenchAcmEvent(true, targetShipId, attackerShipId, "", "", 0.0,
                reason == null ? "" : reason, fightTick));
    }

    /** 每次采样末尾：结算排队事件，再定已满宽限的弹。 */
    public void step() {
        resolvePending();
        finalizeEnded(false);
    }

    /** 轮末（调用前 BenchRunner 已做最后一次弹采样）：停收、结算剩余事件、定全部已结束的弹。 */
    public void endRound() {
        fighting = false;
        resolvePending();
        finalizeEnded(true);
    }

    private void resolvePending() {
        if (pending.isEmpty()) return;
        List<BenchAcmEvent> batch = new ArrayList<>(pending);
        pending.clear();
        for (BenchAcmEvent e : batch) {
            if (e.lost()) applyLost(e);
            else applyDamage(e);
        }
    }

    private void applyDamage(BenchAcmEvent e) {
        if ("SINK".equals(e.kind())) return;
        String cls = BenchAcmWeapon.classify(e.sourceType(), knownAamTypes);
        String credit = teamOf.get(e.attacker());
        if (BenchAcmWeapon.AAM.equals(cls)) {
            BenchAcmMissile m = match(e);
            if (m == null) {
                unmatchedAamDamage++;
            } else {
                credit = m.side;
                m.damaged.add(e.target());
                String tSide = teamOf.get(e.target());
                int s = idx(m.side);
                if (m.side.equals(tSide)) {
                    if (!m.hitFriend) {
                        m.hitFriend = true;
                        fratricide[s]++;
                    }
                } else if (idx(tSide) >= 0 && !m.hitEnemy) {
                    m.hitEnemy = true;
                    hits[s]++;
                }
            }
        } else if (BenchAcmWeapon.GUN.equals(cls)) {
            String tSide = teamOf.get(e.target());
            int s = idx(credit);
            int t = idx(tSide);
            if (s >= 0 && t >= 0 && s != t) gunHits[s]++;
        }
        lastCls.put(e.target(), cls);
        lastTick.put(e.target(), e.tick());
        if (credit == null) lastCredit.remove(e.target());
        else lastCredit.put(e.target(), credit);
    }

    /**
     * 空空弹损伤对号：同实体类型（类型是本轮见过的才要求）、攻击船已知时同发射船，然后依次取
     * (a) 瞄着这条船、已结束、还没伤过它、结束拍最近的；(b) 已伤过它、结束拍在宽限内的（同一次爆炸的后续）；
     * (c) 瞄着别的船、已结束、宽限内的；(d) 瞄着它、还没判消失的（最早发射）。都没有 → null。
     */
    private BenchAcmMissile match(BenchAcmEvent e) {
        boolean typed = knownAamTypes.contains(e.sourceType());
        BenchAcmMissile a = null;
        BenchAcmMissile b = null;
        BenchAcmMissile c = null;
        BenchAcmMissile d = null;
        for (BenchAcmMissile m : missiles.values()) {
            if (typed && !m.entityType.equals(e.sourceType())) continue;
            if (e.attacker() != 0L && m.launcher != e.attacker()) continue;
            boolean onTarget = m.target == e.target();
            boolean already = m.damaged.contains(e.target());
            if (!m.ended) {
                if (onTarget && !already && d == null) d = m;
                continue;
            }
            int gap = Math.abs(m.endTick - e.tick());
            if (gap > GRACE_TICKS) continue;
            if (onTarget && !already) {
                if (a == null || gap < Math.abs(a.endTick - e.tick())) a = m;
            } else if (already) {
                if (b == null || gap < Math.abs(b.endTick - e.tick())) b = m;
            } else {
                if (c == null || gap < Math.abs(c.endTick - e.tick())) c = m;
            }
        }
        if (a != null) return a;
        if (b != null) return b;
        if (c != null) return c;
        return d;
    }

    private void applyLost(BenchAcmEvent e) {
        long t = e.target();
        if (!lost.add(t)) return;
        lostTick.put(t, e.tick());
        if ("DELETED_BY_SHIPYARD".equals(e.reason())) return;
        int ts = idx(teamOf.get(t));
        if (ts < 0) return;
        String cls = lastCls.get(t);
        Integer at = lastTick.get(t);
        if (cls == null || at == null || e.tick() - at > KILL_WINDOW) cls = BenchAcmWeapon.OTHER;
        if (BenchAcmWeapon.AAM.equals(cls)) {
            killedAam[ts]++;
            int cs = idx(lastCredit.get(t));
            if (cs >= 0 && cs != ts) kills[cs]++;
        } else if (BenchAcmWeapon.GUN.equals(cls)) {
            killedGun[ts]++;
        } else {
            killedOther[ts]++;
        }
    }

    private void finalizeEnded(boolean all) {
        for (BenchAcmMissile m : missiles.values()) {
            if (!m.ended || m.finalized) continue;
            if (!all && fightTick - m.endTick < GRACE_TICKS) continue;
            m.finalized = true;
            if (m.inboundSide == null) continue;
            boolean hitSide = false;
            for (Long id : m.damaged) {
                if (m.inboundSide.equals(teamOf.get(id))) {
                    hitSide = true;
                    break;
                }
            }
            Integer tl = lostTick.get(m.inboundTarget);
            boolean targetGoneFirst = tl != null && tl <= m.endTick;
            if (!hitSide && !targetGoneFirst) survived[idx(m.inboundSide)]++;
        }
    }

    private static int idx(String side) {
        if ("blue".equals(side)) return BLUE;
        if ("red".equals(side)) return RED;
        return -1;
    }

    private static double dist(double x, double y, double z, double[] p) {
        double dx = x - p[0];
        double dy = y - p[1];
        double dz = z - p[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double dist2(double[] a, double[] b) {
        double dx = a[0] - b[0];
        double dy = a[1] - b[1];
        double dz = a[2] - b[2];
        return dx * dx + dy * dy + dz * dz;
    }

    private static int side(String s) {
        int i = idx(s);
        if (i < 0) throw new IllegalArgumentException("side must be blue or red: " + s);
        return i;
    }

    public int aamLaunched(String s) { return launched[side(s)]; }
    public int aamHits(String s) { return hits[side(s)]; }
    public int aamKills(String s) { return kills[side(s)]; }
    public int aamFratricide(String s) { return fratricide[side(s)]; }
    public int inboundEvents(String s) { return inbound[side(s)]; }
    public int inboundSurvived(String s) { return survived[side(s)]; }
    public int killedByAam(String s) { return killedAam[side(s)]; }
    public int killedByGun(String s) { return killedGun[side(s)]; }
    public int killedByOther(String s) { return killedOther[side(s)]; }
    /** 本队机炮打到敌方基准船的损伤条数；友伤 / 空来源 hitscan / 空空弹为 0。 */
    public int gunHits(String s) { return gunHits[side(s)]; }
    public int firstShotTick(String s) { return firstShot[side(s)]; }
    public int engagementTicks(String s) { return engage[side(s)]; }
    /** Loaded AAM racks at FIGHT start; 0 if never snapshotted. */
    public int ammoStart(String s) { return ammoStart[side(s)]; }
    /** 没有测到发射距离为 -1。 */
    public double meanLaunchRange(String s) {
        int i = side(s);
        return rangeN[i] == 0 ? -1.0 : rangeSum[i] / rangeN[i];
    }
    /** 汇总诊断：判为空空弹但对不上任何本轮基准弹的损伤条数。 */
    public int unmatchedAamDamage() { return unmatchedAamDamage; }
}
