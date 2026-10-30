package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.network.ScanDataPacket;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 雷达机状态 → {@link ScanDataPacket}（PL-008 D3a）。字段与次序同 D3a 前 {@code SearchRadarBlockEntity.emitScan}；
 * 包类本身不改。搜索雷达用方块坐标发，核心用核心坐标发。
 */
public final class RadarSetEmit {

    private RadarSetEmit() {}

    public static ScanDataPacket packet(BlockPos pos, Vec3 origin, List<ShipScanResult> results, int radius,
                                        boolean jammed, RadarSetState s, String callsign, RadarBand band,
                                        float sweepHeading, int bandCd, boolean feedOk, int aperture,
                                        float physicalHalfDeg, @Nullable RadarFrame frame,
                                        float freqGhz, float feedHpbw, int apW, int apH) {
        return ScanDataPacket.create(pos, origin, results, radius, jammed,
                s.powered, s.warmingUp, s.warmUpTicks, s.coolingDown, s.coolDownTicks, callsign,
                band, mode(s), sweepHeading, bandCd, s.iffCode,
                feedOk, aperture, physicalHalfDeg, frame,
                freqGhz, feedHpbw, apW, apH);
    }

    public static SearchRadarBlockEntity.RadarMode mode(RadarSetState s) {
        return s.tws ? SearchRadarBlockEntity.RadarMode.TWS : SearchRadarBlockEntity.RadarMode.SCAN;
    }

    /** TWS 发扇区中心，SCAN 发本次波束方位。 */
    public static float sweepHeading(RadarSetState s, float beamHeading) {
        if (s.tws) return s.sectorCtr;
        return beamHeading;
    }

    /** 显示量程：min(档位, 口径) 夹在 [近盲区, 上限]。 */
    public static int radius(RadarSetState s, double maxRange) {
        int r = (int) Math.round(Math.min(s.searchRadius, maxRange));
        return Math.max(CombatRangeConfig.SEARCH_MIN_EFFECTIVE, Math.min(CombatRangeConfig.SEARCH_MAX, r));
    }
}
