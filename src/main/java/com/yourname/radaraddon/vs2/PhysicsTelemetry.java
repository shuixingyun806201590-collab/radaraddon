package com.yourname.radaraddon.vs2;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * VS2 物理遥测 + 基于公开报告的启发式高危判定。
 *
 * 参考样本（VS2 2.3 / 相关 issue）：
 * - #605 大船碰撞盒靠近互卡 → 提高 lodDetail / 拆船拉开
 * - #1063 / Collision box too big → 异常巨大 AABB → TPS 崩
 * - #473/#909/#1175 Too many physics/game frames → 物理管线过载或崩溃
 * - Wiki：卡世界高度/碰撞盒偏大 → 提高 LOD；Create 用 beta.10 + 0.5.1j
 */
public final class PhysicsTelemetry {

    public static final int STALL_TICKS = 40;
    public static final int PIPELINE_STALL_TICKS = 60;
    public static final double MOVE_EPS = 0.002;
    public static final double HUGE_VOLUME = 80 * 80 * 40;
    public static final double HUGE_MASS = 5_000_000;
    public static final double HUGE_AABB_DIM = 120.0;
    public static final double CLOSE_PAIR_GAP = 8.0;
    public static final double CLOSE_PAIR_MIN_VOL = 2000;

    private static final Map<ResourceKey<Level>, PhysicsTelemetryDim> STATES = new ConcurrentHashMap<>();

    private PhysicsTelemetry() {}

    /** writeUtf 的 max 是 UTF-8 字节数，不能按 Java char 截断（中文会炸包踢人） */
    static String clipUtf(String s, int maxBytes) {
        if (s == null || s.isEmpty()) return "";
        byte[] raw = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (raw.length <= maxBytes) return s;
        int end = s.length();
        while (end > 0) {
            String sub = s.substring(0, end);
            if (sub.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= maxBytes) return sub;
            end--;
        }
        return "";
    }

    static double finite(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }

    static float finiteF(double v) {
        return Double.isFinite(v) ? (float) v : 0f;
    }

    /** Thread CPU sampling for phys-like threads (one-core %). */
    private static final Map<Long, Long> THREAD_CPU_NS = new ConcurrentHashMap<>();
    private static long lastCpuWallNs = 0;

    public static final double MOVE_SPEED_MARK = 0.08; // 超过则记为 everMoved

    public static void tick(ServerLevel level) {
        if (!VS2ReflectionHelper.isVS2Present()) return;
        PhysicsTelemetryDim st = STATES.computeIfAbsent(level.dimension(), k -> new PhysicsTelemetryDim());
        long gt = level.getGameTime();
        Map<Long, PhysicsTelemetryTrack> seen = new ConcurrentHashMap<>();
        int moving = 0;
        int frozenAfterMove = 0;
        int activeShips = 0; // 非停泊
        List<PhysicsTelemetryTrack> list = new ArrayList<>();

        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            if (!VsPhysics.isShipInDimension(level,ship)) continue;
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0) continue;
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
            if (pos == null) continue;

