package com.yourname.radaraddon.radionet;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** 一架队友机的出勤记录（PL-014 R6）。只在内存（重启时 TAOV 收回所有 AI，退款靠 {@link AirSupportLedger}）。顶层类。 */
public final class AirSupportSortie {
    public static final int SPAWNING = 0, LOITER = 1, GONE = 2, RTB = 3;
    /** 探针里程碑（按发生顺序记 tick）。 */
    public static final List<String> MILESTONES = List.of("生成", "接管", "到达盘旋", "发现目标", "开火", "完成呼叫", "返航", "消失");

    public final long id;
    /** 驾驶员：0 对地攻击、1 战术空战、2 攻击直升机（AirSupportCatalog.DRIVERS）。 */
    public final int driver;
    public final UUID owner;
    public final String ownerName;
    public final ResourceKey<Level> dim;
    public final int iff;
    /** 蓝图（AI_INFO 名，例 jh17）与 TAOV 键（default:jh17）。 */
    public final String blueprint, key, team;
    public final Vec3 anchor;
    // Set only on an explicit passenger request. Consumed once the pilot is available.
    Vec3 shuttleTarget;
    String shuttleGroups;
    public final int cost;
    public final long startTick, untilTick;
    public long shipId;
    UUID logisticsUnit, returnBase;
    boolean radioStock;
    long nextRecall;
    public boolean radioStock() { return radioStock; }
    // Industrial dispatch and radio dispatch both own a roster slot. Only radio calls
    // (including the OP probe) participate in the radio quota and strike picker.
    public int cityMission=-1;
    boolean onRadio() { return cityMission<0 && (radioStock || logisticsUnit==null); }
    String logisticsModel;
    double launchedMass;
    public boolean gunship() { return driver == 2 && blueprint.startsWith("rseji"); }
    public Vec3 exit, rebuildAt;
    public boolean rebuildHold,rebuildPark;
    long replacementTick;
    boolean receiptOnly(){return purged && debt!=null;}
    long launchRetry(String requested){
        return suspending || recovering || destroyed || purged || debt!=null || !requested.equals(logisticsModel)?0:id;
    }
    boolean destroyed,suspending,purged;
    Vec3 lastPosition;
    AirSupportDebt debt,reviewCost;
    boolean recovering,crewAtSave;
    long previousShip,proofPos;
    UUID proof;
    public int state = SPAWNING;
    /** 最近一次呼叫打击的玩家（轮末回报也发给他）。 */
    public UUID lastCaller;
    /** 已打完至少一轮（重启退款用）。 */
    public boolean used;
    /** 探针：每个里程碑首次发生的 tick（-1 = 还没有）。 */
    public final long[] reached = new long[MILESTONES.size()];
    /** 最近一条结束原因（探针）。 */
    public String endWhy = "";
    /** 自检（selftest）出勤：不收费，结束时报告里程碑。 */
    public boolean selftest;
    public final java.util.List<Long> selftestTargets = new java.util.ArrayList<>();
    /** 已提示过的留空节点（{@link AirSupportFuel} 位掩码，只在内存，随架次生灭）。 */
    public int fuelNoted;

    public AirSupportSortie(long id, UUID owner, String ownerName, ResourceKey<Level> dim, int iff, String blueprint, String key,
                            String team, Vec3 anchor, int cost, long startTick, long untilTick) {
        this(id, 0, owner, ownerName, dim, iff, blueprint, key, team, anchor, cost, startTick, untilTick);
    }

    public AirSupportSortie(long id, int driver, UUID owner, String ownerName, ResourceKey<Level> dim, int iff, String blueprint, String key,
                            String team, Vec3 anchor, int cost, long startTick, long untilTick) {
        this.id = id;
        this.driver = driver;
        java.util.Arrays.fill(reached, -1L);
        this.owner = owner;
        this.ownerName = ownerName == null ? "" : ownerName;
        this.dim = dim;
        this.iff = iff;
        this.blueprint = blueprint;
        this.key = key;
        this.team = team == null ? "" : team;
        this.anchor = anchor;
        this.cost = cost;
        this.startTick = startTick;
        this.untilTick = untilTick;
        this.fuelNoted = AirSupportFuel.initial(untilTick - startTick);
    }

    /** 按剩余时间比例的退款（向下取整）。 */
    public int proRata(long now) {
        long total = Math.max(1, untilTick - startTick);
        long left = Math.max(0, Math.min(total, untilTick - now));
        return (int) (cost * left / total);
    }

    /** 记一个里程碑（只记第一次）；返回是否新记。 */
    public boolean reach(int milestone, long now) {
        if (milestone < 0 || milestone >= reached.length || reached[milestone] >= 0) return false;
        reached[milestone] = now;
        return true;
    }

    /** 探针一行：每个里程碑距生成的秒数（未到为 ✗）。 */
    public String milestones() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < reached.length; i++) {
            if (b.length() > 0) b.append(' ');
            b.append(MILESTONES.get(i)).append(reached[i] < 0 ? "✗" : "✓" + Math.round((reached[i] - startTick) / 20.0) + "s");
        }
        return b.toString();
    }

    public String label() {
        return blueprint.toUpperCase(java.util.Locale.ROOT) + "-" + id;
    }
}
