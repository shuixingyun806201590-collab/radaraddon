package com.yourname.radaraddon.carrier;

/** 航母幽灵机常量 */
public final class CarrierConfig {
    public static final double VIEW_RANGE = 800.0;
    /** 1=每 tick 同步；卡顿时会话会自动升到 2–3 */
    public static final int SYNC_INTERVAL = 1;
    /** 平均 tick 超过此毫秒则降同步频率（减轻 MSPT / 包风暴） */
    public static final float SYNC_DEGRADE_MSPT = 48f;
    public static final float SYNC_DEGRADE_HARD_MSPT = 70f;
    public static final int DEFAULT_TEST_COUNT = 4;
    public static final String DEFAULT_MODEL = "warfare_wings:f4u";
    public static final String FALLBACK_MODEL = "immersive_aircraft:biplane";

    /** 指挥台 GUI 可选机型（WW 舰载优先） */
    public static final String[] MODEL_CATALOG = {
            "warfare_wings:f4u",
            "warfare_wings:f6f",
            "warfare_wings:sbd",
            "warfare_wings:a6m",
            "warfare_wings:d4y",
            "warfare_wings:ju87",
            "warfare_wings:il2",
            "warfare_wings:spitfire",
            FALLBACK_MODEL
    };

    /** 内置资源已打包，始终返回完整机型表 */
    public static String[] availableModels() {
        return MODEL_CATALOG.clone();
    }

    public static int modelIndexOf(String modelId) {
        String[] avail = availableModels();
        if (modelId == null || modelId.isEmpty()) return 0;
        for (int i = 0; i < avail.length; i++) {
            if (avail[i].equalsIgnoreCase(modelId)) return i;
        }
        return 0;
    }

    public static String modelAt(int index) {
        String[] avail = availableModels();
        return avail[Math.floorMod(index, avail.length)];
    }

    public static String shortModelName(String modelId) {
        if (modelId == null) return "?";
        int colon = modelId.indexOf(':');
        return colon >= 0 ? modelId.substring(colon + 1) : modelId;
    }

    public static final float MODEL_YAW_OFFSET = 0f;
    public static volatile float runtimeYawOffset = MODEL_YAW_OFFSET;

    /** 盘旋/转弯目标坡度（度）；协调转弯可见压坡 */
    public static final float ORBIT_BANK = 28f;

    public static final double DECK_SLOT_SPACING = 7.0;
    /** 指挥台自动绑定飞行甲板：同 VS 船优先，否则世界距离 ≤ 此值 */
    public static final double DECK_BIND_RANGE = 50.0;
    /** 甲板锚点上方机轮高度 */
    public static final double DECK_ANCHOR_Y = 0.55;
    /** 无飞行甲板时：相对指挥台的默认抬高（回退路径） */
    public static final double DECK_SURFACE_OFFSET = 1.0;
    /** 指挥台明显低于舰顶时，至少抬到距舰顶多少格（避免贴桅杆尖） */
    public static final double DECK_BELOW_SHIP_TOP = 1.5;
    /** 仅当舰顶比指挥台高出这么多时才按舰顶抬甲板（指挥台已在飞行甲板则不抬） */
    public static final double DECK_LIFT_IF_SHIP_TOP_ABOVE = 3.0;
    public static final int LAUNCH_STAGGER = 22;
    /** 滑跑开场：暖车/带刹加油门 tick（约 2s） */
    public static final int LAUNCH_SPOOL_TICKS = 40;
    /** 离地后沿起飞路径再走多少格开始收轮 */
    public static final double GEAR_RETRACT_AFTER_ROLL = 10.0;
    /** 起落架收放速率（每 tick，1=全行程） */
    public static final float GEAR_SLEW = 0.038f;
    /** 已改为「前机停稳再进场」，此常量保留兼容旧引用 */
    public static final int RECALL_STAGGER = 0;

    public static final double GROUND_ROLL_DIST = 32.0;
    public static final double CLIMB_DIST = 75.0;
    public static final double CLIMB_HEIGHT = 24.0;
    public static final double LEVEL_DIST = 28.0;
    public static final double JOIN_ARC_R = 48.0;
    public static final double JOIN_SWEEP_DEG = 95.0;