            PhysicsTelemetryTrack t = st.tracks.getOrDefault(id, new PhysicsTelemetryTrack());
            boolean nan = !Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z)
                    || (vel != null && (!Double.isFinite(vel.x) || !Double.isFinite(vel.y) || !Double.isFinite(vel.z)));
            // first sample: no position delta yet, judge by velocity only (counting it as "moved" made every parked
            // ship a HIGH-risk stall 20 s later, the remediation button's first pick; review 10-21)
            double moved = t.lastPos == null ? 0 : t.lastPos.distanceTo(pos);
            double speed = vel == null ? 0 : vel.length();
            boolean still = moved < MOVE_EPS && speed < MOVE_EPS;
            // QoS 软冻结：故意静止，不算 STALL / 管线卡死
            boolean qosSleep = ShipQosManager.isFrozen(id);

            if (qosSleep && still) {
                t.stalledTicks = 0;
                t.movingGrace = 0;
                t.parked = true;
            } else if (!still || speed >= MOVE_SPEED_MARK) {
                t.everMoved = true;
                t.stalledTicks = 0;
                t.movingGrace = 40; // ~2s
                t.parked = false;
                moving++;
                activeShips++;
            } else if (t.everMoved) {
                // 曾运动 → 真正可能冻结
                if (t.movingGrace > 0) {
                    t.movingGrace--;
                    t.stalledTicks = 0;
                    activeShips++;
                } else {
                    t.stalledTicks++;
                    t.parked = false;
                    activeShips++;
                    if (t.stalledTicks >= STALL_TICKS) frozenAfterMove++;
                }
            } else {
                // 从未明显运动：甲板停泊，不算 STALL
                t.stalledTicks = 0;
                t.parked = true;
            }

            t.lastPos = pos;
            t.vel = vel == null ? Vec3.ZERO : vel;
            t.mass = VS2ReflectionHelper.getMass(ship);
            AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
            t.aabb = aabb;
            t.volume = aabb == null ? 0 : aabb.getXsize() * aabb.getYsize() * aabb.getZsize();
            t.aabbMax = aabb == null ? 0 : Math.max(aabb.getXsize(), Math.max(aabb.getYsize(), aabb.getZsize()));
            String slug = VS2ReflectionHelper.getShipSlug(ship);
            t.name = (slug == null || slug.isBlank()) ? ("#" + id) : slug;
            t.nan = nan;
            t.shipId = id;
            t.closePair = false;
            t.closePartnerId = 0;
            seen.put(id, t);
            list.add(t);

            // 非法态立刻隔离（清速 + static），避免拖垮求解器
            if (nan && !ShipQosManager.isInvalid(id)) {
                ShipQosManager.freezeInvalid(level, id);
            }
        }

        // #605：大船碰撞盒彼此贴近（体积门槛，避免停机坪小飞机互标）
        List<long[]> closePairs = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            PhysicsTelemetryTrack a = list.get(i);
            if (a.aabb == null || a.volume < CLOSE_PAIR_MIN_VOL) continue;
            AABB ea = a.aabb.inflate(CLOSE_PAIR_GAP);
            for (int j = i + 1; j < list.size(); j++) {
                PhysicsTelemetryTrack b = list.get(j);
                if (b.aabb == null || b.volume < CLOSE_PAIR_MIN_VOL) continue;
                if (ea.intersects(b.aabb.inflate(CLOSE_PAIR_GAP))) {
                    a.closePair = true;
                    b.closePair = true;
                    if (a.closePartnerId == 0) a.closePartnerId = b.shipId;
                    if (b.closePartnerId == 0) b.closePartnerId = a.shipId;
                    closePairs.add(new long[]{a.shipId, b.shipId});
                }
            }
        }
        st.closePairs = closePairs;

        st.tracks.keySet().removeIf(id -> !seen.containsKey(id));
        st.tracks.putAll(seen);

        // Official VS pipeline metrics (server PhysTPS — dedicated-safe)
        try {
            var server = level.getServer();
            if (server != null) {
                var pipe = VS2ReflectionHelper.samplePipeline(server);
                st.physTps = pipe.tps();
                st.voxelChunks = pipe.voxels();
                st.physRunning = pipe.running();
            }
        } catch (Throwable ignored) {}
        st.physEntityCount = VS2ReflectionHelper.countPhysicsEntities(level);
        st.physThreadCpuPct = samplePhysThreadCpuPct();
        PhysicsLoadGovernor.publishPhysTps(gt, st.physTps);
        st.forceSnaps = ShipForceLedger.snapshotForTick(level.getServer().getTickCount());
        st.islandSnap = PhysicsIslandTelemetry.peek();

        // 管线停滞：曾运动后异常集体冻结，且 PhysTPS 明显掉了才算。
        // 停泊/怠速船静止 + PhysTPS≈60 时绝不是管线卡死（旧逻辑会把计数刷到成百上千）。
        boolean physHealthy = st.physTps < 0 || st.physTps >= 45;
        boolean massFreeze = (activeShips >= 2
                && frozenAfterMove >= Math.max(2, (activeShips * 3) / 4)
                && moving == 0)
                || (activeShips >= 1 && frozenAfterMove == activeShips && moving == 0 && frozenAfterMove > 0);
        if (physHealthy || frozenAfterMove == 0 || !massFreeze) {
            if (physHealthy || frozenAfterMove == 0) {
                st.pipelineStallTicks = 0;
            } else {
                st.pipelineStallTicks = Math.max(0, st.pipelineStallTicks - 4);
            }
        } else {
            // 只有 PhysTPS 告警 + 集体冻结才累计
            st.pipelineStallTicks++;
        }
        st.lastSampleGameTime = gt;
    }

    /** Approx % of one CPU core used by VS/phys-named threads since last sample. */
    private static double samplePhysThreadCpuPct() {
        try {
            ThreadMXBean bean = ManagementFactory.getThreadMXBean();
            if (!bean.isThreadCpuTimeSupported()) return -1;
            if (!bean.isThreadCpuTimeEnabled()) bean.setThreadCpuTimeEnabled(true);
            long now = System.nanoTime();
            long wall = lastCpuWallNs <= 0 ? 0 : (now - lastCpuWallNs);
            lastCpuWallNs = now;
            double sumPct = 0;
            ThreadInfo[] infos = bean.getThreadInfo(bean.getAllThreadIds(), 0);
            if (infos == null) return -1;
            for (ThreadInfo ti : infos) {
                if (ti == null || ti.getThreadName() == null) continue;
                String lower = ti.getThreadName().toLowerCase(Locale.ROOT);
                if (!(lower.contains("phys") || lower.contains("valkyrie") || lower.contains("vs-")
                        || lower.contains("krunch") || lower.contains("ship"))) continue;
                long id = ti.getThreadId();
                long cpu = bean.getThreadCpuTime(id);
                if (cpu < 0) continue;
                Long prev = THREAD_CPU_NS.put(id, cpu);
                if (prev != null && wall > 0) {
                    double pct = 100.0 * (cpu - prev) / (double) wall;
                    if (pct > 0) sumPct += Math.min(100.0, pct);
                }
            }
            return sumPct;
        } catch (Exception e) {
            return -1;
        }
    }

    /** 最近一次 tick 记录的近距巨盒对（供 QoS 拆对） */
    public static List<long[]> closePairsSnapshot(ServerLevel level) {
        if (level == null) return List.of();
        PhysicsTelemetryDim st = STATES.get(level.dimension());
        if (st == null || st.closePairs == null) return List.of();
        return st.closePairs;
    }

    public static PhysicsTelemetrySnap snapshot(ServerLevel level) {
        PhysicsTelemetryDim st = STATES.computeIfAbsent(level.dimension(), k -> new PhysicsTelemetryDim());
        List<PhysicsTelemetryShipSample> samples = new ArrayList<>();
        int stalled = 0;
        int nan = 0;
        int parked = 0;
        for (Map.Entry<Long, PhysicsTelemetryTrack> e : st.tracks.entrySet()) {
            PhysicsTelemetryTrack t = e.getValue();
            if (t.lastPos == null) continue;
            double speed = t.vel == null ? 0 : t.vel.length();
            boolean huge = t.volume >= HUGE_VOLUME || t.mass >= HUGE_MASS;
            boolean overAabb = t.aabbMax >= HUGE_AABB_DIM;
            boolean qosFrozen = ShipQosManager.isFrozen(e.getKey());
            // QoS 休眠不算异常 STALL
            boolean realStall = !qosFrozen && t.everMoved && t.stalledTicks >= STALL_TICKS;
            if (realStall) stalled++;
            if (t.nan) nan++;
            if (t.parked || qosFrozen) parked++;
            ShipForceSnap fs = st.forceSnaps.getOrDefault(e.getKey(), ShipForceSnap.ZERO);
            boolean hot = fs.inducerHot();
            boolean islandHot = PhysicsIslandTelemetry.isHottestIslandShip(e.getKey());
            double score = suspectScore(t, speed, huge, overAabb, realStall, qosFrozen, fs, islandHot);
            PhysicsTelemetryRisk risk = riskOf(t, huge, overAabb, score, realStall, qosFrozen, hot);
            String tag = buildTag(t, huge, overAabb, realStall, qosFrozen, hot, islandHot);
            Object shipObj = VS2ReflectionHelper.getShipById(level, e.getKey());
            ShipQosManager.Life life = shipObj == null
                    ? ShipQosManager.Life.PARKED
                    : ShipQosManager.classify(level, shipObj, t.lastPos);
            samples.add(new PhysicsTelemetryShipSample(
                    e.getKey(), t.name, t.lastPos, t.vel == null ? Vec3.ZERO : t.vel,
                    speed, t.mass, t.volume, t.aabbMax,
                    realStall ? t.stalledTicks : 0, t.nan, huge,
                    t.closePair, overAabb, score, risk, tag, life.name(), qosFrozen,
                    fs.forceHits(), fs.torqueHits(), fs.magSum(), fs.javaNs(),
                    t.closePartnerId, hot, islandHot));
        }
        samples.sort(Comparator.comparingDouble(PhysicsTelemetryShipSample::suspectScore).reversed());

        boolean pipeline = st.pipelineStallTicks >= PIPELINE_STALL_TICKS
                && st.physTps >= 0 && st.physTps < 45;
        boolean threadBlocked = listPhysLikeThreads().stream()
                .anyMatch(s -> s.contains("BLOCKED"));
        boolean physTpsLow = st.physTps >= 0 && st.physTps < 45;
        PhysicsTelemetrySeverity sev = PhysicsTelemetrySeverity.OK;
        if (nan > 0 || pipeline || threadBlocked || (st.physTps >= 0 && st.physTps < 30)) sev = PhysicsTelemetrySeverity.CRITICAL;
        else if (physTpsLow || stalled > 0 || samples.stream().anyMatch(s -> s.huge() || s.oversizedAabb()
                || (s.closePair() && (s.huge() || s.stalledTicks() >= STALL_TICKS))))
            sev = PhysicsTelemetrySeverity.WARN;
        else if (samples.stream().anyMatch(PhysicsTelemetryShipSample::closePair))
            sev = PhysicsTelemetrySeverity.WARN; // 大船贴近仅警告

        List<String> advice = new ArrayList<>();
        String verdict;
        if (!VS2ReflectionHelper.isVS2Present()) {
            verdict = "未检测到 VS2";
            advice.add("确认已安装 valkyrienskies-120-2.3.0-beta.10");
        } else if (samples.isEmpty()) {
            verdict = "当前维度无 VS 船";
            advice.add("组装载具后再采样；空世界也可能刷 physics frame queue 日志（已知噪声）");
        } else if (st.physTps >= 0 && st.physTps < 30) {
            verdict = String.format(Locale.ROOT, "物理线程 TPS 过低 (%.0f，目标≈60)", st.physTps);
            advice.add("物理线程过载：减少活动船/休眠停泊；提高 lodDetail 会增加开销");
            advice.add("检查日志 Too many physics/game frames");
        } else if (pipeline || threadBlocked) {
            verdict = "疑似物理管线过载/卡死（曾运动船集体冻结）";
            advice.add("优先处理舰队页 HIGH/CRITICAL（非停泊）船");
            advice.add("检查日志 Too many physics/game frames");
            advice.add("先用 Spark 分清过载与碰撞互卡，勿用提高 lodDetail 解决过载");
        } else if (nan > 0) {
            verdict = "发现 NaN 姿态/速度 — 已自动冻结隔离，建议删除重建";
            advice.add("非法船已 static；舰队页选中 NAN 船 → 审核删除");
        } else if (samples.stream().anyMatch(s -> s.oversizedAabb())) {
            verdict = "存在异常巨大碰撞盒（#1063）";
            advice.add("删除或重建 AABB+ 船");
        } else if (samples.stream().anyMatch(s -> s.closePair() && s.huge())) {
            verdict = "大船碰撞盒贴近（#605 互卡风险）";
            advice.add("拉开两船或提高 lodDetail；拆分超大船体");
        } else if (stalled > 0) {
            verdict = "有船在运动后异常冻结（非停泊）";
            advice.add("传送到 STALL 船旁检查对接/卡地形");
        } else if (parked == samples.size()) {
            verdict = "全部为停泊静止 — 物理采样正常";
            advice.add("甲板停机不会再误报 CRITICAL；若仍卡顿查 Spark/日志");
        } else {
            verdict = st.physTps >= 0
                    ? String.format(Locale.ROOT, "姿态采样正常 · 物理 TPS %.0f", st.physTps)
                    : "姿态采样正常";
            advice.add("手感卡顿时用 Spark；Create0.5.1j 配 VS2 beta.10");
        }
        if (!samples.isEmpty() && samples.get(0).risk().ordinal() >= PhysicsTelemetryRisk.HIGH.ordinal()) {
            advice.add(0, "头号高危: #" + samples.get(0).id() + " " + samples.get(0).name()
                    + " [" + samples.get(0).riskTag() + "]");
        }

        int activeCount = 0;
        int parkedCount = 0;
        for (PhysicsTelemetryShipSample s : samples) {
            if ("ACTIVE".equals(s.life()) || "STANDBY".equals(s.life())) activeCount++;
            else parkedCount++;
        }

        boolean autoRem = false;
        boolean reclaim24 = false;
        boolean reclaim7 = false;
        boolean marketExp = false;
        boolean expireUnc = false;
        try {
            var server = level.getServer();
            if (server != null) {
                var yd = com.yourname.radaraddon.shipyard.ShipYardSavedData.get(server);
                autoRem = yd.autoPhysRemediation;
                reclaim24 = yd.autoReclaimUnclaimedWorld;
                reclaim7 = yd.autoReclaimOwnerOffline;
                marketExp = yd.autoMarketExpire;
                expireUnc = yd.autoExpireUnclaimed;
            }
        } catch (Exception ignored) {}
        Boolean syncPhys = VSPhysicsSoftTuner.getSynchronizePhysics();

        return new PhysicsTelemetrySnap(samples.size(), stalled, nan, pipeline, st.pipelineStallTicks,
                sev, verdict, advice, samples, listPhysLikeThreads(), communityKnowledge(),
                activeCount, parkedCount, ShipQosManager.isAutoSleep(),
                st.physTps, st.voxelChunks, st.physRunning, st.physEntityCount, st.physThreadCpuPct,
                PhysicsLoadGovernor.isExtremeMode(),
                PhysicsLoadGovernor.rawLoad().name(),
                PhysicsLoadGovernor.forceScale(),
                PhysicsLoadGovernor.lastEmergencyFrozen(),
                PhysAttributionExperiment.phase().name(),
                PhysAttributionExperiment.targetShipId(),
                PhysAttributionExperiment.tpsBefore(),
                PhysAttributionExperiment.tpsAfter(),
                PhysAttributionExperiment.conclusion(),
                st.islandSnap.islandCount(),
                st.islandSnap.worldPreNs(),
                st.islandSnap.islandStepNsTotal(),
                st.islandSnap.islandStepNsMax(),
                st.islandSnap.hottestIslandId(),
                st.islandSnap.hottestIslandShipId(),
                st.islandSnap.islandBodyCountMax(),
                st.islandSnap.forceFlushHits(),
                scoreOrBenchLine(),
                PhysicsThreadBooster.optimizedPercent(),
                PhysicsThreadBooster.status(),
                VSPhysicsSoftTuner.detailLine(),
                autoRem,
                PhysAutoRemediation.statusLine(),
                reclaim24,
                reclaim7,
                marketExp,
                expireUnc,
                VSPhysicsSoftTuner.isEnabled(),
                PhysicsThreadBooster.isBoostPriority(),
                PhysicsThreadBooster.isAffinityEnabled(),
                Boolean.TRUE.equals(syncPhys),
                PhysicsVoxelGovernor.isEnabled());
    }

    private static String scoreOrBenchLine() {
        String s = PhysScoreRunner.guiLine();
        if (!s.isEmpty()) return s;
        return PhysBenchExperiment.guiLine();
    }

    public static List<String> communityKnowledge() {
        List<String> k = new ArrayList<>();
        k.add("【施力账】舰队 F/T=力/力矩次数 Mag=幅值和 JavaNs=本模组采样的施力耗时；HOT=诱导器狂推");
        k.add("【碰撞对】CLOSE+#id=与该船碰撞盒贴近；智诊可冻结对比归因");
        k.add("【岛计时】Krunch 每岛 preStep~postStep 外包计时；ISLAND=最热岛代表船；同岛多船共享耗时");
        k.add("【施力边界】PhysShipImpl.applyQueuedForces 后进入 native；Flush=每窗刷入力次数");
        k.add("【归因实验】冻结前后对比 PhysTPS，Δ≥2.5 判高嫌疑；自动模式优先 HOT/ISLAND/CLOSE");
        k.add("【运维预设】一键：开极致→开自动休眠→休眠停泊→开软调档→智能归因（不删船）");
        k.add("【报告】诊断台「报告」页：6h PhysTPS/岛峰折线 + 卡顿事件嫌疑快照；/vsphys report 导出");
        k.add("【报告·采样】每 5 秒一点，PhysTPS低于45或骤降≥8记事件（冷却90s），落盘 config/radaraddon/");
        k.add("【PhysBoost】物理/岛线程 MAX_PRIORITY + 可选绑末核；配置 config/radaraddon/phys_thread.json；/vsphys boost");
        k.add("【PhysBoost·说明】绑核非独占；减活仍是涨 PhysTPS 主手段。affinityCore=-1 为自动末核");
        k.add("【PhysBoost·已优化率】提权/绑核/钩子落地完整度(≠FPS增益)；Phys达成=PhysTPS/60；近1分钟Δ看趋势");
        k.add("【软调档】PhysTPS∪岛峰告警时降 subSteps/iterations；危急更深+可JACOBI；与极致模式解耦；跑分中暂停");
        k.add("【软调档·命令】/vsphys soft | soft on/off | soft sync on/off；阈值 phys_soft.json（warn/crit 岛峰ms）");
        k.add("【软调档·同步】synchronizePhysics=true 缓解帧队列警告(#323/#473)，不保证涨PhysTPS；与主线程更耦合");
        k.add("【推力铁律】休眠只 setStatic；禁止 FROZEN 拦 GameTickForce/控制学力；禁止冻船周期性清速度");
        k.add("【非法隔离】仅 NaN/Inf 进 INVALID 拦力；查船失败≠非法；误标后姿态正常自动解除");
        k.add("【侵入开关】诊断台「开关」页可关全部自动侵入：极致/休眠/软调档/提权/绑核/同步物理/体素观测/24h回收/7天离线入库/市场3天/回收站过期/清扫；「全部关闭」一键停");
        k.add("【默认】极致/自动休眠默认关（单人=专用服一致）；诊断台可开；开了也近玩家/有人必解冻");
        k.add("【危急收尾】CRITICAL 连续~1.5s：forceCalm FAR/PARK 无人船（仅 static）；近玩家/有人跳过；/vsphys calm");
        k.add("【跑分】" + PhysScoreRunner.PROTOCOL + " 真服逐档：巡航/混合/互撞/究极+回升曲线(≥45/≥55s)；A/B；cert JSON");
        k.add("【跑分·第三方】/vsphys score solo → 开mod再solo → diff");
        k.add("【体素观测】按本局学负载基线；不自动修改碰撞LOD，避免大船互卡；phys_voxel.json保留旧键");
        k.add("【对比】/vsphys bench：轻量A/B；权威请用 score");
        k.add("【对比·注意】空载满帧会得出「持平」；请在多船活动时测。测试后恢复你原来的极致/软调档/休眠开关");
        k.add("【社区·set-static】远船休眠=反射 setStatic；static 失败不记 FROZEN；上船/施力自动解冻");
        k.add("【社区·lodDetail】大船卡死可提高 lod；过载时勿盲目抬高（更耗算力）。软调档不自动改 lod");
        k.add("【极致·控制学】PhysShipWrapper 统一削峰：TAOV船舵/AI舵/喷口/桨/关节过载时力降幅降频");
        k.add("【极致·船舵】过载时压低 PlayerHelm/AIHelm lerpedThrust·Pivot（游戏线程，配合物理削峰）");
        k.add("【极致优化】默认关：开后 PhysTPS 低才紧急休眠闲船；施力削峰+降频；FAR/PARK 超时随负载收紧");
        k.add("【极致·施力】WARN 力×0.65 隔1tick；CRITICAL 力×0.35 约每4tick一槽；不删船；不拦正常推力");
        k.add("【极致·休眠】WARN 立即冻 FAR/PARK；CRITICAL 含闲置 STB；船上有人仍优先解冻");
        k.add("【PhysTPS】官方 VSPipeline.computePhysTps，正常≈60；<45 警告，<30 危急");
        k.add("【智诊】按 PhysTPS/标签生成原因+方案；安=一键可过，低=可逆操作，审=删船等需二次确认");
        k.add("【智诊·一键安全项】只批量执行 SAFE（开自动休眠/休眠停泊/冻闲船），绝不自动删船");
        k.add("【体素块】getLoadedVoxelChunks = 物理侧已加载地形块数，飞太快会暴涨");
        k.add("【PhysEnt】维度内 VSPhysicsEntity 数量（独立刚体，非整船）");
        k.add("【PhysCPU】物理相关线程合计约占单核 CPU%；高且 TPS 低=物理忙");
        k.add("【官方HUD】vs_client.json renderDebugText=true 左上角同款 PhysTPS");
        k.add("【顶栏】CRITICAL/WARN/OK=维度总严重度；船N=船数；活N=ACTIVE+STANDBY");
        k.add("【顶栏】PIPELINE=PhysTPS偏低且多船异常冻结（停泊怠速不算；PhysTPS≥45 自动清除）");
        k.add("【态 ACT】有人在船上或船速≥0.08 → 开船中，保持物理");
        k.add("【态 STB】附近有玩家(≤64格 AABB)待命；PRK=中距停泊；FAR=最近玩家>160");
        k.add("【态 FRZ】软冻结(static)；有人/近玩家/模组施力时自动解冻");
        k.add("【标签 OK】无明显异常；PARK=从未明显运动的停泊（正常）");
        k.add("【标签 SLEEP】自动休眠开启后的远船 static，不是故障");
        k.add("【休眠规则】默认关；开启后上船→解冻；闲船超时随 PhysTPS 收紧；过载时紧急批量休眠");
        k.add("【标签 STALL】曾运动后异常长时间静止（疑似卡死）；勿与 SLEEP 混淆");
        k.add("【标签 NAN】姿态/速度 NaN → 删重建；AABB+=碰撞盒异常巨大(#1063)");
        k.add("【标签 HUGE】质量/体积过大；CLOSE=大船碰撞盒贴近(#605)");
        k.add("【风险】CRIT>HIGH>MED>LOW；休眠/停泊船风险会被压低");
        k.add("【帧队列】Too many physics/game frames = 物理线程过慢或已崩（#473/#909/#1175）");
        k.add("【大船互卡】VS2.3 碰撞预算不足可互卡（#605）；提高 lodDetail 会增加开销，该版不要设0");
        k.add("【巨 AABB】Collision box too big 刷屏伴随 TPS 崩（#1063）→ 删异常船");
        k.add("【LOD】卡世界高度/碰撞盒大于船体 → Wiki: 提高 VS LOD");
        k.add("【版本】1.20.1+Create0.5.1j → VS2 beta.10；beta.12 需 Create 6.0.7+");
        k.add("【求解器】持续卡顿可试 vs_core_server physics.solver = JACOBI");
        k.add("【处置】本工具：删船/玩家TP到船/船拉到身边；根因仍建议 Spark");
        return k;
    }

    public static PhysicsTelemetryShipSample find(ServerLevel level, long id) {
        for (PhysicsTelemetryShipSample s : snapshot(level).topSuspects()) {
            if (s.id() == id) return s;
        }
        return null;
    }

    private static String buildTag(PhysicsTelemetryTrack t, boolean huge, boolean overAabb, boolean realStall,
                                   boolean qosFrozen, boolean hot, boolean islandHot) {
        List<String> tags = new ArrayList<>();
        if (t.nan) tags.add("NAN");
        if (qosFrozen) tags.add("SLEEP");
        else if (realStall) tags.add("STALL");
        else if (t.parked) tags.add("PARK");
        if (huge) tags.add("HUGE");
        if (overAabb) tags.add("AABB+");
        if (t.closePair) tags.add("CLOSE");
        if (hot) tags.add("HOT");
        if (islandHot) tags.add("ISLAND");
        return tags.isEmpty() ? "OK" : String.join(",", tags);
    }

    private static PhysicsTelemetryRisk riskOf(PhysicsTelemetryTrack t, boolean huge, boolean overAabb, double score,
                               boolean realStall, boolean qosFrozen, boolean hot) {
        if (t.nan || overAabb) return PhysicsTelemetryRisk.CRITICAL;
        if (qosFrozen) return PhysicsTelemetryRisk.LOW; // 故意休眠
        if (realStall && (huge || t.closePair)) return PhysicsTelemetryRisk.CRITICAL;
        if (realStall || (t.closePair && huge) || score >= 250) return PhysicsTelemetryRisk.HIGH;
        if (hot && score >= 100) return PhysicsTelemetryRisk.HIGH;
        if (huge || t.closePair || hot || score >= 80) return PhysicsTelemetryRisk.MED;
        if (t.parked) return PhysicsTelemetryRisk.LOW;
        return PhysicsTelemetryRisk.LOW;
    }

    private static double suspectScore(PhysicsTelemetryTrack t, double speed, boolean huge, boolean overAabb,
                                       boolean realStall, boolean qosFrozen, ShipForceSnap fs,
                                       boolean islandHot) {
        double s = 0;
        if (t.nan) s += 1000;
        if (overAabb) s += 400;
        if (realStall) s += 50 + Math.min(200, t.stalledTicks);
        if (t.closePair && (huge || realStall)) s += 250;
        else if (t.closePair) s += 40; // 贴近但未冻结：轻罚
        if (huge) s += 80;
        if (fs != null) {
            s += Math.min(120, fs.forceHits() * 2.5 + fs.torqueHits() * 2.0);
            s += Math.min(80, fs.magSum() / 200000.0);
            s += Math.min(60, fs.javaNs() / 50000.0);
            if (fs.inducerHot()) s += 90;
        }
        if (islandHot) s += 120;
        if (t.parked || qosFrozen) s *= 0.15; // 停泊/休眠大幅降分
        s += Math.min(100, t.volume / 5000.0);
        s += Math.min(80, t.mass / 200000.0);
        s += Math.min(60, t.aabbMax * 0.3);
        s += Math.min(40, speed * 2);
        return s;
    }

    public static List<String> listPhysLikeThreads() {
        List<String> out = new ArrayList<>();
        try {
            ThreadMXBean bean = ManagementFactory.getThreadMXBean();
            if (bean.isThreadCpuTimeSupported() && !bean.isThreadCpuTimeEnabled()) {
                bean.setThreadCpuTimeEnabled(true);
            }
            ThreadInfo[] infos = bean.getThreadInfo(bean.getAllThreadIds(), 8);
            if (infos == null) return out;
            long now = System.nanoTime();
            long wall = lastCpuWallNs <= 0 ? 1 : Math.max(1, now - lastCpuWallNs);
            for (ThreadInfo ti : infos) {
                if (ti == null || ti.getThreadName() == null) continue;
                String lower = ti.getThreadName().toLowerCase(Locale.ROOT);
                if (!(lower.contains("phys") || lower.contains("valkyrie") || lower.contains("vs-")
                        || lower.contains("krunch") || lower.contains("ship"))) continue;
                String cpuPart = "";
                try {
                    long cpu = bean.getThreadCpuTime(ti.getThreadId());
                    Long prev = THREAD_CPU_NS.get(ti.getThreadId());
                    if (cpu >= 0 && prev != null) {
                        double pct = 100.0 * (cpu - prev) / (double) wall;
                        cpuPart = String.format(Locale.ROOT, " | cpu~%.0f%%", Math.min(100, Math.max(0, pct)));
                    }
                } catch (Exception ignored) {}
                String name = ti.getThreadName();
                if (name.length() > 40) name = name.substring(0, 37) + "…";
                String lock = ti.getLockName() == null ? "-" : ti.getLockName();
                if (lock.length() > 24) lock = lock.substring(0, 21) + "…";
                String line = String.format("%s | %s%s | locked=%s",
                        name, ti.getThreadState(), cpuPart, lock);
                if (line.length() > 118) line = line.substring(0, 118);
                out.add(line);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public static String formatShip(PhysicsTelemetryShipSample s) {
        return String.format(Locale.ROOT,
                "#%d %s [%s] score=%.0f F=%d T=%d mag=%.0f ns=%d close=#%d stall=%d v=%.2f @ %.0f %.0f %.0f",
                s.id(), s.name(), s.riskTag(), s.suspectScore(),
                s.forceHits(), s.torqueHits(), s.forceMag(), s.javaNs(), s.closeWith(),
                s.stalledTicks(), s.speed(), s.pos().x, s.pos().y, s.pos().z);
    }
}
