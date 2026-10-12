package com.yourname.radaraddon.carrier;

import net.minecraft.resources.ResourceLocation;

/**
 * 航母会话中的单机状态。
 * 独立顶层类（非 CarrierSession 嵌套），避免 Forge ModuleClassLoader 下嵌套类热更/加载失败。
 */
final class CarrierSimPlane {
    int id;
    ResourceLocation modelId;
    int slot;
    /** 0=未编队；1..MAX=中队号 */
    int squadronId;
    String bombKind = CarrierConfig.BOMB_HE;
    int fuzeMode = CarrierConfig.FUZE_IMPACT;
    /** NaN=绕甲板；有限值=战术盘旋中心 */
    double orbitCx = Double.NaN;
    double orbitCz = Double.NaN;
    /** 正在飞向新盘旋点（非圆周运动） */
    boolean orbitTransit;
    /** 改航/召回 transit 已持续 tick（超时强制进场） */
    int xferTicks;
    /** 着舰拉出已持续 tick */
    int landExtendTicks;
    /** 出击跟踪 VS 船；0=定点 */
    long trackShipId;
    /** 机上挂弹 0..bombsPerPlane(bombKind) */
    int bombsLoaded;
    /** 机炮挂载弹药 0..STRAFE_AMMO_PER_PLANE（仅 BOMB_GUN） */
    int gunAmmo;
    /** 甲板补弹读秒 */
    int reloadTicks;
    CarrierPlaneState state = CarrierPlaneState.DECK;
    int launchDelay;
    /** 起飞暖车剩余 tick（delay 结束后、滑跑前） */
    int launchSpool;
    /**
     * 起落架：1=放下（可见），0=收起。WW/IA 模型用 variable.gear_state 缩放轮子。
     */
    float gearState = 1f;
    boolean pendingRecall;
    int recallDelay;
    /** 解散强制返航：跳过沿舰 along 门禁 */
    boolean forceLand;
    /** 着舰完成后清 squadronId（解散空中机） */
    boolean clearSquadronOnLand;
    /** 着舰后周转冷却 */
    int turnaroundTicks;
    /** 出击时已预留弹药（未投弹中止可退库） */
    boolean reservedBomb;
    /** 本次攻击为鱼雷低空投放（用鱼雷 mocap） */
    boolean torpedoRun;
    /** 机炮挂载：走鱼雷对正 + 攻击直线，直线上连射 */
    boolean strafeRun;
    int strafeShots;
    int strafeFireCooldown;
    /** 扫射直线已飞过距离 / 进线时距目标 / 锁定飞行高度 */
    double strafeAlong;
    double strafeTgtDist;
    double strafeFlatY;
    float phase;
    double radius = CarrierConfig.ORBIT_RADIUS;
    double orbitAlt = CarrierConfig.ORBIT_ALT;
    double targetRadius = CarrierConfig.ORBIT_RADIUS;
    double targetOrbitAlt = CarrierConfig.ORBIT_ALT;
    /** 切向/航迹速度（格/tick），全程加速度逼近目标 */
    double moveSpeed;
    double targetMoveSpeed = CarrierConfig.SPEED_FLIGHT;
    CarrierPath path;
    double pathDist;
    double rollDistEnd;
    /** 0=ALIGN/EXTEND 1=GLIDE 2=BRAKE */
    int landStage;
    boolean extending;
    double approachAlt;
    double glideStartAlong;
    double glideStartY;
    /** 攻击：mocap 回放 */
    int attackStage;
    int attackDelay;
    int attackPhaseTicks;
    /** mocap 回放时间（帧索引浮点） */
    double mocapTick;
    boolean mocapBound;
    /** 降落：已混合贴合轨，开始推进帧 */
    boolean mocapJoined;
    /** 每 tick 名义推进（帧）；实际再被 MAX_DT 钳制 */
    double mocapStep = 1.0;
    /** @deprecated 浮点时间后不再使用；保留字段避免旧反射/NBT 惊讶 */
    @Deprecated
    double mocapCarry;
    /** 攻击：切入高度偏置（盘旋高 − 录制首帧相对高），爬升中淡出 */
    double mocapAltBias;
    double mocapRecStartAlt;
    double mocapApexAlt;
    /** 鱼雷/机炮：录制投放高度（相对目标），用于高度映射 */
    double mocapReleaseAlt;
    double landAlongStart;
    double attackCrossBias;
    int orbitRejoinTicks;
    boolean bombReleased;
    double targetX, targetY, targetZ;
    double attackOriginX, attackOriginY, attackOriginZ;
    double attackFwdX, attackFwdZ, attackRightX, attackRightZ, attackScale;
    float attackApproachYaw;
    /** 本段攻击中最近水平距；-1=未记录 */
    double attackClosestHoriz = -1;
    double x, y, z;
    double prevX, prevY, prevZ;
    float yaw, pitch, roll;
    /**
     * 航迹角（body deg，未加模型 yawOffset）：速度方向。
     * 稳态要求 yaw(render) ≈ course + yawOffset。
     */
    float course;
    /**
     * 改航阶段：0=无/已并入 1=沿旧圆走到出场点 2=直线航渡到进场点。
     */
    int xferStage;
    double xferExitX, xferExitZ;
    double xferEntryX, xferEntryZ;
    float xferLegCourse;
    float xferExitPhase;
    float xferEntryPhase;
    double xferOldCx = Double.NaN, xferOldCz = Double.NaN, xferOldR;
    String xferKind = "";
    float engineRot;
    /** Dubins 改航轨（null=旧切线逻辑） */
    CarrierDubins.Path dubinsPath;
    /** 已沿 Dubins 走过的世界弧长 */
    double dubinsS;
    /** Motion Matching 下次允许重搜的 tick 门闩 */
    int mocapReseekAt;
    /**
     * 入轨软混合剩余 tick：&gt;0 时不硬贴圆周，径向修正+姿态渐变。
     * 参照飞行员建立盘旋：先切线再逐渐压坡/靠半径。
     */
    int orbitSoftTicks;
}