    public static final double SPEED_ROLL_START = 0.35;
    public static final double SPEED_FLIGHT = 1.05;
    public static final double SPEED_ORBIT = 1.35;
    /** 加速 / 减速分速，全程逼近目标速度，避免段间硬切 */
    public static final double SPEED_ACCEL = 0.010;
    public static final double SPEED_DECEL = 0.008;
    /** 战术改航：飞向新盘旋点时的加速 */
    public static final double SPEED_TRANSIT_ACCEL = 0.018;
    public static final double SPEED_TRANSIT = 1.15;
    /** 距目标圆多近可切入盘旋（径向） */
    public static final double ORBIT_JOIN_SLACK = 10.0;
    /** 入轨航迹夹角（度）；过松会「硬拐进圆」 */
    public static final float ORBIT_JOIN_COURSE_OK = 22f;
    /** 入轨时距目标半径的最大相对偏差（防远距离假入轨） */
    public static final double ORBIT_JOIN_RADIAL_FRAC = 0.28;
    /**
     * 圆内/过近：泪滴外拉到 wantR×此倍数再切线进场。
     * 参照 ICAO holding teardrop / UAV loiter「先飞出再切线」——不可硬贴圆。
     */
    public static final double ORBIT_TEARDROP_OUT_FRAC = 1.35;
    /** 泪滴外拉最长 tick */
    public static final int ORBIT_TEARDROP_MAX_TICKS = 100;
    /** 入轨后软混合 tick：位置/坡度渐变，禁止瞬切盘旋动画 */
    public static final int ORBIT_SOFT_JOIN_TICKS = 70;
    /** 航弹：false=原 mocap 回放（默认）；true=几何俯冲实验路径 */
    public static final boolean ATTACK_KINEMATIC = false;
    /** 几何攻击备用参数（仅 ATTACK_KINEMATIC=true 时用） */
    public static final double ATTACK_KIN_STANDOFF = 200.0;
    public static final double ATTACK_KIN_RELEASE_DIST = 32.0;
    public static final double ATTACK_KIN_ENTRY_ALT = 95.0;
    public static final double ATTACK_KIN_RELEASE_ALT = 22.0;
    public static final float ATTACK_KIN_DIVE_PITCH = -52f;
    public static final float ATTACK_KIN_DIVE_BANK = 12f;
    public static final int ATTACK_KIN_PULLOUT_TICKS = 42;
    /** 出场相位容差（弧度） */
    public static final double ORBIT_EXIT_PHASE_SLACK = 0.18;
    /** 兼容旧调用的偏航速率上限（度/tick）；新逻辑优先用 TURN_RADIUS_* */
    public static final float YAW_RATE_CRUISE = 1.6f;
    public static final float YAW_RATE_TRANSIT = 1.8f;
    public static final float YAW_RATE_ATTACK = 2.2f;
    /** 转向速率参考空速：高于此值转弯变慢 */
    public static final double YAW_RATE_REF_SPEED = 1.05;
    /**
     * 最小转弯半径（格）——固定翼手感核心（WARNO AgilityRadius / Spring turnRadius）。
     * 巡航空速 ~1.35 时 R=55 → 约 1.4°/tick。
     * <p>
     * 任务相关半径（学 Beyond All Reason：攻击时临时放大 turnRadius）—
     * <a href="https://github.com/beyond-all-reason/Beyond-All-Reason/blob/3151445c/luarules/gadgets/unit_airunitsturnradius.lua">
     * BAR unit_airunitsturnradius.lua</a>
     */
    public static final double TURN_RADIUS_CRUISE = 55.0;
    public static final double TURN_RADIUS_TRANSIT = 62.0;
    /** 攻击待机/对正 */
    public static final double TURN_RADIUS_ATTACK = 45.0;
    /**
     * 攻击进线/投弹段：故意更大，保证直线可预期（BAR attackTurnRadius 思路）
     */
    public static final double TURN_RADIUS_ATTACK_RUN = 72.0;
    public static final double TURN_RADIUS_LAND = 38.0;
    /** Dubins 路径前瞻距离（格） */
    public static final double DUBINS_LOOKAHEAD = 14.0;
    /** Motion Matching：join 阶段每隔多少 tick 重搜一次 */
    public static final int MOCAP_MATCH_RESEEK = 20;
    /** 召回 transit 超过此时长（tick）仍未入轨 → 强制进场 */
    public static final int LAND_RECALL_TRANSIT_MAX = 200;
    /** 拉出超时（tick）→ 结束拉出进 mocap/对准 */
    public static final int LAND_EXTEND_MAX_TICKS = 160;
    /** 坡度跟上速率（度/tick） */
    public static final float BANK_RATE = 1.8f;
    /** 航向误差→目标坡度增益（度 bank / 度 heading error） */
    public static final float BANK_ERR_GAIN = 1.15f;
    /** 协调转弯：侧滑上限（度），接近 0 */
    public static final float SIDESLIP_MAX = 4f;
    /** 每度航迹转角掉速（格/tick） */
    public static final double TURN_BLEED = 0.008;
    /** 转弯掉速下限 */
    public static final double TURN_MIN_SPEED = 0.45;
    /** @deprecated 旧名，等同 {@link #TURN_BLEED} */
    public static final double INERTIA_TURN_BLEED = TURN_BLEED;
    /** @deprecated 旧名，等同 {@link #TURN_MIN_SPEED} */
    public static final double INERTIA_MIN_SPEED = TURN_MIN_SPEED;
    /** @deprecated 协调模型不再超前机头 */
    public static final float INERTIA_NOSE_LEAD = 0f;
    /** 盘旋方向：true=相位增加（CCW，与 updateOrbitPose 一致） */
    public static final boolean ORBIT_CCW = true;
    /** /carrier debug 时会话打印改航切点 */
    public static volatile boolean DEBUG_ORBIT = false;

