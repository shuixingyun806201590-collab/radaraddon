package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ScreenShakePacket;
import com.yourname.radaraddon.network.TinnitusPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 火炮后坐力系统 —— 只认本模组炮弹（巨炮 naval_* 等）。CBC / CBCMS 原版弹不叠反冲、震颤、耳鸣。
 * 同一 VS 船短时间内多炮同时开火超过阈值时，触发玩家视角震颤与耳鸣效果。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class CannonRecoilSystem {

    /** 统计窗口：5 tick 内 */
    private static final int RECOIL_WINDOW_TICKS = 5;
    /** 阶乘增长上限，防止数值爆炸 */
    private static final double FACTORIAL_CAP = 1000.0;

    private static final Map<CannonType, Integer> THRESHOLDS = Map.of(
            CannonType.BIG, 6,
            CannonType.DUAL, 9,
            CannonType.RACKED, 12,
            CannonType.TORPEDO, 15
    );

    /** 基础单门炮反冲系数（占炮弹速度的比例） */
    private static final Map<CannonType, Double> BASE_RECOIL = Map.of(
            CannonType.BIG, 0.03,
            CannonType.DUAL, 0.0225,
            CannonType.RACKED, 0.015,
            CannonType.TORPEDO, 0.012
    );

    private static final Map<ResourceKey<Level>, Map<Long, ShipFireStats>> STATS = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;

        Entity entity = event.getEntity();
        if (!com.yourname.radaraddon.BreadMissileVsSafety.isRadaraddonEntity(entity)) return;
        CannonType type = detectCannonType(entity);
        if (type == null) return;

        Vec3 vel = entity.getDeltaMovement();
        if (vel.lengthSqr() < 0.01) return;

        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, entity.blockPosition());
        if (ship == null) return;

        long shipId = VS2ReflectionHelper.getShipId(ship);
        long tick = sl.getGameTime();

        // 统计窗口内当前计数
        Map<Long, ShipFireStats> levelStats =
                STATS.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>());
        ShipFireStats stats = levelStats.computeIfAbsent(shipId, k -> new ShipFireStats());
        stats.addFire(type, tick, RECOIL_WINDOW_TICKS);
        int count = stats.getCount(type);

        // 指数级（阶乘）后坐力：第 n 发炮弹 = n! × 基础反冲
        double factorial = factorialCapped(count);
        double base = BASE_RECOIL.get(type);
        Vec3 recoil = vel.scale(-base * factorial);
        VsPhysics.applyDeltaV(ship, recoil);

        // 检查阈值
        int threshold = THRESHOLDS.get(type);
        if (count >= threshold && !stats.hasTriggered(type)) {
            stats.markTriggered(type);
            applyThresholdEffects(ship, type, sl, count, factorial);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.level instanceof ServerLevel sl)) return;
        Map<Long, ShipFireStats> levelStats = STATS.get(sl.dimension());
        if (levelStats == null) return;
        long now = sl.getGameTime();
        levelStats.entrySet().removeIf(e -> e.getValue().isExpired(now, RECOIL_WINDOW_TICKS));
        if (levelStats.isEmpty()) STATS.remove(sl.dimension(), levelStats);
    }

    public static void clearDimension(ResourceKey<Level> dimension) {
        if (dimension != null) STATS.remove(dimension);
    }

    private static CannonType detectCannonType(Entity entity) {
        String className = entity.getClass().getName().toLowerCase();
        if (className.contains("dualcannon")) return CannonType.DUAL;
        if (className.contains("racked")) return CannonType.RACKED;
        if (className.contains("torpedo")) return CannonType.TORPEDO;
        if (className.contains("bigcannon") || className.contains("autocannon")) return CannonType.BIG;
        return null;
    }

    private static double factorialCapped(int n) {
        if (n <= 1) return 1.0;
        double result = 1.0;
        for (int i = 2; i <= n; i++) {
            result *= i;
            if (result >= FACTORIAL_CAP) return FACTORIAL_CAP;
        }
        return result;
    }

    private static void applyThresholdEffects(Object ship, CannonType type, net.minecraft.world.level.Level level, int count, double factorial) {
        // 额外随机反冲力（基于阶乘）
        Vec3 randomRecoil = new Vec3(
                (Math.random() - 0.5) * factorial * 0.05,
                (Math.random() - 0.5) * factorial * 0.03,
                (Math.random() - 0.5) * factorial * 0.05
        );
        VsPhysics.applyDeltaV(ship, randomRecoil);

        // 给船上玩家发送震颤与耳鸣
        if (!(level instanceof ServerLevel serverLevel)) return;
        long shipId = VS2ReflectionHelper.getShipId(ship);
        AABB shipAABB = VS2ReflectionHelper.getShipAABB(ship);
        AABB expanded = shipAABB != null ? shipAABB.inflate(5.0) : null;

        float intensity = Math.min(2.0f, (float) (factorial * 0.003));
        int duration = Math.min(60, 20 + count * 2);

        for (ServerPlayer player : serverLevel.players()) {
            Object playerShip = VS2ReflectionHelper.getShipManagingPos(level, player.blockPosition());
            if (playerShip != null && VS2ReflectionHelper.getShipId(playerShip) == shipId) {
                RadarAddonNetwork.sendToClient(player, new ScreenShakePacket(intensity, duration));
                RadarAddonNetwork.sendToClient(player, new TinnitusPacket(duration));
            }
        }
    }

}
