package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.sensor.IlluminateKind;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * 发波质量是馈源照射效率。同一面锅收发，回波信噪比乘它的平方。
 * 测角用波束宽度除以信噪比的平方根；远距回波按距离四次方变弱。
 */
public final class RadarWaveQuality {

    /** 转圈搜索探测扇面半角。 */
    public static final float DWELL_MIN = 6f;
    public static final float DWELL_MAX = 36f;
    /** 单脉冲误差斜率，文献里大约 1.5–1.9。 */
    private static final double MONOPULSE_K = 1.6;
    private static final double MONOPULSE_CAP = 48.0;
    private static final double SEARCH_CAP = 80.0;

    private RadarWaveQuality() {}

    /** HPBW 贴着锅张角时最高。 */
    public static float tx(float hpbw, int blocks, float feedAlong) {
        double dish = Math.sqrt(Math.max(1, blocks));
        double req = RadarAperture.requiredIllumDeg(dish, Math.max(0.75f, feedAlong));
        return RadarAperture.illuminEfficiency(hpbw, req);
    }

    /** 界面没有馈源距离时，按天线偏好的约 4 格估算锅张角。 */
    public static float txFromKnobs(float hpbw, int blocks) {
        return tx(hpbw, blocks, 4f);
    }

    /** 回波功率按发波质量的平方掉。 */
    public static float echoMul(float txQuality) {
        float q = Mth.clamp(txQuality, 0.35f, 1f);
        return Mth.clamp(q * q, 0.12f, 1f);
    }

    public static float dwellHalf(float physicalHalfDeg) {
        return Mth.clamp(physicalHalfDeg, DWELL_MIN, DWELL_MAX);
    }

    /** 锁定这艘船的照射雷达里，发波最好的那面。没有锁则 1。 */
    public static float lockEchoMul(ServerLevel level, long shipId) {
        if (level == null || shipId == 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 1f;
        Set<BlockPos> consoles = RadarRegistry.getIlluminators(level, shipId);
        if (consoles.isEmpty()) return 1f;
        float best = 0f;
        boolean any = false;
        for (BlockPos console : consoles) {
            RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, console);
            if (ant == null || !ant.hasFeed()) continue;
            any = true;
            best = Math.max(best, echoMul(ant.illuminEta()));
        }
        return any ? best : 1f;
    }

    /**
     * 中制导横向误差（格）。火控按单脉冲拆波束，搜索照射只知道目标在扫描线里。
     * 弹上末制导不走这里。
     */
    public static double midcourseBlocks(ServerLevel level, long shipId, double targetDist) {
        if (level == null || shipId == 0L || targetDist < 16.0
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return 0.0;
        }
        IlluminatePulse pulse = SensorIlluminateIndex.highest(level, shipId);
        // 末制导脉冲挂在目标船上，别的弹一开导引头就会盖过火控。偏差是否停用由弹自己的距离决定。
        boolean monopulse = pulse == null || pulse.kind != IlluminateKind.SEARCH;
        Set<BlockPos> consoles = RadarRegistry.getIlluminators(level, shipId);
        if (consoles.isEmpty()) return 0.0;
        double best = Double.MAX_VALUE;
        boolean any = false;
        for (BlockPos console : consoles) {
            RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, console);
            if (ant == null || !ant.hasFeed()) continue;
            double blocks = offsetBlocks(level, ant, shipId, targetDist, monopulse);
            if (blocks < best) best = blocks;
            any = true;
        }
        return any ? best : 0.0;
    }

    private static double offsetBlocks(ServerLevel level, RadarAntennaBlockEntity ant, long shipId,
                                       double targetDist, boolean monopulse) {
        RadarBand band = RadarBand.fromGHz(ant.feedGhz());
        float half = Math.max(DWELL_MIN, ant.searchHalfDeg(band));
        double radarRange = radarRange(level, ant, shipId, targetDist);
        float snr = echoSnr(level, ant, shipId, band, radarRange);
        double snrLin = 20.0 * Math.pow(Math.max(0.05f, snr) / SearchEchoQuality.GUIDE_MIN, 2.0);
        double sigmaDeg;
        if (monopulse) {
            double split = MONOPULSE_K * Math.sqrt(Math.max(1.0, 2.0 * snrLin));
            sigmaDeg = half / Math.max(2.0, split);
            sigmaDeg = Math.min(sigmaDeg, 8.0);
        } else {
            sigmaDeg = half / Math.sqrt(12.0) / Math.max(0.35, snr);
            sigmaDeg = Math.min(sigmaDeg, 14.0);
        }
        double meters = radarRange * Math.tan(Math.toRadians(sigmaDeg));
        double cap = monopulse ? MONOPULSE_CAP : SEARCH_CAP;
        return Math.min(cap, Math.max(0.0, meters));
    }

    /** 方位误差长在雷达到目标的距离上，不跟导弹还剩多远走。 */
    private static double radarRange(ServerLevel level, RadarAntennaBlockEntity ant, long shipId, double fallback) {
        var snap = VsShipCache.get(level, shipId);
        if (snap.isPresent() && snap.get().pos() != null) {
            return Math.max(32.0, ant.feedWorldPos().distanceTo(snap.get().pos()));
        }
        return Math.max(32.0, fallback);
    }

    private static float echoSnr(ServerLevel level, RadarAntennaBlockEntity ant, long shipId,
                                 RadarBand band, double radarRange) {
        double rMax = Math.max(64.0, ant.detectRange());
        double r = Math.max(32.0, radarRange);
        float snr = 0.7f;
        var snap = VsShipCache.get(level, shipId);
        if (snap.isPresent() && snap.get().pos() != null) {
            Vec3 pos = snap.get().pos();
            Vec3 vel = snap.get().vel() != null ? snap.get().vel() : Vec3.ZERO;
            double vol = Math.abs(snap.get().dx() * snap.get().dy() * snap.get().dz());
            if (vol < 800.0) vol = 800.0;
            Vec3 origin = ant.feedWorldPos();
            var ship = new com.yourname.radaraddon.vs2.ShipScanResult(
                    shipId, pos, vel, snap.get().dx(), snap.get().dy(), snap.get().dz(),
                    vol, Math.max(snap.get().dx(), Math.max(snap.get().dy(), snap.get().dz())),
                    r, null, false);
            snr = SearchEchoQuality.of(origin, ship, level, band, rMax, false, false).snr();
        }
        snr *= echoMul(ant.illuminEta());
        double r4 = Math.pow(Math.min(1.0, (0.72 * rMax) / r), 4.0);
        snr *= (float) Math.max(0.22, r4);
        return Mth.clamp(snr, 0.08f, 1f);
    }
}