    public static final double ORBIT_RADIUS = 42.0;
    public static final double ORBIT_ALT = 28.0;
    public static final float ORBIT_SPEED = 0.032f;
    public static final float ORBIT_RADIUS_LERP = 0.010f;

    /** 召回：更靠后才开始 */
    public static final double LAND_WAIT_ALONG = -20.0;
    /** 最终进近起点（along）：比这更近（更正）则先飞远拉长 */
    public static final double LAND_FINAL_START = -70.0;
    /**
     * 着舰 Dubins 进近点 along（相对甲板）：在此中线点对正甲板航向后才绑 mocap。
     * 须明显小于 {@link #LAND_FINAL_START}，给转弯/外拉留空间。
     */
    public static final double LAND_IP_ALONG = -140.0;
    /** 接地 along（相对机位再往前一点之前） */
    public static final double LAND_TOUCH_BEFORE_PARK = 6.0;
    public static final float LAND_TURN_RATE = 1.6f;
    public static final double LAND_LINEUP_PULL = 0.04;
    public static final float LAND_ALIGN_YAW_OK = 8f;
    public static final double LAND_ALIGN_SIDE_OK = 12.0;
    /** 进近平飞/浅降高度（相对甲板） */
    public static final double LAND_APPROACH_ALT = 26.0;
    /** mocap 降落：距最近轨帧多远可切入回放（格）；不对齐时禁止硬绑 */
    public static final double LAND_MOCAP_CATCH_DIST = 48.0;
    /** mocap 降落：3D 距小于此才硬跟轨（格） */
    public static final double LAND_MOCAP_JOIN_DIST = 10.0;
    /** mocap 降落：每 tick 向轨位靠拢的比例（仅近距） */
    public static final float LAND_MOCAP_BLEND = 0.12f;
    /** mocap 降落：进场混合每 tick 最大位移（防远处瞬贴） */
    public static final double LAND_MOCAP_JOIN_MAX_STEP = 1.15;
    /** mocap 攻击：3D 距小于此才硬跟轨（格）；须明显小于侧偏，否则 join 后仍会瞬贴 */
    public static final double ATTACK_MOCAP_JOIN_DIST = 3.5;
    /** mocap 攻击：每 tick 向首帧轨位靠拢的比例 */
    public static final float ATTACK_MOCAP_BLEND = 0.12f;
    /** mocap 攻击：进场/跟轨每 tick 最大位移（防瞬移） */
    public static final double ATTACK_MOCAP_JOIN_MAX_STEP = 2.8;
    /** mocap 攻击：硬跟轨每 tick 最大位移 */
    public static final double ATTACK_MOCAP_FOLLOW_MAX_STEP = 3.2;
    /** mocap 攻击：姿态从盘旋混入录制的 tick 数 */
    public static final int ATTACK_MOCAP_ATTITUDE_BLEND = 48;
    /** 航弹：离盘旋外拉/对正 — 最短进线距离（格） */
    public static final double ATTACK_EGRESS_MIN_RUN = 150.0;
    /** 航弹：相对录制 targetAlong 的最小进线比例（勿过高，否则近目标永远进不了攻） */
    public static final double ATTACK_EGRESS_RUN_FRAC = 0.42;
    /** 航弹：对正到位的航向误差（度） */
    public static final float ATTACK_EGRESS_COURSE_OK = 38f;
    /** 航弹：外拉对正最长等待（tick）；超时强制进 mocap */
    public static final int ATTACK_EGRESS_MAX_TICKS = 100;
    /** mocap 攻击：每 tick 最大推进帧（航弹）；防止 scale 大时跳帧 */
    public static final double ATTACK_MOCAP_MAX_DT = 1.25;
    /** mocap 攻击：鱼雷/机炮每 tick 最大推进帧 */
    public static final double ATTACK_MOCAP_MAX_DT_LOW = 1.0;
    /** mocap 着舰：每 tick 最大推进帧 */
    /** 着舰跟轨每 tick 最多推进几帧；>1 仅在 bake 很密时用到 */
    public static final double LAND_MOCAP_MAX_DT = 2.0;
    public static final float FLARE_PITCH = 6f;
    /** 拉平开始：剩余进近距离比例 */
    public static final double LAND_FLARE_REMAIN_FRAC = 0.18;

