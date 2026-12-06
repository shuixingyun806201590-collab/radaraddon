package com.yourname.radaraddon.ai;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;

/** Only work destined for TAOV's nonexistent client; never changes tickets or VS watchers. */
public final class AiPilotClientWork {
    private static final String TYPE = "com.verr1.taov.unstable.blocks.AiBoundFakePlayer";
    private static long chunkPasses, entityPasses;
    private AiPilotClientWork() {}
    public static boolean headless(ServerPlayer player) {
        return player instanceof FakePlayer && TYPE.equals(player.getClass().getName());
    }
    /** Vanilla adds one to this value for its chunk-send loops. -1 leaves at most the old/new centre. */
    public static int sendLoopRadius(int original, ServerPlayer player) {
        if (!headless(player)) return original;
        chunkPasses++;
        return -1;
    }
    /** Keep this entity's updatePlayers(real viewers), omit all other entities being sent TO the fake player. */
    public static ObjectCollection<?> selfTracker(Int2ObjectMap<?> trackers, ServerPlayer player) {
        entityPasses++;
        Object self = trackers.get(player.getId());
        return self == null ? ObjectLists.emptyList() : ObjectLists.singleton(self);
    }
    public static String counters() {
        return "TAOV假人客户端工作裁剪：区块发送遍历=" + chunkPasses + "，实体观察者遍历=" + entityPasses
            + "（累计命中，不是FPS成绩；坐标/加载票/VS观察者保持原流程）";
    }
}
