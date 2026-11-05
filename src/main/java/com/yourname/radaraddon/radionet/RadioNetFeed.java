package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.network.RadioNetChannel;
import com.yourname.radaraddon.network.RadioNetDeltaPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按网增量态势图（PL-014 R2，用户 11-05 D5）：最近 {@link #SUBSCRIBE_TICKS} 内用过本网电台/对讲机的玩家，
 * 不在电台旁也能每 {@link #FLUSH_EVERY} tick 收到本网站点/标记的变化（只发变了的与删掉的）。
 * 订阅在每次全量同步时建立/续期（{@code RadioNetOps.send}），并以那次全量内容作为基准。服务器线程。
 */
public final class RadioNetFeed {

    public static final long SUBSCRIBE_TICKS = 5L * 60L * 20L;
    public static final int FLUSH_EVERY = 10;

    private static final Map<UUID, RadioNetFeedSub> SUBS = new ConcurrentHashMap<>();

    private RadioNetFeed() {}

    /** 全量同步刚发给 {@code player}：建立/续期订阅，并把这次发的内容记为基准。iff≤0 取消订阅。 */
    public static void subscribed(ServerPlayer player, ServerLevel sl, @Nullable BlockPos radio, int iff,
                                  List<RadioStationSnap> stations, List<RadioMarkSnap> marks) {
        if (player == null || sl == null) return;
        UUID id = player.getUUID();
        if (iff <= 0) {
            SUBS.remove(id);
            return;
        }
        RadioNetFeedSub sub = SUBS.get(id);
        if (sub == null || sub.iff != iff || !sub.dim.equals(sl.dimension())) {
            sub = new RadioNetFeedSub(sl.dimension(), iff);
            SUBS.put(id, sub);
        }
        sub.lastUse = sl.getGameTime();
        sub.self = radio == null ? null : radio.immutable();
        // 全量包已经替换了客户端的列表：以它为基准，下一次只发差异。
        sub.reset = false;
        sub.stations.clear();
        for (RadioStationSnap s : stations) sub.stations.put(s.pos.asLong(), stationHash(s));
        sub.marks.clear();
        for (RadioMarkSnap m : marks) sub.marks.put(m.code, markHash(m));
    }

    /** 每 {@link #FLUSH_EVERY} tick 由事件类对每个在线玩家调用；有变化才发包。返回发出的包（测试用），否则 null。 */
    @Nullable
    public static RadioNetDeltaPacket flush(ServerPlayer player) {
        if (player == null) return null;
        RadioNetFeedSub sub = SUBS.get(player.getUUID());
        if (sub == null) return null;
        ServerLevel sl = player.serverLevel();
        long now = sl.getGameTime();
        if (!sub.dim.equals(sl.dimension()) || now < sub.lastUse || now - sub.lastUse > SUBSCRIBE_TICKS) {
            SUBS.remove(player.getUUID());
            return null;
        }
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(now);
        RadioStationSnap self = sub.self == null ? null : RadioNetIndex.get(sl, sub.self);
        List<RadioStationSnap> stations = RadioNetView.stations(RadioNetIndex.sameIff(sl, sub.iff), self, sub.iff);
        List<RadioMarkSnap> marks = RadioNetView.marks(data.marks, sub.iff, player.getUUID());
        RadioNetDeltaPacket pkt = diff(sub, stations, marks);
        if (pkt.isEmpty()) return null;
        RadioNetChannel.sendTo(player, pkt);
        return pkt;
    }

    /** 当前视图与已发内容比较，更新基准并给出增量。 */
    static RadioNetDeltaPacket diff(RadioNetFeedSub sub, List<RadioStationSnap> stations, List<RadioMarkSnap> marks) {
        boolean reset = sub.reset;
        if (reset) {
            sub.stations.clear();
            sub.marks.clear();
        }
        List<RadioStationSnap> sUps = new ArrayList<>();
        Map<Long, Long> sNow = new HashMap<>();
        for (RadioStationSnap s : stations) {
            long key = s.pos.asLong();
            long h = stationHash(s);
            sNow.put(key, h);
            Long old = sub.stations.get(key);
            if (old == null || old != h) sUps.add(s);
        }
        List<Long> sGone = new ArrayList<>();
        for (Long key : sub.stations.keySet()) if (!sNow.containsKey(key)) sGone.add(key);
        List<RadioMarkSnap> mUps = new ArrayList<>();
        Map<Integer, Long> mNow = new HashMap<>();
        for (RadioMarkSnap m : marks) {
            long h = markHash(m);
            mNow.put(m.code, h);
            Long old = sub.marks.get(m.code);
            if (old == null || old != h) mUps.add(m);
        }
        List<Integer> mGone = new ArrayList<>();
        for (Integer code : sub.marks.keySet()) if (!mNow.containsKey(code)) mGone.add(code);
        sub.stations.clear();
        sub.stations.putAll(sNow);
        sub.marks.clear();
        sub.marks.putAll(mNow);
        sub.reset = false;
        return new RadioNetDeltaPacket(sub.iff, reset, sUps, sGone, mUps, mGone);
    }

    /** 站点指纹：世界坐标按整格，船上站点随船移动一格以上才算变化。 */
    static long stationHash(RadioStationSnap s) {
        return Objects.hash(s.iff, s.callsign, s.shipId, s.shipSlug,
                (long) Math.floor(s.wx), (long) Math.floor(s.wy), (long) Math.floor(s.wz));
    }

    static long markHash(RadioMarkSnap m) {
        return Objects.hash(m.owner, m.ownerName, m.code, m.x, m.y, m.z, m.createdTick, m.affiliation, m.function, m.source);
    }

    /** 续订阅，不发包（背负电台背在身上 = 一直"在电台旁"）。没有订阅就什么都不做。 */
    public static void touch(UUID player, long now) {
        RadioNetFeedSub sub = player == null ? null : SUBS.get(player);
        if (sub != null && now >= sub.lastUse) sub.lastUse = now;
    }

    public static void forget(UUID player) {
        if (player != null) SUBS.remove(player);
    }

    public static boolean subscribedTo(UUID player, int iff) {
        RadioNetFeedSub sub = player == null ? null : SUBS.get(player);
        return sub != null && sub.iff == iff;
    }

    /** 本网当前的订阅者（{@link #SUBSCRIBE_TICKS} 内用过本网电台/对讲机），给服务器侧文字提示用（队友机留空）。不发包、不续期。 */
    public static List<UUID> listeners(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, int iff, long now) {
        List<UUID> out = new ArrayList<>();
        if (dim == null || iff <= 0) return out;
        for (Map.Entry<UUID, RadioNetFeedSub> e : SUBS.entrySet()) {
            RadioNetFeedSub sub = e.getValue();
            if (sub.iff == iff && sub.dim.equals(dim) && now >= sub.lastUse && now - sub.lastUse <= SUBSCRIBE_TICKS) out.add(e.getKey());
        }
        return out;
    }

    public static int size() {
        return SUBS.size();
    }

    public static void clear() {
        SUBS.clear();
    }
}