    public static final double SPEED_APPROACH = 0.88;
    public static final double SPEED_GLIDE = 0.62;
    public static final double SPEED_FLARE = 0.38;
    public static final double SPEED_BRAKE_START = 0.35;
    public static final double SPEED_BRAKE_END = 0.10;

    /**
     * 螺旋桨：每 tick 最小/最大转角（度）。约 1.6–4 转/秒，看起来是转而不是抽。
     * 各状态写的 engineRot 小数被当作油门暗示，再累加进真实角度。
     */
    public static final float PROP_DEG_PER_TICK_MIN = 32f;
    public static final float PROP_DEG_PER_TICK_MAX = 78f;

    /** 攻击：离盘旋错峰（tick）≈2.8s，减轻同航线穿模 */
    public static final int ATTACK_STAGGER = 56;
    /** 多机空袭平行侧偏（格/机位差） */
    public static final double ATTACK_SLOT_CROSS = 9.0;
    /** 开始拉起的水平距离 */
    public static final double ATTACK_PULLUP_RANGE = 90.0;
    /** 转入俯冲：需接近目标上方（仅辅助条件，主条件是爬够高度） */
    public static final double ATTACK_APEX_HORIZ = 28.0;
    /** 俯冲末端投弹：水平距目标 */
    public static final double ATTACK_RELEASE_HORIZ = 18.0;
    /** 俯冲末端投弹：相对拉平高度的余量 */
    public static final double ATTACK_RELEASE_ALT_MARGIN = 8.0;
    /** 进近高度 / 拉起顶点高度（相对目标） */
    public static final double ATTACK_CRUISE_ALT = 32.0;
    public static final double ATTACK_APEX_ALT = 70.0;
    /** 俯冲拉出最低高度（相对目标） */
    public static final double ATTACK_PULL_OUT_ALT = 16.0;
    /** 最短爬升 tick，防止刚抬头就切俯冲 */
    public static final int ATTACK_MIN_CLIMB_TICKS = 45;
    /** 最短俯冲 tick，再允许投弹/拉起 */
    public static final int ATTACK_MIN_DIVE_TICKS = 25;
    public static final float ATTACK_TURN_RATE = 2.4f;
    /** 拉起机头 / 俯冲机头（度，正=抬头） */
    public static final float ATTACK_CLIMB_PITCH = 58f;
    public static final float ATTACK_DIVE_PITCH = -75f;
    public static final float ATTACK_EGRESS_PITCH = 28f;
    public static final double SPEED_ATTACK = 1.10;
    public static final double SPEED_PULLUP = 0.88;
    public static final double SPEED_DIVE = 1.25;
    /** 投弹后回盘旋高度（相对甲板） */
    public static final double ATTACK_EGRESS_ALT = 36.0;
    public static final int BOMB_FUSE = 55;

