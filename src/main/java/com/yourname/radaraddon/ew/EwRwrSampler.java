package com.yourname.radaraddon.ew;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.ScanExposureRegistry;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.combat.RwrScan;
import com.yourname.radaraddon.guidance.RadiatingEmitterEntry;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.guidance.RadiatingEmitterKind;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.sensor.IlluminateKind;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 被动 RWR：侦收正在辐射的搜索/火控，不要求对方已经把本舰画进接触表。
 */
public final class EwRwrSampler {
    public static final double CUE_HALF_DEG = 32.0;
    public static final int DF_SEARCH_TICKS = 100;
    public static final int DF_FCR_TICKS = 28;

    private EwRwrSampler() {}

    public static void sample(ServerLevel sl, long ownShipId, Vec3 ownPos, EwRwrOut out) {
        if (out == null) return;
        out.clear();
        if (sl == null || ownPos == null || ownShipId == 0) return;

        byte[] sectors = new byte[8];
        double bestFcr = Double.MAX_VALUE;
        double bestSrch = Double.MAX_VALUE;

        // "Locked" means a fire-control radar is locked on THIS ship: the lock comes from a TRACK/SARH illumination addressed to our ship id
        // (SensorIlluminateIndex), never from merely being near a radar in tracking mode (that told every RWR within ESM_FCR it was locked).
        IlluminatePulse onMe = SensorIlluminateIndex.highest(sl, ownShipId);
        long lockSource = onMe != null && onMe.rank() >= 2 && onMe.sourceId != ownShipId ? onMe.sourceId : Long.MIN_VALUE;
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(sl).values()) {
            if (e == null || e.kind() == RadiatingEmitterKind.JAMMER) continue;
            if (e.shipId() == ownShipId) continue;
            BlockPos rf = e.rf();
            if (!IncomingMunitionFilter.isHostileRadarSource(sl, ownShipId, rf)) continue;
            Vec3 rp = RadiatingEmitterIndex.worldPos(sl, e.pos());
            if (rp == null) continue;
            double dist = Math.hypot(rp.x - ownPos.x, rp.z - ownPos.z);
            // A tracking radar locked on someone else shows up like a search radar here (present, bearing), not as a lock on us.
            boolean fcr = e.kind() == RadiatingEmitterKind.TRACKING && e.shipId() == lockSource;
            double max = fcr ? CombatRangeConfig.ESM_FCR : CombatRangeConfig.ESM_SEARCH_RADAR;
            if (dist > max) continue;
            byte kind = fcr ? EwRwrOut.FCR : EwRwrOut.SEARCH;
            double bearing = fuzz(Math.toDegrees(Math.atan2(rp.z - ownPos.z, rp.x - ownPos.x)),
                    dist, ownShipId, sl.getGameTime(), fcr);
            int sector = sector8(bearing);
            if (kind > sectors[sector]) sectors[sector] = kind;
            if (fcr && dist < bestFcr) {
                bestFcr = dist;
                stamp(out, sector, 2, true, (byte) 2, rf, e.shipId(), rp, bearing);
            } else if (!fcr && out.threatLevel < 2 && dist < bestSrch) {
                bestSrch = dist;
                stamp(out, sector, 1, false, (byte) 1, rf, e.shipId(), rp, bearing);
            }
        }

        for (BlockPos illuminator : RadarRegistry.getIlluminators(sl, ownShipId)) {
            if (!IncomingMunitionFilter.isHostileRadarSource(sl, ownShipId, illuminator)) continue;
            Vec3 rp = VsShipCache.getBlockWorldPos(sl, illuminator);
            double dist = Math.hypot(rp.x - ownPos.x, rp.z - ownPos.z);
            if (dist > CombatRangeConfig.ESM_FCR) continue;
            double bearing = fuzz(Math.toDegrees(Math.atan2(rp.z - ownPos.z, rp.x - ownPos.x)),
                    dist, ownShipId, sl.getGameTime(), true);
            int sector = sector8(bearing);
            if (EwRwrOut.FCR > sectors[sector]) sectors[sector] = EwRwrOut.FCR;
            if (dist <= bestFcr) {
                bestFcr = dist;
                Object rShip = VS2ReflectionHelper.getShipManagingPos(sl, illuminator);
                long sid = rShip == null ? 0L : VS2ReflectionHelper.getShipId(rShip);
                stamp(out, sector, 2, true, (byte) 3, illuminator, sid, rp, bearing);
            }
        }

        if (out.threatLevel < 2) {
            var exposure = ScanExposureRegistry.getExposure(sl, ownShipId);
            if (exposure != null
                    && IncomingMunitionFilter.isHostileRadarSource(sl, ownShipId, exposure.radarPos())) {
                Vec3 rp = VsShipCache.getBlockWorldPos(sl, exposure.radarPos());
                double dist = Math.hypot(rp.x - ownPos.x, rp.z - ownPos.z);
                if (dist <= CombatRangeConfig.ESM_SEARCH_RADAR) {
                    double bearing = fuzz(Math.toDegrees(Math.atan2(rp.z - ownPos.z, rp.x - ownPos.x)),
                            dist, ownShipId, sl.getGameTime(), false);
                    int sector = sector8(bearing);
                    if (EwRwrOut.SEARCH > sectors[sector]) sectors[sector] = EwRwrOut.SEARCH;
                    if (out.threatLevel < 1) {
                        Object rShip = VS2ReflectionHelper.getShipManagingPos(sl, exposure.radarPos());
                        long sid = rShip == null ? 0L : VS2ReflectionHelper.getShipId(rShip);
                        stamp(out, sector, 1, false, (byte) 1, exposure.radarPos(), sid, rp, bearing);
                    }
                }
            }
        }

