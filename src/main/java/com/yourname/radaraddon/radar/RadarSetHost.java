package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarJamVerdict;
import com.yourname.radaraddon.sensor.RadarTrackBank;
import com.yourname.radaraddon.sensor.SensorDisplayField;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * 持有一台雷达机的方块（PL-008 D3a）：搜索雷达 BE 现在实现，操作台核心 D3b 实现。
 * {@link RadarSetScan} / {@link ScanContext#forSearch} / {@link SensorScanOps#fillSearch} 只经这里读写，
 * 不再认 SearchRadarBlockEntity。可变集合直接返回内部实例（只在服务端主线程用）。
 */
public interface RadarSetHost {

    RadarSetState radarSet();

    /** 给操作这台雷达的人一句动作栏提示（操作台核心：坐在席位上的人）；默认不提示。 */
    default void tell(String langKey, Object... args) {}

    /** 雷达机键：搜索雷达 = 方块坐标，核心 = 核心坐标。天线绑定、数据链、包都用它。 */
    BlockPos radarSetPos();

    RadarBand getRadarBand();

    int getBandSwitchCooldown();

    int peekTickCounter();

    float peekLastScanHeading();

    void noteScanHeading(float heading);

    List<ShipScanResult> radarSetResults();

    Map<Long, ShipScanResult> radarSetPainted();

    Map<Long, Integer> radarSetPaintedAt();

    SensorDisplayField sensorField();

    RadarTrackBank sensorTracks();

    @Nullable
    RadarFrame lastSensorFrame();

    void setLastSensorFrame(@Nullable RadarFrame frame);

    RadarJamVerdict getLastJam();

    void setLastJam(RadarJamVerdict jam);

    String effectiveCallsign();

    /** 把当前缓存推给一名观众（不重扫）。 */
    void syncToPlayer(ServerPlayer player);

    void setChanged();

    // 有副作用的 setter（{@link RadarSetDriver#apply} 用）：改状态后各自驱天线 / 重扫 / 同步。
    void setPowered(boolean on);

    void setSearchRadius(int radius);

    void setTws(boolean tws);

    void setSectorCenter(float deg);

    /** {@code set.mark}（PL-008 D3b）：按标线交点选回波，返回 shipId（0 = 无）。旧搜索雷达没有标线，恒 0。 */
    default long markTarget() {
        return 0L;
    }

    default void replaceScanResults(List<ShipScanResult> hits) {
        List<ShipScanResult> list = radarSetResults();
        list.clear();
        if (hits != null) list.addAll(hits);
    }
}