    /** 机炮扫射：射击间隔 / 单次出击最大连射 / 扫射段时长 */
    public static final int STRAFE_FIRE_INTERVAL = 3;
    /** 单次扫射连射上限（按「齐射」计） */
    public static final int STRAFE_MAX_SHOTS = 48;
    public static final int STRAFE_PASS_TICKS = 90;
    /** 每机机炮弹药容量 */
    public static final int STRAFE_AMMO_PER_PLANE = 300;
    /** 机炮出口速度（格/tick 量级，再 ×20≈CBC 机炮） */
    public static final double STRAFE_MUZZLE = 22.0;
    public static final double STRAFE_FIRE_RANGE = 170.0;
    /** 扫射带半长（格）：弹着区前后跨度 */
    public static final double STRAFE_BAND_HALF = 80.0;
    /**
     * 弹着超前补偿（格）：25° 下压时落点在机头前方，
     * 开火窗中心相对目标后移这么多，才能让目标落在弹着区中间。
     */
    public static final double STRAFE_IMPACT_LEAD = 42.0;
    /** 每齐射枪口数（过多同 tick 刷实体会抖） */
    public static final int STRAFE_BARRELS = 2;
    /** 机炮弹相对机头额外下压角（度） */
    public static final float STRAFE_FIRE_DEPRESS_DEG = 25f;
    /** 机炮弹寿命（tick）≈5 秒 */
    public static final int STRAFE_PROJECTILE_LIFE = 100;
    /** 鱼雷/机炮进线后投放或扫射的相对目标高度（格） */
    public static final double TORPEDO_RELEASE_ALT = 10.0;
    /** 鱼雷录制轨起始相对高度很大时，进线高度映射上限降幅 */
    public static final double TORPEDO_MAX_DESCEND = 48.0;

    /** 测试：航母弹库不扣减（甲板补弹无限） */
    public static final boolean BOMB_STOCK_INFINITE = false;

    /** 着舰后周转（tick）才能再起飞 · 5s */
    public static final int TURNAROUND_TICKS = 100;
    /** 每架挂弹上限（航弹） */
    public static final int BOMBS_PER_PLANE = 2;
    /** 鱼雷机：一机一雷 */
    public static final int TORPEDOES_PER_PLANE = 1;
    /** 甲板补弹间隔（3 秒） */
    public static final int BOMB_RELOAD_TICKS = 60;
    /** 弹药库上限 */
    public static final int BOMB_STOCK_MAX = 64;
    public static final int BOMB_STOCK_DEFAULT = 16;
    /** 甲板最大机位 */
    public static final int MAX_SLOTS = 8;

    /** 默认高爆航弹；穿甲航弹 = aphe_bomb；航空鱼雷 = racked_torpedo（CBCMS）；机炮 = autocannon */
    public static final String BOMB_HE = "he_bomb";
    public static final String BOMB_APHE = "aphe_bomb";
    public static final String BOMB_TORPEDO = "racked_torpedo";
    public static final String BOMB_GUN = "autocannon";
    /** @deprecated 用 CarrierBlockEntity / CarrierSession 存弹种；保留兼容旧调用 */
    @Deprecated
    public static volatile String runtimeBombKind = BOMB_HE;

