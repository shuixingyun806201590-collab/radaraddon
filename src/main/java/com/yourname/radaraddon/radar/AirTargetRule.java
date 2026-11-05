package com.yourname.radaraddon.radar;

/**
 * AIR-GND-1（用户 11-04"控制区地面单位被机载雷达搜到、被空空弹打掉"）：机载雷达空中模式与空空弹只认"空中目标"。
 * 纯规则，无 Minecraft 依赖；世界读取在 {@link AirTargetCheck}。判定全部复用现有规则，不新造阈值：
 * <ol>
 *   <li>战役单位（虚拟或已实体化）：按种类，战斗机/轰炸机/直升机算空中（PlayerAirFeel.aircraft），舰艇和节点部件
 *       （PAC/雷达/TOR/猎豹/T-72/火箭炮…）不算。</li>
 *   <li>不是 VS 船体的航迹（舰载机幽灵、僚机、诱饵、虚拟目标、未加载的船）：判不出来，按旧行为算空中。</li>
 *   <li>TAOV AI 船读得到黑板类型：以类型为准（TaovAllyIff.isAircraftType，直升机算飞机），与 BAL-2 一致。</li>
 *   <li>其他 VS 船：船底高出地面/海面超过 AIR_CLEARANCE=6 格（CampaignCiws.airborne / CampaignIntel.AIR_CLEARANCE，
 *       T-72 不打飞机用的同一判断）。</li>
 * </ol>
 * 顶层类，勿写内部类型。
 */
public final class AirTargetRule {
    /**
     * 驾驶员 HUD 当前选中的挂架（用户 11-04 裁决：座舱雷达没有对地/对海模式，空中闸按选中武器）：
     * 没选/读不到 = NONE，空空弹 = AAM，其他（反舰雷达弹、AGM、炸弹…）= OTHER。只有 AAM 时雷达画面与锁定只认空中目标。
     */
    public static final int WEAPON_NONE = 0, WEAPON_AAM = 1, WEAPON_OTHER = 2;

    /** 与 CampaignIntel.AIR_CLEARANCE 相同（不另造阈值；测试核对两处一致）。 */
    public static final double AIR_CLEARANCE = 6.0;

    private AirTargetRule() {}

    /**
     * @param campaignAircraft 战役单位：是否飞机；不是战役单位为 null
     * @param vsHull           是否读到了已加载的 VS 船体
     * @param taovAircraft     TAOV 黑板类型是否飞机；没有类型为 null
     * @param airborneByHeight 船底离地/海面是否超过 AIR_CLEARANCE（只在 vsHull 时有意义）
     */
    public static boolean air(Boolean campaignAircraft, boolean vsHull, Boolean taovAircraft, boolean airborneByHeight) {
        if (campaignAircraft != null) return campaignAircraft;
        if (!vsHull) return true;
        if (taovAircraft != null) return taovAircraft;
        return airborneByHeight;
    }

    /** 船底 / 脚底离地面或海面的高度是否算在飞（与 CampaignIntel.airborne(bottom,floor) 同式）。 */
    public static boolean clear(double bottom, double floor) {
        return Double.isFinite(bottom) && Double.isFinite(floor) && bottom - floor > AIR_CLEARANCE;
    }

    /** 生物 / 步行玩家：站着或在水里不算；鞘翅滑翔算；否则按离地高度。 */
    public static boolean livingAir(boolean onGround, boolean inWater, boolean fallFlying, double bottom, double floor) {
        if (onGround || inWater) return false;
        return fallFlying || clear(bottom, floor);
    }

    /** 挂架类别：有选中挂架时按 AirbornePylonSnap.aamFamily()（13/14/16/17/20，命名空空弹映射到 17）。 */
    public static int weaponClass(boolean havePylon, boolean aamFamily) {
        if (!havePylon) return WEAPON_NONE;
        return aamFamily ? WEAPON_AAM : WEAPON_OTHER;
    }

    /** 收到的类别号（网络）规范化：越界当 NONE。 */
    public static int clampWeapon(int raw) {
        return raw == WEAPON_AAM || raw == WEAPON_OTHER ? raw : WEAPON_NONE;
    }

    /** 座舱雷达空中闸：只有选中空空弹时，画面滤地面/水面、拒锁、落地掉锁。NONE / OTHER = 改前行为。 */
    public static boolean airGate(int weaponClass) {
        return weaponClass == WEAPON_AAM;
    }

    /**
     * 座舱雷达是否接受这个目标（画面 / 锁定 / 继续跟踪共用）：没选空空弹 → 照旧；选了空空弹 → 只要空中目标，
     * 已绑定的反辐射辐射源例外。
     */
    public static boolean radarAccepts(int weaponClass, boolean armEmitter, boolean targetAir) {
        return !airGate(weaponClass) || armEmitter || targetAir;
    }

    /**
     * 只打空中目标的弹：机载空空弹（近距 Closemissile、中距 Missile2、远距 Farmissile、命名 AIM-54C/AIM-260A/R-37M）。
     * 单兵/舰载/陆基防空（Antiairmissile、Portableantiair、垂发、SAM）不在内：它们本来就只打飞机，按卡不动。
     */
    public static boolean airOnlyRound(boolean namedAirToAir, boolean airAamClass, boolean manpads) {
        if (namedAirToAir) return true;
        return airAamClass && !manpads;
    }
}
