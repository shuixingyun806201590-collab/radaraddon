package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.shipyard.ShipYardCaptureGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PL-010 活动载具 Forge 事件：阵亡删实例、活动实例拆块/掉落不出物品、开服重建索引、定期清理、登录同步。
 * EventBus 顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EventVehEvents {

    private static final int SWEEP_TICKS = 200;
    private static int tick;

    private EventVehEvents() {}

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        // computeIfAbsent → load → reindex
        EventVehSavedData.get(event.getServer()).reindex();
        tick = 0;
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        EventVehOps.onServerStopped();
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (++tick < SWEEP_TICKS) return;
        tick = 0;
        EventVehOps.sweep(event.getServer());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) EventVehOps.sendState(sp, 0);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        EventVehOps.forget(event.getEntity().getUUID());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        if (event.getEntity() instanceof ServerPlayer sp) EventVehOps.onPlayerDeath(sp, event.getSource());
    }

    /**
     * 拆活动实例方块：取消原破坏，在掉落拦截窗口里直接置空气（容器内容/方块本身都不出物品）。
     * 已被其他保护取消的不动。
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || EventVehIndex.size() == 0) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        BlockPos pos = event.getPos();
        Object ship = VsPhysics.shipAt(level, pos);
        if (ship == null || !EventVehIndex.isEventShip(VsPhysics.shipId(ship))) return;
        event.setCanceled(true);
        ShipYardCaptureGuard.begin();
        try {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        } finally {
            ShipYardCaptureGuard.end();
        }
    }

    /** 兜底：在活动实例船坞里生成的掉落物（爆炸、破坏队列、容器被拆）一律不进世界。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onItemJoin(EntityJoinLevelEvent event) {
        if (EventVehIndex.size() == 0 || event.loadedFromDisk()) return;
        if (!(event.getEntity() instanceof ItemEntity item)) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        Object ship = VsPhysics.shipAt(level, item.blockPosition());
        if (ship != null && EventVehIndex.isEventShip(VsPhysics.shipId(ship))) event.setCanceled(true);
    }
}
