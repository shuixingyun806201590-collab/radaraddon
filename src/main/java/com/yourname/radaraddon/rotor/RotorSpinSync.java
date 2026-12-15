package com.yourname.radaraddon.rotor;

import com.yourname.radaraddon.network.RotorNetwork;
import com.yourname.radaraddon.network.RotorSpinSyncPacket;
import com.yourname.radaraddon.vs2.VsShipCache;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * RS-1：旋翼转速比单独下发给按<strong>世界坐标</strong>在附近的玩家（每只旋翼一份，服务端 tick 路径，顶层类）。
 * <p>
 * 旋翼方块实体在 VS 船坞区块里，Create 的 {@code sendData} 只发给 {@code ChunkMap.getPlayers(船坞区块)}，
 * 也就是 VS 的船区块观察者。VS 执行 unwatch 后不论 {@code untrackChunk} 是否被我们的船坞守卫拦下都会把玩家移出观察者
 * （{@code ChunkManagement.tickChunkLoading} → {@code setExecutedChunkWatchTasks}）。客户端还留着那片区块，
 * 方块实体的 {@code Speed} 停在最后一次快照（常见是 0）：桨不转、客户端不出扬尘。这里不依赖区块追踪。
 * <p>
 * 带宽：转速比变化 ≥ {@link #STEP}‰（或到 / 离 0）且距上次 ≥ {@link #MIN_GAP} tick 才发给范围内所有人；
 * 否则每 {@link #SCAN_EVERY} tick 只补发给新进入范围的玩家。包 ≈ 12 字节。
 */
public final class RotorSpinSync {
    /** VS 默认 shipUnloadDistance = 196；比它略小，范围外的人本来就看不到船坞方块。 */
    public static final double RANGE = 192.0;
    public static final int MIN_GAP = 4;
    public static final int SCAN_EVERY = 20;
    public static final int STEP = 30;

    private int sentMilli = -1;
    private long sentAt = Long.MIN_VALUE / 2;
    private int scan;
    private IntOpenHashSet told = new IntOpenHashSet();

    public static int toMilli(float spin) {
        return Mth.clamp(Math.round(spin * 1000f), 0, RotorSpinSyncPacket.MAX_MILLI);
    }

    /** 新值值得发：首发、到 / 离 0、或变化 ≥ STEP‰。 */
    public static boolean worthSending(int sent, int now) {
        if (sent < 0) return true;
        if (now == sent) return false;
        if (now == 0 || sent == 0 || now == 1000) return true;
        return Math.abs(now - sent) >= STEP;
    }

    public void tick(ServerLevel level, BlockPos pos, float spin) {
        long now = level.getGameTime();
        int milli = toMilli(spin);
        boolean changed = worthSending(sentMilli, milli) && now - sentAt >= MIN_GAP;
        if (!changed && ++scan < SCAN_EVERY) return;
        scan = 0;
        Vec3 world = VsShipCache.getBlockWorldPos(level, pos);
        if (world == null || !Double.isFinite(world.x)) return;
        if (changed) {
            sentMilli = milli;
            sentAt = now;
            told.clear();
        }
        double r2 = RANGE * RANGE;
        IntOpenHashSet inRange = new IntOpenHashSet();
        RotorSpinSyncPacket pkt = null;
        for (ServerPlayer p : level.players()) {
            if (p == null || p.distanceToSqr(world.x, world.y, world.z) > r2) continue;
            inRange.add(p.getId());
            if (told.contains(p.getId())) continue;
            if (pkt == null) pkt = new RotorSpinSyncPacket(pos.immutable(), sentMilli);
            RotorNetwork.sendTo(p, pkt);
        }
        told = inRange;
    }
}
