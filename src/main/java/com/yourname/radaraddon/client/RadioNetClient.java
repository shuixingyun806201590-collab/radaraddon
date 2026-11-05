package com.yourname.radaraddon.client;

import com.yourname.radaraddon.radionet.RadioCallSnap;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioNetSavedData;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** 战术电台客户端缓存。 */
public final class RadioNetClient {

    public static BlockPos radio = BlockPos.ZERO;
    public static RadioStationSnap self;
    public static final List<RadioStationSnap> stations = new ArrayList<>();
    public static final List<RadioMarkSnap> marks = new ArrayList<>();
    public static final List<RadioCallSnap> calls = new ArrayList<>();

    private RadioNetClient() {}

    public static void apply(BlockPos radioPos, RadioStationSnap selfSnap,
                             List<RadioStationSnap> st, List<RadioMarkSnap> mk, List<RadioCallSnap> cl) {
        radio = radioPos == null ? BlockPos.ZERO : radioPos.immutable();
        self = selfSnap;
        stations.clear();
        if (st != null) stations.addAll(st);
        marks.clear();
        if (mk != null) marks.addAll(mk);
        calls.clear();
        if (cl != null) calls.addAll(cl);
    }

    /** 退出/换档时清空，避免地图显示上个存档的网内标记、轮盘用旧电台坐标发包（PL-014 B2）。 */
    public static void clear() {
        radio = BlockPos.ZERO;
        self = null;
        stations.clear();
        marks.clear();
        calls.clear();
    }

    /** 客户端时钟可能略落后于服务端；超过这个差距才当作时钟倒退（换档）。 */
    public static final long CLOCK_SKEW_TICKS = 200L;

    /** 删掉服务端已过期（{@link RadioNetSavedData#TTL_TICKS}）的标记；时钟明显倒退（换档）时也删。 */
    public static void pruneExpired(long gameTime) {
        marks.removeIf(m -> m == null || gameTime + CLOCK_SKEW_TICKS < m.createdTick
                || gameTime - m.createdTick > RadioNetSavedData.TTL_TICKS);
    }

    /** 地图用：先按客户端时钟裁掉过期标记（离开电台后不再收同步，PL-014 B3）。 */
    public static List<RadioMarkSnap> liveMarks() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != null) pruneExpired(mc.level.getGameTime());
        return marks;
    }

    /**
     * R2/D5：独立通道上的按网增量（离开电台后态势图照常更新）。只套用到当前所在网；键：站点坐标、标记代号。
     */
    public static void applyDelta(com.yourname.radaraddon.network.RadioNetDeltaPacket pkt) {
        if (pkt == null || pkt.iff <= 0 || pkt.iff != iff()) return;
        if (pkt.reset) {
            stations.clear();
            marks.clear();
        }
        for (Long gone : pkt.stationGone) stations.removeIf(s -> s.pos != null && s.pos.asLong() == gone);
        for (RadioStationSnap up : pkt.stationUps) {
            stations.removeIf(s -> s.pos != null && s.pos.equals(up.pos));
            if (stations.size() < com.yourname.radaraddon.network.RadioNetDeltaPacket.MAX_LIST) stations.add(up);
        }
        for (Integer gone : pkt.markGone) marks.removeIf(m -> m.code == gone);
        for (RadioMarkSnap up : pkt.markUps) {
            marks.removeIf(m -> m.code == up.code);
            if (marks.size() < com.yourname.radaraddon.network.RadioNetDeltaPacket.MAX_LIST) marks.add(up);
        }
    }

    public static int iff() {
        return self == null ? 0 : self.iff;
    }

    public static int ownMarkCount() {
        if (self == null) return 0;
        int n = 0;
        java.util.UUID me = net.minecraft.client.Minecraft.getInstance().player == null
                ? null : net.minecraft.client.Minecraft.getInstance().player.getUUID();
        if (me == null) return marks.size();
        for (RadioMarkSnap m : marks) {
            if (me.equals(m.owner)) n++;
        }
        return n;
    }

    public static RadioMarkSnap markByCode(int code) {
        for (RadioMarkSnap m : marks) {
            if (m.code == code) return m;
        }
        return null;
    }

    public static RadioMarkSnap firstMarkOfCodes(String csv) {
        if (csv == null || csv.isBlank()) return null;
        for (String part : csv.split(",")) {
            try {
                RadioMarkSnap m = markByCode(Integer.parseInt(part.trim()));
                if (m != null) return m;
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }
}
