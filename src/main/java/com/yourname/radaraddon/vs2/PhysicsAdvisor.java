package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.network.PhysDiagActionPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 基于遥测快照的智能运维建议：原因 + 方案 + 可执行动作 + 资产风险分级。
 * <ul>
 *   <li>SAFE — 不毁资产，可一键 / 批量自动过</li>
 *   <li>LOW — 可逆或低影响（冻结单船、拉船），一键执行</li>
 *   <li>HIGH — 毁资产或强打断（删船、中止对战），需人工二次审核</li>
 * </ul>
 */
public final class PhysicsAdvisor {

    public enum AssetRisk {
        SAFE,
        LOW,
        HIGH
    }

    public record Item(
            String id,
            int priority,
            AssetRisk risk,
            String title,
            String cause,
            String solution,
            PhysDiagActionPacket.Action action,
            long shipId,
            boolean executable
    ) {
        public String riskLabel() {
            return switch (risk) {
                case SAFE -> "安全";
                case LOW -> "低风险";
                case HIGH -> "需审核";
            };
        }
    }

    private PhysicsAdvisor() {}

    public static List<Item> analyze(PhysicsTelemetrySnap snap) {
        List<Item> out = new ArrayList<>();
        if (snap == null) return out;

        if (!snap.autoSleep()) {
            out.add(item("enable_auto_sleep", 90, AssetRisk.SAFE,
                    "开启自动休眠",
                    "自动休眠关闭时，无人停泊船仍会持续进入物理求解，容易把 PhysTPS 拖垮。",
                    "打开「自动休眠」：船上有人立即解冻；无人近静止按负载超时软冻结。不删船、不改结构。",
                    PhysDiagActionPacket.Action.TOGGLE_AUTO_SLEEP, 0L, true));
        }

        boolean tpsCritical = snap.physTps() >= 0 && snap.physTps() < 30;
        boolean tpsWarn = snap.physTps() >= 0 && snap.physTps() < 45;

        if (!snap.extremeMode()) {
            out.add(item("enable_extreme", 92, AssetRisk.SAFE,
                    "开启极致外围优化",
                    "极致模式关闭时，不会在 PhysTPS 告警时紧急休眠，也不会施力削峰。",
                    "打开后：PhysTPS<45 自动冻闲船；附属施力按负载降幅降频；并联动社区软调档。默认推荐开启。",
                    PhysDiagActionPacket.Action.TOGGLE_EXTREME, 0L, true));
        } else if (tpsWarn || snap.pipelineStall()) {
            out.add(item("extreme_active", 20, AssetRisk.SAFE,
                    "极致优化已在自动工作（负载 " + snap.loadLevel() + "）",
                    String.format(Locale.ROOT,
                            "当前 PhysTPS=%s，施力倍率≈%.0f%%，最近紧急休眠 %d 艘。软调档：%s",
                            snap.physTps() < 0 ? "—" : String.format(Locale.ROOT, "%.0f", snap.physTps()),
                            snap.forceScale() * 100.0,
                            snap.emergencyFrozen(),
                            VSPhysicsSoftTuner.status()),
                    "无需操作。船上有人仍会解冻；若仍卡顿再处理 NaN/巨盒或减活跃船。",
                    null, 0L, false));
        }

        if (!VSPhysicsSoftTuner.isEnabled()) {
            out.add(item("enable_soft", 86, AssetRisk.SAFE,
                    "开启社区软调档（subSteps/iterations）",
                    "GitHub/Wiki 社区常用：PhysTPS 掉时临时降低 Krunch subSteps/iterations，危急时可切 JACOBI。",
                    "打开后随极致负载自动降档，恢复后带回基线。配置 config/radaraddon/phys_soft.json；/vsphys soft",
                    PhysDiagActionPacket.Action.TOGGLE_SOFT, 0L, true));
        } else if (tpsWarn) {
            out.add(item("soft_active", 18, AssetRisk.SAFE,
                    "软调档已启用 · " + VSPhysicsSoftTuner.status(),
                    "过载时自动降求解深度（不改源码）。与休眠/施力削峰叠加。",
                    "可 /vsphys soft 查看当前 sub/it/spd；关软调档会恢复捕获时的基线。",
                    null, 0L, false));
        }

        Boolean syncPhys = VSPhysicsSoftTuner.getSynchronizePhysics();
        if (tpsWarn && syncPhys != null && !syncPhys) {
            out.add(item("sync_phys", 50, AssetRisk.SAFE,
                    "可选：打开 synchronizePhysics",
                    "社区用 synchronizePhysics=true 缓解「Too many physics/game frames」帧队列警告。",
                    "一键打开（可能略增主线程耦合）。也可 /vsphys soft sync on。不替代减活跃船。",
                    PhysDiagActionPacket.Action.SYNC_PHYS_ON, 0L, true));
        }

        if (!VSPhysicsSoftTuner.isSafeAndSoundPresent() && (tpsCritical || snap.pipelineStall())) {
            out.add(item("safe_sound_hint", 35, AssetRisk.SAFE,
                    "建议确认 VS Safe and Sound",
                    "社区模组 VS Safe and Sound 捕获物理线程异常，防止 phys 崩后假卡死。",
                    "你这边若已安装可忽略；本模组不重复实现其功能，只做软调档与休眠。",
                    null, 0L, false));
        }

        if (!PhysBenchExperiment.busy() && !PhysScoreRunner.busy() && (snap.shipCount() >= 2 || tpsWarn)) {
            out.add(item("bench_ab", tpsWarn ? 70 : 45, AssetRisk.SAFE,
                    "自动对比：原版外围 vs 本模组优化",
                    "需要客观数字时：先解冻测原版 PhysTPS，再开优化测一段，自动给 Δ 与结论。",
                    "一键开始（默认每段40s+预热）。测试中请尽量让船活动；也可 /vsphys bench。",
                    PhysDiagActionPacket.Action.BENCH_START, 0L, true));
            out.add(item("phys_score", 48, AssetRisk.SAFE,
                    "真服逐档跑分（" + PhysScoreRunner.PROTOCOL + "）",
                    "巡航→混合→互撞→究极→回升曲线；A无优化 vs B有优化。",
                    "约5分钟。/vsphys score；证明含≥45/≥55回升秒数。",
                    PhysDiagActionPacket.Action.SCORE_START, 0L, true));
        }
        if (PhysScoreRunner.busy()) {
            out.add(item("score_running", 98, AssetRisk.SAFE,
                    "跑分进行中 · " + PhysScoreRunner.statusLine(),
                    "权威协议进行中，勿切换维度。",
                    "可取消。",
                    PhysDiagActionPacket.Action.SCORE_CANCEL, 0L, true));
        } else if (PhysScoreRunner.lastResult() != null && !PhysScoreRunner.lastResult().isEmpty()) {
            out.add(item("score_done", 96, AssetRisk.SAFE,
                    "跑分证明",
                    PhysScoreRunner.lastResult(),
                    "详见 config/radaraddon/phys_score_cert.json；/vsphys score diff。",
                    null, 0L, false));
        }
        if (PhysBenchExperiment.busy()) {
            out.add(item("bench_running", 98, AssetRisk.SAFE,
                    "对比进行中 · " + PhysBenchExperiment.statusLine(),
                    "A=关极致/软调档/休眠并解冻；B=全开并休眠闲船。完成后自动恢复你原来的开关。",
                    "可取消：智诊执行「取消对比」或 /vsphys bench cancel。",
                    PhysDiagActionPacket.Action.BENCH_CANCEL, 0L, true));
        } else if (PhysBenchExperiment.conclusion() != null && !PhysBenchExperiment.conclusion().isEmpty()) {
            out.add(item("bench_done", 97, AssetRisk.SAFE,
                    "对比结论",
                    PhysBenchExperiment.conclusion(),
                    "可再跑一次 /vsphys bench；负载越重，结论越有参考价值。",
                    null, 0L, false));
        }

        String ap = snap.attribPhase() == null ? "IDLE" : snap.attribPhase();
        if ((tpsWarn || snap.pipelineStall()) && ("IDLE".equals(ap) || "DONE".equals(ap))) {
            out.add(item("ops_preset", 96, AssetRisk.SAFE,
                    "运维预设：极致、休眠、软调档与采样",
                    "PhysTPS 偏低时，按固定流水线止血并自动找拖物理的船（不删船）。",
                    "一键执行：开极致、开自动休眠、休眠停泊/远船、开启软调档和 60 秒只读采样。",
                    PhysDiagActionPacket.Action.OPS_PRESET, 0L, true));
            out.add(item("attrib_auto", 88, AssetRisk.SAFE,
                    "测试环境专用 · 临时隔离与恢复对照",
                    "PhysTPS 偏低时，可通过冻结嫌疑船前后对比 TPS 变化，自动推理哪艘在拖物理。"
                            + (snap.hottestIslandShipId() > 0
                            ? " 当前最热岛代表船 #" + snap.hottestIslandShipId() + "。"
                            : ""),
                    "使用独立测试存档，启用 radaraddon.vsTestWorld 并关闭其他调档。每轮均恢复。",
                    PhysDiagActionPacket.Action.ATTRIB_AUTO, 0L, true));
        }
        if (snap.attribConclusion() != null && !snap.attribConclusion().isEmpty()
                && "DONE".equals(ap)) {
            out.add(item("attrib_done", 99, AssetRisk.SAFE,
                    "归因结果",
                    snap.attribConclusion().replace("§a", "").replace("§e", "").replace("§c", ""),
                    "可用「清除」结束实验状态；有罪船可继续冻结或舰队页处理。",
                    PhysDiagActionPacket.Action.ATTRIB_CLEAR, 0L, true));
        }

        int sleepable = 0;
        for (PhysicsTelemetryShipSample s : snap.topSuspects()) {
            if (s.frozen()) continue;
            if ("PARKED".equals(s.life()) || "FAR".equals(s.life())) sleepable++;
            else if ("STANDBY".equals(s.life()) && s.speed() < 0.05) sleepable++;
        }

        if ((tpsWarn || snap.pipelineStall() || snap.severity() != PhysicsTelemetrySeverity.OK)
                && sleepable > 0) {
            out.add(item("sleep_parked_now", tpsCritical ? 100 : 85, AssetRisk.SAFE,
                    "立即休眠停泊/远船（" + sleepable + " 艘可冻）",
                    String.format(Locale.ROOT,
                            "当前 PhysTPS=%s，活跃≈%d、停泊/远≈%d。闲船仍在物理里会抢求解预算。",
                            snap.physTps() < 0 ? "—" : String.format(Locale.ROOT, "%.0f", snap.physTps()),
                            snap.activeCount(), snap.parkedCount()),
                    "一键「休眠停泊船」：只软冻结无人近静止船，玩家上船会自动解冻。推荐作为过载时的第一步。",
                    PhysDiagActionPacket.Action.SLEEP_PARKED, 0L, true));
        }

        if (tpsCritical && PhysicsVoxelGovernor.isVoxelElevated()) {
            out.add(item("voxel_far_calm", 84, AssetRisk.SAFE,
                    "体素暴涨：优先休眠 FAR",
                    "体素相对本局基线偏高，远船仍在求解会放大岛耗时。",
                    "自动路径已会 FAR calm；也可手动「休眠停泊船」或救急收尾。",
                    PhysDiagActionPacket.Action.SLEEP_PARKED, 0L, true));
        }

        if (tpsCritical || snap.pipelineStall()) {
            out.add(item("auto_safe_hint", 30, AssetRisk.SAFE,
                    "危急持久时会自动执行 SAFE 止血",
                    "PhysTPS/岛峰持续 CRITICAL 时，服务端自动开极致/休眠/冻闲船（不含跑分删船）。",
                    "也可点底栏「一键安全项」或 /vsphys safe。",
                    PhysDiagActionPacket.Action.AUTO_SAFE, 0L, true));
            out.add(item("manual_lod", 40, AssetRisk.SAFE,
                    "检查 lodDetail / 日志（需人工）",
                    "物理线程 TPS 过低或管线疑似卡死时，除休眠外常见原因是超大碰撞盒、过多活跃刚体、日志刷 Too many physics/game frames。",
                    "打开 Spark 或看服务端日志；软调档会在危急时自动试 JACOBI。也可手动提高 lodDetail。",
                    null, 0L, false));
        }

        if (snap.physEntityCount() >= 12) {
            out.add(item("physent_high", 55, AssetRisk.SAFE,
                    "PhysEnt 偏多（" + snap.physEntityCount() + "）",
                    "维度内 VSPhysicsEntity 过多会额外占用物理线程，常见于弹体/独立刚体附属。",
                    "减少同时存在的物理实体附属；优先休眠闲船。无需删玩家主船。",
                    sleepable > 0 ? PhysDiagActionPacket.Action.SLEEP_PARKED : null,
                    0L, sleepable > 0));
        }

        for (PhysicsTelemetryShipSample s : snap.topSuspects()) {
            if (s.inducerHot()) {
                out.add(item("hot_" + s.id(), 75, AssetRisk.LOW,
                        "诱导器狂推 HOT #" + s.id() + " " + safeName(s),
                        String.format(Locale.ROOT,
                                "采样窗内施力 F=%d T=%d Mag=%.0f Java≈%.2fms。控制学喷口/舵/桨或本模组施力过密。",
                                s.forceHits(), s.torqueHits(), s.forceMag(), s.javaNs() / 1.0e6),
                        "可「测此船」做冻结对比归因；或冻结该船止血。不删船。",
                        PhysDiagActionPacket.Action.FREEZE, s.id(), true));
            }
            if (s.islandHot()) {
                out.add(item("island_" + s.id(), 82, AssetRisk.LOW,
                        "最热物理岛 ISLAND #" + s.id() + " " + safeName(s),
                        String.format(Locale.ROOT,
                                "Krunch 岛峰值≈%.2fms（岛#%d，窗口最大岛 %d 体）。同岛成员共享耗时。",
                                snap.islandStepNsMax() / 1.0e6,
                                snap.hottestIslandId(),
                                snap.islandBodyCountMax()),
                        "先看「耗时」页成员与施力器。仅独立测试存档能运行隔离对照。",
                        PhysDiagActionPacket.Action.ATTRIB_SHIP, s.id(), true));
            }
            if (s.closePair() && s.closeWith() > 0) {
                out.add(item("close_pair_" + s.id(), 72, AssetRisk.LOW,
                        "碰撞对 CLOSE #" + s.id() + "↔#" + s.closeWith(),
                        "两船碰撞盒贴近，易互卡并拖垮 PhysTPS。",
                        "查看「耗时」页的成员变化；接近或已连接的结构不做隔离。",
                        PhysDiagActionPacket.Action.FREEZE, s.id(), true));
            }
            if (s.nan()) {
                if (!s.frozen()) {
                    out.add(item("freeze_nan_" + s.id(), 94, AssetRisk.SAFE,
                            "冻结隔离 NaN 船 #" + s.id() + " " + safeName(s),
                            "姿态或速度出现 NaN；系统会自动冻结，若仍未冻可手动。",
                            "软冻结隔离，不删船。彻底修复仍需审核删除重建。",
                            PhysDiagActionPacket.Action.FREEZE, s.id(), true));
                }
                out.add(item("del_nan_" + s.id(), 95, AssetRisk.HIGH,
                        "删除 NaN 船 #" + s.id() + " " + safeName(s),
                        "姿态或速度出现 NaN，船已损坏，继续留在世界会污染物理采样并可能拖垮求解器。",
                        "【高风险·毁资产】永久删除该船。若为玩家载具，请先通知/备份，再点「审核执行」。无法自动恢复。",
                        PhysDiagActionPacket.Action.DELETE, s.id(), true));
            }
            if (s.oversizedAabb() && !s.nan()) {
                out.add(item("aabb_" + s.id(), 80, AssetRisk.HIGH,
                        "处理巨盒船 AABB+ #" + s.id(),
                        "碰撞盒异常巨大（社区 #1063），会导致 PhysTPS 暴跌甚至卡服。",
                        "建议：先「到船」查看；若确认是坏船则「审核删除」。也可先「冻结」止血（低风险），再人工拆解重建。",
                        PhysDiagActionPacket.Action.DELETE, s.id(), true));
                if (!s.frozen()) {
                    out.add(item("freeze_aabb_" + s.id(), 78, AssetRisk.LOW,
                            "先冻结巨盒船 #" + s.id(),
                            "巨盒船仍在物理中会持续吃性能；冻结可立刻止血且不删资产。",
                            "软冻结该船。玩家上船会自动解冻；可随时手动解冻。",
                            PhysDiagActionPacket.Action.FREEZE, s.id(), true));
                }
            }
            if (s.stalledTicks() >= PhysicsTelemetry.STALL_TICKS && !s.frozen() && !s.nan()) {
                out.add(item("stall_tp_" + s.id(), 70, AssetRisk.LOW,
                        "检查卡死船 STALL #" + s.id(),
                        "该船曾运动后长时间异常静止（非 QoS 休眠），可能卡地形/对接互锁。",
                        "传送到船旁目视检查。若确认无人且可冻，可再执行冻结。不删船。",
                        PhysDiagActionPacket.Action.TP_TO_SHIP, s.id(), true));
                out.add(item("stall_freeze_" + s.id(), 68, AssetRisk.LOW,
                        "冻结卡死船 #" + s.id(),
                        "STALL 船继续参与物理可能拖累整体 TPS。",
                        "软冻结。上船自动解冻。",
                        PhysDiagActionPacket.Action.FREEZE, s.id(), true));
            }
            if (s.closePair() && (s.huge() || s.risk().ordinal() >= PhysicsTelemetryRisk.HIGH.ordinal())) {
                out.add(item("close_" + s.id(), 60, AssetRisk.LOW,
                        "拉开贴近大船 #" + s.id(),
                        "大船碰撞盒贴近（#605）易互卡，物理代价陡增。",
                        "可「拉船」到身前拉开距离；或传送到现场手动挪开。不删船。",
                        PhysDiagActionPacket.Action.PULL_SHIP_HERE, s.id(), true));
            }
            if (!s.frozen() && ("FAR".equals(s.life()) || "PARKED".equals(s.life()))
                    && s.speed() < 0.05 && (tpsWarn || snap.severity() != PhysicsTelemetrySeverity.OK)) {
                out.add(item("freeze_idle_" + s.id(), 50, AssetRisk.SAFE,
                        "冻结闲船 #" + s.id() + " " + safeName(s),
                        "该船无人且近静止，但仍标记为未冻结，会占求解预算。",
                        "单独软冻结。批量也可用「休眠停泊船」。",
                        PhysDiagActionPacket.Action.FREEZE, s.id(), true));
            }
        }

        if (out.isEmpty()) {
            out.add(item("all_ok", 1, AssetRisk.SAFE,
                    "当前无明显可执行异常",
                    snap.verdict() == null ? "采样正常" : snap.verdict(),
                    "保持自动休眠开启；若手感仍卡，用 Spark 查非 VS 瓶颈（Create/实体/区块）。无需操作。",
                    null, 0L, false));
        }

        out.sort(Comparator
                .comparingInt(Item::priority).reversed()
                .thenComparing(a -> a.risk().ordinal()));
        // 去重同 id
        List<Item> dedup = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (Item it : out) {
            if (seen.add(it.id())) dedup.add(it);
        }
        return dedup;
    }

