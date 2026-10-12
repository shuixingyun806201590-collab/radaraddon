package com.yourname.radaraddon.shipyard;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * TAOV AI {@code discard} 后延迟清掉落：Create/VS 可能在 restore 结束后几 tick 才把
 * ItemEntity 放进世界，且船在判死到 discard 之间会滑行——用 discard 当下的战场 AABB
 * 多轮清，比作者固定旧 AABB + 单次 clearItems 更稳。
 * <p>
 * 只删除「discard 开始时还不存在」的物品，保留死亡时 {@code generateLoots} 奖励。
 */
public final class AiDiscardDropCleanup {

    /** discard 当下船世界 AABB 外扩，覆盖滑行边缘与 VS 映射误差 */
    public static final double COMBAT_INFLATE = 48.0;
    public static final double YARD_INFLATE = 16.0;

    private static final int[] DELAY_TICKS = {5, 20, 40, 80};

    private AiDiscardDropCleanup() {}

    public static Set<UUID> snapshotItems(ServerLevel level, AABB box) {
        Set<UUID> ids = new HashSet<>();
        if (level == null || box == null) return ids;
        try {
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box)) {
                if (e != null) ids.add(e.getUUID());
            }
        } catch (Exception ignored) {}
        return ids;
    }

    public static void removeNewItems(ServerLevel level, AABB box, Set<UUID> keep) {
        if (level == null || box == null) return;
        if (keep == null) keep = Set.of();
        try {
            List<ItemEntity> list = level.getEntitiesOfClass(ItemEntity.class, box);
            for (ItemEntity e : list) {
                if (e == null || e.isRemoved()) continue;
                if (keep.contains(e.getUUID())) continue;
                e.discard();
            }
        } catch (Exception ignored) {}
    }

    /**
     * 在 discard 返回后调度：对战场 AABB（及可选船坞 AABB）做多轮延迟真空。
     */
    public static void scheduleDelayed(ServerLevel level, AABB combatBox, Set<UUID> combatKeep,
                                       AABB yardBox, Set<UUID> yardKeep) {
        if (level == null || combatBox == null) return;
        MinecraftServer server = level.getServer();
        if (server == null) return;

        ResourceKey<Level> dim = level.dimension();
        AABB combat = combatBox;
        Set<UUID> cKeep = combatKeep == null ? Set.of() : Set.copyOf(combatKeep);
        AABB yard = yardBox;
        Set<UUID> yKeep = yardKeep == null ? Set.of() : Set.copyOf(yardKeep);
        int now = server.getTickCount();

        for (int delay : DELAY_TICKS) {
            final int d = delay;
            server.tell(new TickTask(now + d, () -> {
                try {
                    ServerLevel sl = server.getLevel(dim);
                    if (sl == null) return;
                    removeNewItems(sl, combat, cKeep);
                    if (yard != null) {
                        removeNewItems(sl, yard, yKeep);
                    }
                } catch (Exception e) {
                    System.err.println("[AiDiscardDropCleanup] delayed+" + d + " failed: " + e.getMessage());
                }
            }));
        }
    }
}
