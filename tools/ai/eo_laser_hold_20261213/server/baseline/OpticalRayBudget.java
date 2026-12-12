package com.yourname.radaraddon.eo;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 光电射线预算（EO-R1 "不卡"）：每个世界每 tick 最多 {@link #RAYS_PER_TICK} 次观测射线。
 * <ul>
 *   <li>有人操作的吊舱（交互）始终执行，但计入用量，保证手感；</li>
 *   <li>后台工作（在飞导引头、AI 预截获、无人吊舱自动任务）超出预算就本 tick 跳过，靠各自记忆滑行，下一 tick 再看；</li>
 *   <li>同一 tick 内同一目标、同一通道、出发点相近（4 格网格）的在飞观测共享结果（齐射时多发弹只打一次射线）。</li>
 * </ul>
 * 只在服务端主线程使用；世界卸载/停服时清理（EoStations）。
 */
public final class OpticalRayBudget {
    public static final int RAYS_PER_TICK = 160;
    private static final Map<ServerLevel, OpticalRayBudget> WORLDS = new IdentityHashMap<>();
    private long tick = Long.MIN_VALUE;
    private int used;
    private final Map<String, OpticalObservation> shared = new HashMap<>();
    /** 累计计数（诊断用）。 */
    public long totalRays, deferred, reused;
    OpticalRayBudget() {}

    public static OpticalRayBudget of(ServerLevel level) {
        OpticalRayBudget b = WORLDS.computeIfAbsent(level, l -> new OpticalRayBudget());
        b.roll(level.getGameTime());
        return b;
    }
    /** 换 tick：用量与共享缓存清零。 */
    void roll(long now) { if (tick != now) { tick = now; used = 0; shared.clear(); } }
    /** 交互工作：一定执行，只记账。 */
    public void charge(int rays) { used += Math.max(0, rays); totalRays += Math.max(0, rays); }
    /** 后台工作：预算够才执行并记账，否则记一次"推迟"。 */
    public boolean tryCharge(int rays) {
        if (used + rays > RAYS_PER_TICK) { deferred++; return false; }
        charge(rays); return true;
    }
    public int used() { return used; }

    /** 在飞导引头的共享观测；预算不足返回 null（调用方按记忆滑行）。 */
    public OpticalObservation observeShared(ServerLevel level, Vec3 origin, OpticalTargetRef target, OpticalChannel channel, long skip, OpticalSensorSpec spec) {
        String key = key(origin, target, channel, skip);
        OpticalObservation hit = shared.get(key);
        if (hit != null) { reused++; return hit; }
        if (!tryCharge(1)) return null;
        OpticalObservation o = OpticalVisibilityService.observe(level, origin, target, channel, skip, spec);
        if (o != null && shared.size() < 512) shared.put(key, o);
        return o;
    }
    /** 共享缓存键：4 格网格 + 通道 + 跳过船 + 目标身份。 */
    static String key(Vec3 origin, OpticalTargetRef t, OpticalChannel c, long skip) {
        return Math.floorDiv((long) Math.floor(origin.x), 4L) + "," + Math.floorDiv((long) Math.floor(origin.y), 4L) + ","
                + Math.floorDiv((long) Math.floor(origin.z), 4L) + "|" + c + "|" + skip + "|" + t.kind() + ":" + t.shipId() + ":"
                + t.entityId() + ":" + t.point();
    }
    public static void clear(ServerLevel level) { WORLDS.remove(level); }
    public static void clearAll() { WORLDS.clear(); }
}