    /** 统计可批量自动过的安全项数量 */
    public static int countBatchable(List<Item> items) {
        int n = 0;
        for (Item it : items) {
            if (it.executable() && it.risk() == AssetRisk.SAFE) n++;
        }
        return n;
    }

    /**
     * 服务端批量执行 SAFE 建议（GUI / 命令 / 自动止血）。
     * {@code autoOnly} 时跳过跑分、对比、归因、运维预设等重操作。
     * @return 实际执行条数
     */
    public static int executeAllSafe(ServerLevel level, ServerPlayer player, boolean autoOnly) {
        if (level == null) return 0;
        PhysicsTelemetry.tick(level);
        List<Item> items = analyze(PhysicsTelemetry.snapshot(level));
        int n = 0;
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        for (Item it : items) {
            if (!it.executable() || it.risk() != AssetRisk.SAFE || it.action() == null) continue;
            if (!isBatchableAction(it.action(), autoOnly)) continue;
            String key = it.action().name() + ":" + it.shipId();
            if (!keys.add(key)) continue;
            if (dispatchSafe(level, player, it)) n++;
        }
        return n;
    }

    /** CRIT 自动止血：不含跑分/归因 */
    public static int executeAutoSafe(ServerLevel level, ServerPlayer player) {
        return executeAllSafe(level, player, true);
    }

