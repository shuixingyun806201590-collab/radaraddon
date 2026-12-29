package com.yourname.radaraddon.eo;

/**
 * 光电（EO）唯一的调参表（EO-R1，用户 10-19）。以前散在吊舱、导引头、AI 预截获里的同类数值统一到这里。
 * <ul>
 *   <li>两个"同一目标"容差语义不同：{@link #SURFACE_HIT_TOLERANCE} 判"这条射线打中的就是这块表面"（只容忍浮点误差）；
 *       {@link #SAME_SPOT_TOLERANCE} 判"运动载机先后两次看到的是同一个地面点"（远距离两次取样会差一格多）。</li>
 *   <li>吊舱是广角可变焦（70°×变焦），弹上导引头是窄视场（10°）：同一目标在导引头里像素更多，所以导引头用固定窄视场规格。</li>
 *   <li>记忆与外推一致：记忆多久就最多外推多久，记忆结束就丢锁滑行（不会冻结在一个点上继续飞）。</li>
 * </ul>
 */
public final class OpticalTuning {
    private OpticalTuning() {}
    /** 射线命中点与被观测点的距离上限（0.2 格）。 */
    public static final double SURFACE_HIT_TOLERANCE = 0.2, SURFACE_HIT_TOLERANCE_SQ = SURFACE_HIT_TOLERANCE * SURFACE_HIT_TOLERANCE;
    /** 同一地面点跨帧容差（2 格）。 */
    public static final double SAME_SPOT_TOLERANCE = 2.0, SAME_SPOT_TOLERANCE_SQ = SAME_SPOT_TOLERANCE * SAME_SPOT_TOLERANCE;

    /** 吊舱：广角 70°（乘变焦），720 线；II 型 1080 线。 */
    public static final double POD_FOV_DEGREES = 70.0;
    public static final int POD_PIXELS = 720, POD2_PIXELS = 1080;
    // 弹上导引头：窄视场固定规格，见 OpticalSensorSpec.WEAPON_SEEKER（10°，720 线）。

    /** 目标须在吊舱画面中心 0.55 个半视场内（画面边缘的不算跟踪）。 */
    public static final double POD_VIEW_GATE = 0.55;
    /** 挂架光轴 40° 内才算"挂架看得见"，否则只能吊舱指引发射。 */
    public static final double RACK_FIELD_DEGREES = 40.0;
    /** 在飞导引头视锥半角（相对速度方向）。 */
    public static final double FLIGHT_CONE_DEGREES = 60.0;
    public static final double TV_LASER_FLIGHT_CONE_DEGREES = 135.0;

    /** 光学测量距离上限（可见性服务 MAX_RANGE 取此值）；客户端世界瞄点允许多 64 格余量（镜头前伸与载机移动）。 */
    public static final double ACQUIRE_RANGE = 5000.0, AIM_POINT_RANGE = ACQUIRE_RANGE + 64.0;

    /** 默认激光编码与协同组（北约常用 1688）；所有激光消费者用"编码 + 组"同一规则匹配。 */
    public static final int DEFAULT_LASER_CODE = 1688, DEFAULT_LASER_GROUP = 0;

    /** 导引头：截获后记忆 20 tick；吊舱指引发射、尚未弹上截获时记忆 60 tick（与吊舱自身 3 秒记忆一致）。外推上限 = 记忆。 */
    public static final int WEAPON_MEMORY_TICKS = 20, CUE_MEMORY_TICKS = 60;
    /** 在飞导引头每 2 tick 观测一次（按弹 UUID 错开）。 */
    public static final int SEEKER_OBSERVATION_TICKS = 2;
    /** 远程激光火箭离光斑和照射器都超过 600 格时收不到回波。 */
    public static final double FAR_LASER_RECEIVE = 600.0;

    /** 记忆窗口（是否吊舱指引、是否已弹上截获）。 */
    public static int memoryTicks(boolean podCue, boolean captured) { return podCue && !captured ? CUE_MEMORY_TICKS : WEAPON_MEMORY_TICKS; }
    /** 外推时长：不超过记忆窗口；超出记忆返回 -1（丢锁）。 */
    public static long extrapolationTicks(long age, int memory) { return age < 0 || age > memory ? -1 : age; }
}