    /** 0=碰炸 1=延时（CBC timed_fuze / FuzeTimer） */
    public static final int FUZE_IMPACT = 0;
    public static final int FUZE_TIMED = 1;
    /** @deprecated 用 CarrierBlockEntity / CarrierSession 存引信 */
    @Deprecated
    public static volatile int runtimeFuzeMode = FUZE_IMPACT;

    public static boolean isTorpedo(String kind) {
        if (kind == null) return false;
        String k = kind.toLowerCase();
        return BOMB_TORPEDO.equals(k) || k.contains("torpedo") || k.contains("torp");
    }

    public static boolean isGun(String kind) {
        if (kind == null) return false;
        String k = kind.toLowerCase();
        return BOMB_GUN.equals(k) || "gun".equals(k) || k.contains("autocannon") || k.contains("strafe");
    }

    /** 航弹/鱼雷挂载上限；机炮挂载不使用此值（见 ammoPerPlane） */
    public static int bombsPerPlane(String kind) {
        if (isGun(kind)) return 0;
        return isTorpedo(kind) ? TORPEDOES_PER_PLANE : BOMBS_PER_PLANE;
    }

    /** HUD / 中队弹药上限：机炮用机炮弹容量 */
    public static int ammoPerPlane(String kind) {
        if (isGun(kind)) return STRAFE_AMMO_PER_PLANE;
        return bombsPerPlane(kind);
    }

    public static String normalizeBombKind(String kind) {
        if (kind == null || kind.isEmpty()) return BOMB_HE;
        if (isGun(kind)) return BOMB_GUN;
        if (isTorpedo(kind)) return BOMB_TORPEDO;
        if (BOMB_APHE.equals(kind) || "ap".equalsIgnoreCase(kind) || "ap_bomb".equalsIgnoreCase(kind)) {
            return BOMB_APHE;
        }
        return BOMB_HE;
    }

    /** HE → AP → 鱼雷 → 机炮 → HE */
    public static String nextBombKind(String kind) {
        String k = normalizeBombKind(kind);
        if (BOMB_HE.equals(k)) return BOMB_APHE;
        if (BOMB_APHE.equals(k)) return BOMB_TORPEDO;
        if (BOMB_TORPEDO.equals(k)) return BOMB_GUN;
        return BOMB_HE;
    }

    public static String bombKind() {
        return runtimeBombKind == null || runtimeBombKind.isEmpty() ? BOMB_HE : runtimeBombKind;
    }

    public static void setBombKind(String kind) {
        runtimeBombKind = normalizeBombKind(kind);
    }

    public static String bombKindLabel() {
        return bombKindLabel(bombKind());
    }

    public static String bombKindLabel(String kind) {
        String k = normalizeBombKind(kind);
        if (BOMB_GUN.equals(k)) return "机炮";
        if (BOMB_TORPEDO.equals(k)) return "航空鱼雷";
        if (BOMB_APHE.equals(k)) return "穿甲航弹";
        return "高爆航弹";
    }

    public static String bombKindShort(String kind) {
        String k = normalizeBombKind(kind);
        if (BOMB_GUN.equals(k)) return "炮";
        if (BOMB_TORPEDO.equals(k)) return "雷";
        if (BOMB_APHE.equals(k)) return "AP";
        return "HE";
    }

    public static int fuzeMode() {
        return runtimeFuzeMode == FUZE_TIMED ? FUZE_TIMED : FUZE_IMPACT;
    }

    public static void setFuzeMode(int mode) {
        runtimeFuzeMode = mode == FUZE_TIMED ? FUZE_TIMED : FUZE_IMPACT;
    }

    public static String fuzeModeLabel() {
        return fuzeMode() == FUZE_TIMED ? "延时引信" : "碰炸引信";
    }

    /** 近距：全 BBModel；超过此距离降动画；超过 FAR 强制 Fallback */
    public static final double RENDER_LOD_MID = 120.0;
    public static final double RENDER_LOD_FAR = 400.0;
    /** 同帧最多画多少架全模 BBModel */
    public static final int RENDER_FULL_MODEL_CAP = 12;

    public static float yawOffset() {
        return runtimeYawOffset;
    }

    private CarrierConfig() {}
}