    private static boolean isBatchableAction(PhysDiagActionPacket.Action a, boolean autoOnly) {
        if (a == PhysDiagActionPacket.Action.AUTO_SAFE) return false;
        if (autoOnly) return isAutoSafeAction(a);
        return switch (a) {
            case BENCH_START, SCORE_START, ATTRIB_AUTO, ATTRIB_CLEAR, OPS_PRESET,
                    BENCH_CANCEL, SCORE_CANCEL -> false;
            default -> true;
        };
    }

    private static boolean isAutoSafeAction(PhysDiagActionPacket.Action a) {
        return switch (a) {
            case TOGGLE_AUTO_SLEEP, TOGGLE_EXTREME, TOGGLE_SOFT,
                    SLEEP_PARKED, FREEZE, CALM_ALL, SYNC_PHYS_ON -> true;
            default -> false;
        };
    }

    private static boolean dispatchSafe(ServerLevel level, ServerPlayer player, Item it) {
        try {
            switch (it.action()) {
                case TOGGLE_AUTO_SLEEP -> {
                    if (ShipQosManager.isAutoSleep()) return false;
                    ShipQosManager.setAutoSleep(true);
                    msg(player, "§a自动休眠：开");
                    return true;
                }
                case TOGGLE_EXTREME -> {
                    if (PhysicsLoadGovernor.isExtremeMode()) return false;
                    PhysicsLoadGovernor.setExtremeMode(true);
                    msg(player, "§a极致外围优化：开");
                    return true;
                }
                case TOGGLE_SOFT -> {
                    if (VSPhysicsSoftTuner.isEnabled()) return false;
                    VSPhysicsSoftTuner.setEnabled(true);
                    msg(player, "§a社区软调档：开");
                    return true;
                }
                case SYNC_PHYS_ON -> {
                    String m = VSPhysicsSoftTuner.setSynchronizePhysics(true);
                    msg(player, m);
                    return true;
                }
                case SLEEP_PARKED -> {
                    int c = ShipQosManager.sleepAllParked(level);
                    msg(player, "§b已休眠停泊/远船 " + c + " 艘");
                    return c > 0;
                }
                case CALM_ALL -> {
                    int c = ShipQosManager.forceCalmAll(level);
                    msg(player, "§b救急收尾 " + c + " 艘");
                    return c > 0;
                }
                case FREEZE -> {
                    if (it.shipId() <= 0 || ShipQosManager.isFrozen(it.shipId())) return false;
                    boolean ok = ShipQosManager.freezeShip(level, it.shipId(),
                            ShipQosManager.FreezeReason.IDLE);
                    if (ok) msg(player, "§b已冻结 #" + it.shipId());
                    return ok;
                }
                default -> {
                    return false;
                }
            }
        } catch (Throwable t) {
            return false;
        }
    }

    private static void msg(ServerPlayer player, String text) {
        if (player != null) player.displayClientMessage(Component.literal(text), false);
    }

    private static Item item(String id, int pri, AssetRisk risk, String title,
                             String cause, String solution,
                             PhysDiagActionPacket.Action action, long shipId, boolean exec) {
        return new Item(id, pri, risk, title, cause, solution, action, shipId, exec && action != null);
    }

    private static String safeName(PhysicsTelemetryShipSample s) {
        String n = s.name();
        if (n == null || n.isEmpty()) return "";
        return n.length() > 12 ? n.substring(0, 11) + "…" : n;
    }
}
