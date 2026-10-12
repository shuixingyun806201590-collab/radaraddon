package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.sensor.EchoRing;
import com.yourname.radaraddon.sensor.EchoRingCache;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 干扰弹金属丝切在 X 波段半波长。回波只在半波和奇数个四分之一波长上起来，
 * 丝长远短于波长时按瑞利区掉到接近零。不逐根算朝向，线径不进公式。
 */
public final class ChaffDipole {

    public static final double X_GHZ = 9.5;
    public static final double C_GHZ = 6.0;
    public static final double KU_GHZ = 15.0;
    /** 低于此不再掷诱偏骰子。 */
    public static final double ROLL_FLOOR = 0.02;
    /**
     * 满谐振时箔条云相当于这么大的回波。机头附近的小回波抢得过，大船侧面抢不过。
     */
    public static final double CLOUD = 1.2;

    private static final double C_LIGHT = 0.299792458;
    /** X 波段半波长，米。 */
    private static final double CUT_M = C_LIGHT / X_GHZ / 2.0;
    private static final double PEAK_WIDTH = 0.045;

    private ChaffDipole() {}

    /** 半波为 1，奇数个 λ/4 为 0.35，细丝平台 0.06，瑞利区 (L/λ)⁴。 */
    public static double response(double ghz) {
        if (ghz < 0.2) return 0.0;
        double r = CUT_M * ghz / C_LIGHT;
        if (r < 0.18) {
            double t = r * r;
            return t * t;
        }
        double peak = peakAt(r, 0.50, 1.0);
        peak = Math.max(peak, peakAt(r, 0.25, 0.35));
        peak = Math.max(peak, peakAt(r, 0.75, 0.35));
        peak = Math.max(peak, peakAt(r, 1.25, 0.35));
        peak = Math.max(peak, peakAt(r, 1.75, 0.35));
        peak = Math.max(peak, peakAt(r, 2.25, 0.35));
        return Math.max(0.06, peak);
    }

    public static boolean worthRolling(double response) {
        return response >= ROLL_FLOOR;
    }

    /** 没有回波圈时为 1。有圈时云 / (云 + 该方位回波)。 */
    public static double contest(double response, float sigma) {
        if (sigma < 0f) return 1.0;
        double cloud = response * CLOUD;
        if (cloud <= 0.0) return 0.0;
        return cloud / (cloud + sigma);
    }

    public static double seekerGhz(ServerLevel level, @Nullable Entity missile, @Nullable AamKind kind, long targetShipId) {
        if (kind == AamKind.VLS_SAM) return C_GHZ;
        if (kind == AamKind.SARH_FOX1) {
            double lit = illuminatorGhz(level, targetShipId);
            return lit > 0.2 ? lit : X_GHZ;
        }
        if (kind != null && kind.isAam() && kind.isRadar()) return X_GHZ;
        String name = missile == null ? "" : missile.getClass().getName().toLowerCase();
        if (name.contains("ku")) return KU_GHZ;
        return X_GHZ;
    }

    /**
     * 已烘焙的回波圈。未涂装的船 {@code radar} 标志是 false，侧面数仍要用来压箔条，所以不走搜索那条入口。
     * @return 没有圈时 -1
     */
    public static float echoSigma(ServerLevel level, long shipId, @Nullable Vec3 seeker, double ghz) {
        if (level == null || shipId == 0L || seeker == null || ghz < 0.2
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return -1f;
        }
        EchoRing ring = EchoRingCache.get(shipId);
        if (ring == null || !ring.complete) return -1f;
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) return -1f;
        Vec3 bow = VS2ReflectionHelper.getShipForward(ship);
        Vec3 up = VS2ReflectionHelper.transformDirectionToWorld(ship, 0, 1, 0);
        if (bow == null) return -1f;
        if (up == null || up.lengthSqr() < 1.0e-8) {
            up = new Vec3(0, 1, 0);
        } else {
            up = up.normalize();
        }
        Vec3 shipPos = VsShipCache.get(level, shipId)
                .map(c -> c.predictedPos(level.getGameTime()))
                .orElse(null);
        if (shipPos == null) shipPos = VS2ReflectionHelper.getShipPos(ship);
        if (shipPos == null) return -1f;
        double tx = seeker.x - shipPos.x;
        double ty = seeker.y - shipPos.y;
        double tz = seeker.z - shipPos.z;
        double len = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (len < 1.0) return -1f;
        double lambda = C_LIGHT / ghz;
        int band = EchoRingCache.bandOf(lambda);
        double elev = Math.toDegrees(Math.asin(clamp((tx * up.x + ty * up.y + tz * up.z) / len)));
        if (Math.abs(elev) > 20.0) return ring.plan[band];
        double bowAng = Math.atan2(bow.z, bow.x);
        double aim = Math.atan2(tz, tx);
        double rel = Math.toDegrees(aim - bowAng);
        while (rel > 180) rel -= 360;
        while (rel < -180) rel += 360;
        int bin = Math.floorMod((int) Math.round(rel / 10.0), EchoRing.AZ);
        return ring.az[band * EchoRing.AZ + bin];
    }

    private static double illuminatorGhz(ServerLevel level, long targetShipId) {
        if (level == null || targetShipId == 0L) return -1.0;
        double found = -1.0;
        for (BlockPos pos : RadarRegistry.getIlluminators(level, targetShipId)) {
            double ghz = ghzOfRadar(level, pos);
            if (ghz > 0.2) found = ghz;
        }
        return found;
    }

    private static double ghzOfRadar(ServerLevel level, BlockPos pos) {
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        BlockPos antPos = null;
        RadarBand band = null;
        if (be instanceof TrackingRadarBlockEntity tracking) {
            antPos = tracking.getBoundAntennaPos();
            band = tracking.getRadarBand();
        } else if (be instanceof SearchRadarBlockEntity search) {
            antPos = search.getBoundAntennaPos();
            band = search.getRadarBand();
        } else if (be instanceof AirborneRadarBlockEntity air) {
            antPos = air.getBoundAntennaPos();
            band = RadarBand.X;
        }
        if (antPos != null) {
            BlockEntity antBe = ExistingBlockEntities.get(level, antPos);
            if (antBe instanceof RadarAntennaBlockEntity ant && ant.hasFeed()) {
                return ant.feedGhz();
            }
        }
        return band == null ? -1.0 : RadarBand.bandCenterGhz(band);
    }

    private static double peakAt(double r, double center, double height) {
        double d = (r - center) / PEAK_WIDTH;
        return height * Math.exp(-d * d);
    }

    private static double clamp(double v) {
        return v < -1.0 ? -1.0 : (v > 1.0 ? 1.0 : v);
    }
}
