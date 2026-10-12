package com.yourname.radaraddon.carrier;

/**
 * 航母幽灵机飞行模型与路径规划的公开资料索引（实现旁注）。
 *
 * <h2>1. Dubins 最短路径（改航 / 进场）</h2>
 * <ul>
 *   <li>Wikipedia: <a href="https://en.wikipedia.org/wiki/Dubins_path">Dubins path</a>
 *       — CSC/CCC 六类最优路径</li>
 *   <li>Andy G 教程:
 *       <a href="https://gieseanw.wordpress.com/2012/10/21/a-comprehensive-step-by-step-tutorial-to-computing-dubins-paths/">
 *       Computing Dubins Paths</a></li>
 *   <li>数值公式开源参照:
 *       <a href="https://github.com/AndrewWalker/Dubins-Curves">AndrewWalker/Dubins-Curves</a></li>
 *   <li>实现类: {@link CarrierDubins}</li>
 * </ul>
 *
 * <h2>2. 任务相关转弯半径（BAR）</h2>
 * <ul>
 *   <li>Beyond All Reason —
 *       <a href="https://github.com/beyond-all-reason/Beyond-All-Reason/blob/3151445c/luarules/gadgets/unit_airunitsturnradius.lua">
 *       unit_airunitsturnradius.lua</a>
 *       ：轰炸机在 ATTACK 指令下临时放大 turnRadius，保证投弹航线可预期</li>
 *   <li>WARNO 数据里的 AgilityRadius（飞机半转弯尺度）</li>
 *   <li>实现: {@link CarrierSteer#turnRadiusFor}、
 *       {@link CarrierConfig#TURN_RADIUS_ATTACK_RUN}</li>
 * </ul>
 *
 * <h2>3. Motion Matching 式 mocap 搜帧</h2>
 * <ul>
 *   <li>Ubisoft La Forge —
 *       <a href="https://www.ubisoft.com/en-us/studio/laforge/news/6xXL85Q3bF2vEj76xmnmIu/introducing-learned-motion-matching">
 *       Introducing Learned Motion Matching</a>
 *       ：query = 当前姿态 + 未来轨迹；库中最近邻选帧</li>
 *   <li>综述:
 *       <a href="https://mocaponline.com/blogs/mocap-news/motion-matching-games-guide">
 *       Motion Matching for Games</a></li>
 *   <li>实现类: {@link CarrierMocapMatch}（无神经网络，显式代价）</li>
 * </ul>
 *
 * <h2>5. 盘旋入场（Holding / Loiter 改入）</h2>
 * <ul>
 *   <li>ICAO Doc 8168 / FAA AIM：Direct / Parallel / Offset(Teardrop) —
 *       <a href="https://radionavigator.app/learn/holding/hold-entry">Hold Entry</a>
 *       ：几何过紧时不硬转进圈，先 30° 偏置外拉再切入</li>
 *   <li>UAV loiter：圆内先飞出到半径外再切线（ArduPlane mode_loiter）</li>
 *   <li>实现: {@code armTeardropOutbound} / {@code tickOrbitSoftJoin}</li>
 * </ul>
 *
 * <h2>6. 俯冲轰炸剖面数据</h2>
 * <ul>
 *   <li>NACA ACR-248 / SR-248 (1943) — SBD-1 模拟俯冲攻击时序与航迹：
 *       <a href="https://digital.library.unt.edu/ark:/67531/metadc65195/">UNT</a></li>
 *   <li>几何实现: {@code tickAttackKinematic}（入口高→陡俯冲→投放→拉起）</li>
 * </ul>
 */
public final class CarrierFlightRefs {
    private CarrierFlightRefs() {}
}