        IlluminatePulse pulse = SensorIlluminateIndex.highest(sl, ownShipId);
        if (pulse != null && pulse.sourceId != ownShipId) {
            boolean friend = pulse.sourceId != 0L && IffRegistry.isFriend(sl, ownShipId, pulse.sourceId);
            if (!friend) {
                if (pulse.rank() >= 2) {
                    out.locked = true;
                    out.threatLevel = Math.max(out.threatLevel, 2);
                    if (out.rwrKind < 2) out.rwrKind = SensorIlluminateIndex.kindByte(pulse);
                } else if (pulse.kind == IlluminateKind.SEARCH && out.rwrKind == 0) {
                    out.rwrKind = 1;
                    out.threatLevel = Math.max(out.threatLevel, 1);
                }
            }
        }

        var inbound = RwrScan.nearestInbound(sl, ownShipId, ownPos, CombatRangeConfig.ESM_MISSILE);
        if (inbound != null) {
            int s = inbound.sector8();
            if (s >= 0 && s < 8) sectors[s] = EwRwrOut.MSL;
        }

        out.packed = pack(sectors);
        if (out.rwrKind == 0 && out.threatLevel == 2) out.rwrKind = 2;
        if (out.rwrKind == 0 && out.threatLevel == 1) out.rwrKind = 1;
    }

    public static RadiatingEmitterEntry nearestInCue(ServerLevel sl, long ownShipId, Vec3 ownPos,
                                                     float cueDeg, boolean preferFcr) {
        if (sl == null || ownPos == null || ownShipId == 0) return null;
        RadiatingEmitterEntry bestFcr = null;
        RadiatingEmitterEntry bestSrch = null;
        double fcrD = Double.MAX_VALUE;
        double srchD = Double.MAX_VALUE;
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(sl).values()) {
            if (e == null || e.kind() == RadiatingEmitterKind.JAMMER) continue;
            if (e.shipId() == ownShipId) continue;
            if (!IncomingMunitionFilter.isHostileRadarSource(sl, ownShipId, e.rf())) continue;
            Vec3 rp = RadiatingEmitterIndex.worldPos(sl, e.pos());
            if (rp == null) continue;
            double dist = ownPos.distanceTo(rp);
            if (dist > CombatRangeConfig.ESM_SEARCH_RADAR) continue;
            double brg = Math.toDegrees(Math.atan2(rp.z - ownPos.z, rp.x - ownPos.x));
            if (absDeltaDeg(brg, cueDeg) > CUE_HALF_DEG) continue;
            boolean fcr = e.kind() == RadiatingEmitterKind.TRACKING;
            if (fcr && dist < fcrD) {
                fcrD = dist;
                bestFcr = e;
            } else if (!fcr && dist < srchD) {
                srchD = dist;
                bestSrch = e;
            }
        }
        if (preferFcr && bestFcr != null) return bestFcr;
        if (bestFcr != null && fcrD < srchD * 1.15) return bestFcr;
        return bestSrch != null ? bestSrch : bestFcr;
    }

    public static int sector8(double angleDeg) {
        double a = wrapDeg(angleDeg);
        return (int) ((a + 22.5) / 45.0) % 8;
    }

    public static double wrapDeg(double a) {
        a %= 360.0;
        if (a < 0) a += 360.0;
        return a;
    }

    public static double absDeltaDeg(double a, double b) {
        double d = Math.abs(wrapDeg(a) - wrapDeg(b));
        return d > 180.0 ? 360.0 - d : d;
    }

    public static int pack(byte[] sectors) {
        int p = 0;
        if (sectors == null) return 0;
        for (int i = 0; i < 8 && i < sectors.length; i++) {
            p |= (sectors[i] & 0xF) << (i * 4);
        }
        return p;
    }

    public static int sectorKind(int packed, int sector) {
        if (sector < 0 || sector > 7) return 0;
        return (packed >>> (sector * 4)) & 0xF;
    }

    private static void stamp(EwRwrOut out, int sector, int level, boolean locked, byte kind,
                              BlockPos pos, long ship, Vec3 world, double bearing) {
        out.threatDir = sector;
        out.threatLevel = level;
        out.locked = locked;
        out.rwrKind = kind;
        out.radarPos = pos;
        out.radarShipId = ship;
        out.radarWorld = world;
        out.bearingDeg = bearing;
    }

    private static double fuzz(double angle, double dist, long shipId, long tick, boolean fcr) {
        double max = fcr ? 2.4 + Math.min(4.0, dist / 1800.0) : 4.0 + Math.min(6.0, dist / 1200.0);
        long h = shipId * 2654435761L ^ (tick / (fcr ? 30L : 50L));
        double u = ((h & 0xffff) / 65535.0) * 2.0 - 1.0;
        return angle + u * max;
    }
}
