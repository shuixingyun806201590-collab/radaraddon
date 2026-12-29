package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.DeceptionRegistry;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.ScanExposureRegistry;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.sensor.ClutterSample;
import com.yourname.radaraddon.sensor.IlluminateKind;
import com.yourname.radaraddon.ew.AiGroundEwIndex;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarJamRules;
import com.yourname.radaraddon.sensor.RadarJamVerdict;
import com.yourname.radaraddon.sensor.RadarKernel;
import com.yourname.radaraddon.sensor.RadarQuery;
import com.yourname.radaraddon.sensor.RadarQueryMode;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.sensor.SensorBody;
import com.yourname.radaraddon.sensor.SensorCore;
import com.yourname.radaraddon.sensor.SensorJamSource;
import com.yourname.radaraddon.sensor.SensorSnapshot;
import com.yourname.radaraddon.sensor.SensorDisplayField;
import com.yourname.radaraddon.sensor.SensorMath;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Platform glue: kernel query ↔ search / airborne / STT / pitbull / IR. */
public final class SensorScanOps {

    private SensorScanOps() {}

    /** Vehicle seats use a real unbound dish. STT retains its actual beam; the requested id cannot turn the query. */
    public static RadarFrame vehicleFrame(ServerLevel sl,ScanContext ctx,long target) {
        if(!SensorCore.enabled() || ctx==null || !ctx.physicalAntenna || !ctx.feedOk) return RadarFrame.empty();
        SensorPlatform.ingest(sl,ctx.origin,ctx.maxRange);
        RadarQuery q=queryFrom(ctx,sl,target==0?RadarQueryMode.RWS:RadarQueryMode.STT);
        q.focusId=target;
        if(target!=0) q.halfAzDeg=ctx.physicalHalfDeg;
        q.rayBudget=24;
        q.overlay=overlays(sl,ctx,ctx.origin,ctx.maxRange);
        RadarFrame frame=SensorCore.query(q);
        com.yourname.radaraddon.campaign.CampaignIntel.observe(sl,ctx.origin,ctx.ownShipId,frame);
        for(var pulse:frame.illuminates) SensorIlluminateIndex.publish(sl,pulse);
        return frame;
    }

    public static boolean fillSearch(RadarSetHost be, ServerLevel sl, BlockPos pos, ScanContext ctx) {
        if (!SensorCore.enabled() || be == null || sl == null || ctx == null) return false;
        Vec3 origin = ctx.origin;
        double range = ctx.maxRange;
        SensorPlatform.ingest(sl, origin, range);
        RadarQuery q = searchQuery(be, sl, pos, ctx);
        q.overlay = overlays(sl, ctx, origin, range);
        RadarFrame raw = SensorCore.query(q);
        com.yourname.radaraddon.campaign.CampaignIntel.observe(sl, origin, ctx.ownShipId, raw);
        be.setLastJam(raw.jam);
        // C10-4: hold/merge on game ticks so pause does not mint new observations.
        RadarFrame shown = be.sensorField().merge(raw, sl.getGameTime());
        be.setLastSensorFrame(shown);
        List<ShipScanResult> hits = new ArrayList<>();
        for (RadarSpan s : shown.spans) {
            if (!s.friend && !s.pdPass && s.pd < 0.28f) continue;
            double dist = origin.distanceTo(new Vec3(s.cx, s.cy, s.cz));
            hits.add(new ShipScanResult(s.shipId, new Vec3(s.cx, s.cy, s.cz),
                    new Vec3(s.vx, s.vy, s.vz), s.dx, s.dy, s.dz, s.volume,
                    Math.max(s.dx, Math.max(s.dy, s.dz)), dist, s.type, s.friend));
            if (!s.friend) ScanExposureRegistry.register(sl, s.shipId, pos);
        }
        be.replaceScanResults(hits);
        RadarQueryMode mode = q.mode;
        be.sensorTracks().update(raw, be.peekTickCounter(), mode);
        for (var p : raw.illuminates) {
            SensorIlluminateIndex.publish(sl, p);
        }
        return true;
    }

    /**
     * Search-radar kernel query as {@link #fillSearch} sends it, without overlays or ingest.
     * {@code /radarsight} plans its terrain rays from this so they match the live clutter map.
     */
    public static RadarQuery searchQuery(RadarSetHost be, ServerLevel sl, BlockPos pos, ScanContext ctx) {
        RadarQuery q = queryFrom(ctx, sl, RadarQueryMode.RWS);
        if (be.radarSet().tws) {
            q.mode = RadarQueryMode.TWS;
            q.halfAzDeg = be.radarSet().sectorHalf;
        }
        q.rayBudget = SensorTickGate.shouldRun(sl, pos) ? 48 : 24;
        return q;
    }

    public static RadarFrame fillAirborne(AirborneRadarBlockEntity be, ServerLevel sl, ScanContext ctx) {
        // Loyal wingman (WingmanSensorTick): its own target logic, picture unchanged by AIR-GND-1.
        RadarFrame[] both = fillAirborneDwell(be, sl, ctx, false);
        return both == null ? null : both[1];
    }

    /**
     * AR-1：{raw, shown}。raw 只有这一次驻留波束照到的目标（光栅扫描按它刷新航迹档），
     * shown 是合进显示场的画面（包里的扫描场仍用它）。
     */
    public static RadarFrame[] fillAirborneDwell(AirborneRadarBlockEntity be, ServerLevel sl, ScanContext ctx,
                                                 boolean airOnly) {
        if (!SensorCore.enabled() || be == null || sl == null || ctx == null) return null;
        Vec3 origin = ctx.origin;
        SensorPlatform.ingest(sl, origin, ctx.maxRange);
        RadarQueryMode mode = RadarQueryMode.RWS;
        AirborneRadarBlockEntity.AirborneMode am = be.getMode();
        if (am == AirborneRadarBlockEntity.AirborneMode.STT) {
            mode = RadarQueryMode.STT;
        } else if (am == AirborneRadarBlockEntity.AirborneMode.TWS) {
            mode = RadarQueryMode.TWS;
        }
        RadarQuery q = queryFrom(ctx, sl, mode);
        q.maxRange = ctx.maxRange;
        q.overlay = overlays(sl, ctx, origin, ctx.maxRange);
        // Radar locks only: an EO head-aim lock must never become an STT focus (it would illuminate the target).
        if (mode == RadarQueryMode.STT && !be.getRadarLockedShipIds().isEmpty()) {
            q.focusId = be.getRadarLockedShipIds().get(0);
        }
        if (q.focusId == 0L) q.focusId = be.getPrimaryRadarLockId();
        fillJamFields(q, sl, ctx.ownShipId, origin, true, true);
        q.trace = AirborneRadarDiagnostics.beginQuery(be, sl);
        RadarFrame raw = SensorCore.query(q);
        com.yourname.radaraddon.campaign.CampaignIntel.observe(sl, origin, ctx.ownShipId, raw);
        // AIR-GND-1: campaign map intel above still sees ground units; the air picture / track file / HUD do not.
        if (airOnly) {
            boolean tracedSpan = q.trace != null && raw.spanOf(q.trace.targetId) != null;
            raw = AirTargetCheck.airOnly(sl, raw);
            if (tracedSpan && raw.spanOf(q.trace.targetId) == null) {
                q.trace.typeFiltered = true;
                q.trace.stage = "typeFilter";
            }
        }
        RadarFrame shown = be.sensorField().merge(raw, sl.getGameTime()); // C10-4 game ticks, not wall clock.
        be.setLastSensorFrame(shown);
        for (var p : raw.illuminates) SensorIlluminateIndex.publish(sl, p);
        return new RadarFrame[]{raw, shown};
    }

    /** AR-1 dwell for the cockpit radar: AIR-GND-1 drops ground / surface tracks only while an AAM is selected. */
    public static RadarFrame[] fillAirborneDwell(AirborneRadarBlockEntity be, ServerLevel sl, ScanContext ctx) {
        return fillAirborneDwell(be, sl, ctx, be != null && be.airGate());
    }

    public static Vec3 lockAim(ServerLevel sl, Vec3 radarPos, long shipId, Vec3 fallback, ScanContext ctx) {
        if (sl != null && shipId != 0 && fallback != null) {
            Vec3 vel = Vec3.ZERO;
            var ship = com.yourname.radaraddon.vs2.VsShipCache.get(sl, shipId);
            if (ship.isPresent()) vel = ship.get().vel();
            Vec3 decoy = com.yourname.radaraddon.ew.EwPodIndex.decoyAim(sl, shipId, radarPos, fallback, vel);
            if (decoy != null) return decoy;
        }
        RadarSpan s = lockSpan(sl, radarPos, shipId, ctx);
        if (s != null) return new Vec3(s.cx, s.cy, s.cz);
        return fallback;
    }

    /** STT kernel span for this ship. Same-tick ingest is OK; SensorRf lock path still must not ingest. */
    public static RadarSpan lockSpan(ServerLevel sl, Vec3 radarPos, long shipId, ScanContext ctx) {
        if (!SensorCore.enabled() || sl == null || radarPos == null || shipId == 0) return null;
        try {
            double range = ctx != null ? ctx.maxRange : 4000;
            SensorPlatform.ingest(sl, radarPos, range);
            RadarQuery q = trackingQuery(sl, radarPos, shipId, ctx);
            RadarFrame f = SensorCore.query(q);
            com.yourname.radaraddon.campaign.CampaignIntel.observe(sl,radarPos,q.ownId,f);
            return f.spanOf(shipId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean kernelSees(ServerLevel sl, Vec3 radarPos, long shipId, ScanContext ctx) {
        RadarSpan s = lockSpan(sl, radarPos, shipId, ctx);
        return s != null && (s.friend || s.pdPass || s.pd >= 0.28f);
    }

    public static boolean pitbullSees(ServerLevel sl, Vec3 pos, Vec3 dir, double halfCone, double range, long shipId) {
        return pitbullSees(sl, pos, dir, halfCone, range, shipId, null);
    }

    public static boolean pitbullSees(ServerLevel sl, Vec3 pos, Vec3 dir, double halfCone, double range,
                                      long shipId, net.minecraft.world.entity.Entity missile) {
        return pitbullSees(sl,pos,dir,halfCone,range,shipId,missile,1,null);
    }

    /** Strict receivers require a current measured echo. Cone-only and remembered RF cannot start an active lock. */
    public static boolean pitbullSees(ServerLevel sl, Vec3 pos, Vec3 dir, double halfCone, double range,
                                      long shipId, net.minecraft.world.entity.Entity missile, double receiverJamScale,
                                      java.util.function.Predicate<RadarFrame> receiver) {
        if (sl == null || pos == null || dir == null || shipId == 0) return false;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
        boolean airToAir = AirTargetCheck.airOnly(missile);
        if (airToAir && OwnAirframe.isOwn(sl,
                com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(missile), shipId)) return false;
        Vec3 tgt = com.yourname.radaraddon.radar.RadarContactResolve.pos(sl, shipId);
        boolean cone = coneSees(pos, dir, halfCone, range, tgt);
        if (receiver != null && (!cone || !SensorCore.enabled() || pos.distanceToSqr(tgt) >= range*range)) return false;
        if (!SensorCore.enabled()) {
            com.yourname.radaraddon.guidance.SeekerBrain.noteRf(missile, cone);
            return cone;
        }
        try {
            var snap = SensorCore.snapshot(SensorPlatform.dimKey(sl));
            long age = sl.getGameTime() - (snap != null ? snap.gameTime : 0L);
            if (snap == null || snap.gameTime == 0L || age > com.yourname.radaraddon.guidance.SeekerBrain.snapStaleTicks()) {
                return receiver == null && com.yourname.radaraddon.guidance.SeekerBrain.lastRfSeen(missile, cone) && cone;
            }
            RadarQuery q = new RadarQuery();
            q.dimKey = SensorPlatform.dimKey(sl);
            q.ox = pos.x;
            q.oy = pos.y;
            q.oz = pos.z;
            q.headingDeg = Math.toDegrees(Math.atan2(dir.z, dir.x));
            q.pitchDeg = ScanContext.pitchOf(dir);
            q.halfAzDeg = Math.max(4.0, halfCone);
            q.halfElDeg = Math.max(4.0, halfCone);
            q.elBelowDeg = Math.max(4.0, halfCone);
            q.elPattern = RadarQuery.EL_PENCIL;
            q.lookDown = q.pitchDeg < -4;
            q.maxRange = range;
            q.ownId = 0;
            q.worldTick = sl.getGameTime();
            q.worldSeed = sl.getSeed();
            q.seaLevel = com.yourname.radaraddon.RadarSeaMask.seaLevel(sl, pos);
            q.overlay = com.yourname.radaraddon.campaign.CampaignIntel.bodies(sl,pos,range).toArray(new SensorBody[0]);
            q.mode = RadarQueryMode.PITBULL;
            q.focusId = shipId;
            q.prfHz = 15000;
            q.lambda = 0.03;
            q.peakPower = 0.7;
            q.rayBudget = 8;
            q.minRange = airToAir ? 0.0 : 8.0;
            q.closeAirborneHulls = airToAir;
            q.receiverJamScale = receiverJamScale;
            RadarFrame f = SensorCore.query(q);
            boolean hit = f.spanOf(shipId) != null && (receiver == null || receiver.test(f));
            if (hit) {
                SensorIlluminateIndex.publish(sl, shipId, 0L, IlluminateKind.PITBULL, q.headingDeg, 1f);
            }
            com.yourname.radaraddon.guidance.SeekerBrain.noteRf(missile, hit);
            return hit;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean coneSees(Vec3 pos, Vec3 dir, double halfCone, double range, Vec3 tgt) {
        if (tgt == null || dir.lengthSqr() < 1.0e-12) return false;
        Vec3 to = tgt.subtract(pos);
        double distanceSqr = to.lengthSqr();
        if (!(distanceSqr > 0.0) || distanceSqr > range * range) return false;
        double c = Math.max(-1.0, Math.min(1.0, dir.normalize().dot(to.normalize())));
        return Math.toDegrees(Math.acos(c)) <= halfCone;
    }

    public static boolean irClear(ServerLevel sl, Vec3 from, Vec3 to) {
        if (sl == null || from == null || to == null) return false;
        if (!SensorCore.enabled()) return true;
        try {
            return com.yourname.radaraddon.sensor.IrLos.clear(
                    SensorCore.snapshot(SensorPlatform.dimKey(sl)),
                    from.x, from.y, from.z, to.x, to.y, to.z);
        } catch (Throwable t) {
            return true;
        }
    }

    /** Fire-control query. Does not ingest. Blind is the AI jam; domes stay off. */
    public static RadarQuery trackingQuery(ServerLevel sl, Vec3 radarPos, long shipId, ScanContext ctx) {
        RadarQuery q = new RadarQuery();
        double range = ctx != null ? ctx.maxRange : 4000;
        q.dimKey = sl != null ? SensorPlatform.dimKey(sl) : 0L;
        q.ox = radarPos != null ? radarPos.x : 0;
        q.oy = radarPos != null ? radarPos.y : 0;
        q.oz = radarPos != null ? radarPos.z : 0;
        q.headingDeg = ctx != null ? ctx.headingDeg : 0;
        q.pitchDeg = ctx != null ? ctx.pitchDeg : 0;
        q.halfAzDeg = ctx != null ? Math.max(5.0, ctx.halfAngleDeg) : ScanContext.STT_HALF;
        q.halfElDeg = ctx != null ? ctx.halfElDeg : ScanContext.STT_HALF;
        q.elBelowDeg = ctx != null ? ctx.elBelowDeg : ScanContext.STT_HALF;
        q.elPattern = ctx != null ? ctx.elPattern : RadarQuery.EL_PENCIL;
        q.lookDown = ctx != null && (ctx.pitchDeg - ctx.elBelowDeg) < -2;
        q.maxRange = range;
        q.ownId = ctx != null ? ctx.ownShipId : 0;
        if (ctx != null) {
            q.closeAirborneHulls = ctx.closeAirborneHulls;
            q.minRange = ctx.closeAirborneHulls ? 0.0 : CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
            q.ownIds = ctx.ownIds();
            q.procGain = ctx.procGain;
            q.multiPrf = ctx.multiPrf;
            q.altObsM = ctx.observerAltM;
        }
        q.seaLevel = ctx != null ? ctx.seaLevel : 63;
        if (sl != null) {
            q.worldTick = sl.getGameTime();
            q.worldSeed = sl.getSeed();
        }
        q.mode = RadarQueryMode.STT;
        q.focusId = shipId;
        if(sl!=null&&radarPos!=null)q.overlay=com.yourname.radaraddon.campaign.CampaignIntel.bodies(sl,radarPos,range).toArray(new SensorBody[0]);
        applyRf(q, ctx, RadarBand.X);
        applyObservationModel(q, ctx);
        if (sl != null && SensorCore.iffInSnapshot() && q.ownId != 0) {
            q.ownIff = IffRegistry.get(sl, q.ownId);
        }
        fillJamFields(q, sl, q.ownId, radarPos, false, true);
        return q;
    }

    public static List<AirborneRadarTarget> toAirborne(RadarFrame frame, Vec3 origin, RadarJamVerdict jam) {
        List<AirborneRadarTarget> out = new ArrayList<>();
        if (frame == null || origin == null) return out;
        boolean jammed = RadarJamRules.suppressed(jam);
        for (RadarSpan s : frame.spans) {
            if (!s.friend && !s.pdPass && s.pd < 0.28f) continue;
            Vec3 p = new Vec3(s.cx, s.cy, s.cz);
            float quality = s.friend ? 1f : AirborneTrackQuality.clamp(s.pd);
            int state = observationState(s.friend, jammed, quality);
            out.add(new AirborneRadarTarget(s.shipId, p, new Vec3(s.vx, s.vy, s.vz),
                    origin.distanceTo(p), jammed, s.friend, 0, quality, state,
                    AirborneCaptureState.CANDIDATE, 0f, s.positionErrorMeters, s.velocityErrorMps,
                    s.margin, s.measurementTick, s.targetDomain,
                    com.yourname.radaraddon.sensor.RadarTargetClass.size(s.dx, s.dy, s.dz)));
        }
        return out;
    }

    /** Suppressed scan with no jammed contact still needs one, so the scope draws snow. HDN is not suppressed. */
    public static void ensureSuppressedContact(List<AirborneRadarTarget> results, Vec3 radarPos, RadarJamVerdict jam) {
        if (results == null || radarPos == null || !RadarJamRules.suppressed(jam)) return;
        for (AirborneRadarTarget t : results) {
            if (t != null && t.jammed()) return;
        }
        results.add(new AirborneRadarTarget(0L, radarPos.add(120000, 0, 0), Vec3.ZERO, 120000, true, false));
    }

    public static List<AirborneRadarTarget> toAirborne(RadarFrame frame, Vec3 origin, ServerLevel sl, double jamRange) {
        return toAirborne(frame, origin, sl, jamRange, 0L);
    }

    public static List<AirborneRadarTarget> toAirborne(RadarFrame frame, Vec3 origin, ServerLevel sl, double jamRange,
                                                      long ownShipId) {
        List<AirborneRadarTarget> out = new ArrayList<>();
        if (frame == null) return out;
        boolean airJam = com.yourname.radaraddon.ew.GroundEwIndex.isAirJammed(sl, origin, ownShipId);
        long[] own = OwnAirframe.members(sl, ownShipId);
        for (RadarSpan s : frame.spans) {
            if (!s.friend && !s.pdPass && s.pd < 0.28f) continue;
            if (com.yourname.radaraddon.sensor.AirframeGraph.contains(own, s.shipId)) continue;
            Vec3 p = new Vec3(s.cx, s.cy, s.cz);
            boolean jammed = airJam || JammingRegistry.isJamming(sl, s.shipId, origin, jamRange);
            float quality = s.friend ? 1f : AirborneTrackQuality.clamp(s.pd);
            int state = observationState(s.friend, jammed, quality);
            out.add(new AirborneRadarTarget(s.shipId, p, new Vec3(s.vx, s.vy, s.vz),
                    origin.distanceTo(p), jammed, s.friend, 0, quality, state)
                    .withClassification(s.targetDomain, com.yourname.radaraddon.sensor.RadarTargetClass.size(s.dx, s.dy, s.dz)));
        }
        return out;
    }

    private static int observationState(boolean friend, boolean jammed, float quality) {
        if (friend) return AirborneTrackQuality.LIVE;
        if (jammed) return AirborneTrackQuality.COAST;
        return quality >= AirborneTrackQuality.RELIABLE_MIN ? AirborneTrackQuality.LIVE : AirborneTrackQuality.WEAK;
    }

    public static RadarQuery queryFrom(ScanContext ctx, ServerLevel sl, RadarQueryMode mode) {
        RadarQuery q = new RadarQuery();
        q.dimKey = SensorPlatform.dimKey(sl);
        q.ox = ctx.origin.x;
        q.oy = ctx.origin.y;
        q.oz = ctx.origin.z;
        q.headingDeg = ctx.headingDeg;
        q.pitchDeg = ctx.pitchDeg;
        q.halfAzDeg = ctx.halfAngleDeg;
        q.halfElDeg = ctx.halfElDeg;
        q.elBelowDeg = ctx.elBelowDeg;
        q.elPattern = ctx.elPattern;
        q.maxRange = ctx.maxRange;
        q.ownId = ctx.ownShipId;
        q.ownIds = ctx.ownIds();
        q.procGain = ctx.procGain;
        q.multiPrf = ctx.multiPrf;
        q.altObsM = ctx.observerAltM;
        q.seaLevel = ctx.seaLevel;
        q.worldTick = sl.getGameTime();
        q.worldSeed = sl.getSeed();
        q.mode = mode;
        q.closeAirborneHulls = ctx.closeAirborneHulls;
        q.minRange = ctx.closeAirborneHulls ? 0.0 : CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        q.lookDown = (ctx.pitchDeg - ctx.elBelowDeg) < -2.0 && ctx.origin.y > ctx.seaLevel + 8;
        q.prevHeadingDeg = ctx.prevHeadingDeg;
        q.dwellPaint = ctx.rotatingBeam && mode == RadarQueryMode.RWS;
        applyRf(q, ctx, RadarBand.L);
        applyObservationModel(q, ctx);
        if (SensorCore.iffInSnapshot() && ctx.ownShipId != 0) {
            q.ownIff = IffRegistry.get(sl, ctx.ownShipId);
        }
        fillJamFields(q, sl, ctx.ownShipId, ctx.origin, false, false);
        return q;
    }

    public static void fillJamFields(RadarQuery q, ServerLevel sl, long own, Vec3 radarPos,
                                     boolean air, boolean blind) {
        if (q == null) return;
        q.jamAirPlatform = air;
        q.jamOwnIff = own != 0L && sl != null ? IffRegistry.get(sl, own) : 0;
        q.jamForcedBlind = q.referenceRangeM <= 0.0 && blind && sl != null && radarPos != null
                && AiGroundEwIndex.isJammed(sl, own, radarPos);
    }

    private static void applyObservationModel(RadarQuery q, ScanContext ctx) {
        if (ctx == null || ctx.referenceRangeM <= 0.0) return;
        q.referenceRangeM = ctx.referenceRangeM;
        q.referenceSigmaM2 = com.yourname.radaraddon.sensor.RadarSignalModel.REFERENCE_SIGMA_M2;
        q.referenceProcGain = com.yourname.radaraddon.sensor.RadarSignalModel.REFERENCE_PROC_GAIN;
        q.measurementPrecision = ctx.measurementPrecision;
        q.measurementKey = ctx.measurementKey;
        q.observerVx = ctx.observerVelocity.x;
        q.observerVy = ctx.observerVelocity.y;
        q.observerVz = ctx.observerVelocity.z;
        q.targetBudget = 256;
    }

    /** Snapshot jams when this tick already published; otherwise the live jam list. Does not ingest. */
    public static RadarJamVerdict jamVerdict(ServerLevel sl, RadarQuery q) {
        if (q == null) return RadarJamVerdict.NONE;
        SensorJamSource[] jams;
        if (sl == null) {
            jams = new SensorJamSource[0];
        } else if (SensorCore.enabled()) {
            SensorSnapshot snap = SensorCore.snapshot(q.dimKey);
            if (snap != null && snap.gameTime == sl.getGameTime()) {
                jams = snap.jams != null ? snap.jams : new SensorJamSource[0];
            } else {
                jams = SensorPlatform.collectJams(sl).toArray(SensorJamSource[]::new);
            }
        } else {
            jams = SensorPlatform.collectJams(sl).toArray(SensorJamSource[]::new);
        }
        return RadarKernel.jamVerdict(jams, q);
    }

    private static SensorBody[] overlays(ServerLevel sl, ScanContext ctx, Vec3 origin, double range) {
        List<SensorBody> extra = new ArrayList<>();
        extra.addAll(com.yourname.radaraddon.campaign.CampaignIntel.bodies(sl, origin, range));
        long gt = sl.getGameTime();
        long my = ctx.ownShipId;
        for (var g : com.yourname.radaraddon.carrier.GhostAircraftRegistry.inRange(sl, origin, range)) {
            if (ctx.isOwn(g.hostShipId())) continue;
            extra.add(SensorPlatform.ghost(g.id(), g.pos(), g.vel(), g.dx(), g.dy(), g.dz(), gt,
                    IffRegistry.isFriend(sl, my, g.hostShipId())));
        }
        for (var c : com.yourname.radaraddon.wingman.WingmanContactRegistry.inRange(sl, origin, range)) {
            if (c == null) continue;
            if (!ctx.closeAirborneHulls && c.pos.distanceToSqr(origin) < 4.0) continue;
            if (ctx.isOwn(c.hostShipId)) continue;
            extra.add(SensorPlatform.ghost(c.id, c.pos, c.vel, c.dx, c.dy, c.dz, gt,
                    IffRegistry.isFriend(sl, my, c.hostShipId)));
        }
        if (VS2ReflectionHelper.isVS2Present()) {
            for (var ship : VsShipCache.scanCached(sl, origin, range)) {
                for (Long vid : DeceptionRegistry.getDecoyIds(sl, ship.shipId)) {
                    VirtualTargetRegistry.get(sl, vid).ifPresent(vt ->
                            extra.add(SensorPlatform.decoy(vid, vt.worldPos(), vt.vel(), gt)));
                }
            }
        }
        return extra.toArray(new SensorBody[0]);
    }

    private static void applyRf(RadarQuery q, ScanContext ctx, RadarBand fallback) {
        RadarBand band = ctx != null && ctx.band != null ? ctx.band : fallback;
        boolean stt = q.mode == RadarQueryMode.STT || q.mode == RadarQueryMode.PITBULL;
        q.prfHz = prfFor(band, stt);
        if (ctx != null && ctx.freqGhz >= 0.30f) {
            q.lambda = SensorRf.lambdaGhz(ctx.freqGhz);
        } else {
            q.lambda = lambdaFor(band);
        }
        double aEff = ctx != null ? Math.max(1.0, ctx.apertureEff) : 9.0;
        q.peakPower = RadarAperture.peakPower(aEff);
        q.gain = RadarAperture.gainDb(aEff);
    }

    private static double lambdaFor(RadarBand band) {
        return SensorRf.lambdaOf(band);
    }

    public static double prfHz(RadarBand band, boolean stt) {
        return prfFor(band, stt);
    }

    private static double prfFor(RadarBand band, boolean stt) {
        if (stt) return 12000;
        if (band == RadarBand.L) return 350;
        if (band == RadarBand.S) return 800;
        if (band == RadarBand.C) return 2500;
        if (band == RadarBand.KU) return 10000;
        return 8000;
    }

    /** Active receiver query. Reads the already-published sensor world; never freezes terrain per missile. */
    public static RadarFrame seekerFrame(ServerLevel sl, net.minecraft.world.entity.Entity missile,
                                         Vec3 origin, Vec3 velocityMps, Vec3 direction, double halfCone,
                                         double referenceRange, long focusId) {
        if (sl == null || missile == null || origin == null || direction == null
                || direction.lengthSqr() < 1.0e-10 || !SensorCore.enabled()
                || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return RadarFrame.empty();
        SensorSnapshot snapshot = SensorCore.snapshot(SensorPlatform.dimKey(sl));
        long now = sl.getGameTime();
        if (snapshot == null || snapshot.gameTime > now
                || now - snapshot.gameTime > com.yourname.radaraddon.guidance.SeekerBrain.snapStaleTicks())
            return RadarFrame.empty();
        long own = com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(missile);
        RadarQuery q = mobileQuery(sl, origin, velocityMps, direction, own, referenceRange, RadarQueryMode.PITBULL);
        // Same RF query and capture rules. No additional per-tick random loss after the receiver verdict.
        if (missile instanceof com.yourname.radaraddon.guidance.aam.MediumAamSource
                || com.yourname.radaraddon.guidance.aam.AamKind.isFarAamName(missile.getClass().getName())) {
            var kind = com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(missile);
            if (kind.isArh()) {
                var profile = com.yourname.radaraddon.guidance.aam.AamProfile.of(kind);
                var reference = com.yourname.radaraddon.guidance.aam.AamProfile.of(
                        com.yourname.radaraddon.guidance.aam.AamKind.SARH_FOX1);
                q.seekerNotchScale = profile.notchLoseChance() / reference.notchLoseChance();
                q.seekerNoiseScale = profile.ecmLoseChance() / reference.ecmLoseChance();
            }
        }
        if (AirTargetCheck.airOnly(missile)) {
            q.minRange = 0.0;
            q.closeAirborneHulls = true;
        }
        q.halfAzDeg = Math.max(2.0, halfCone);
        q.halfElDeg = q.halfAzDeg;
        q.elBelowDeg = q.halfAzDeg;
        q.focusId = focusId;
        q.procGain = 1.0;
        q.referenceProcGain = 1.0;
        q.measurementKey = com.yourname.radaraddon.guidance.RadarGuidanceLink.seekerKey(missile);
        q.measurementPrecision = 1.0;
        q.altObsM = Double.NaN;
        q.prfHz = 15000.0;
        q.rayBudget = 8;
        q.targetBudget = 256;
        q.overlay = mobileOverlays(sl, own, origin, q.maxRange);
        RadarFrame frame = SensorCore.query(q);
        for (var pulse : frame.illuminates) SensorIlluminateIndex.publish(sl, pulse);
        return frame;
    }

    /** An AI without a fitted block uses the same RF model and measured spans as a player receiver. */
    public static RadarFrame virtualAirborneFrame(ServerLevel sl, long observerId, Vec3 origin,
                                                  Vec3 velocityMps, Vec3 nose, AirborneRadarProfile fit,
                                                  long focusId, int budget) {
        if (sl == null || origin == null || nose == null || nose.lengthSqr() < 1.0e-10
                || !SensorCore.enabled() || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return RadarFrame.empty();
        AirborneRadarProfile profile = fit == null ? AirborneRadarProfile.MECHANICAL_PD : fit;
        RadarQuery q = mobileQuery(sl, origin, velocityMps, nose, observerId,
                com.yourname.radaraddon.sensor.RadarSignalModel.AIRBORNE_REFERENCE_METERS,
                focusId == 0L ? RadarQueryMode.RWS : RadarQueryMode.STT);
        q.minRange = 0.0;
        q.closeAirborneHulls = true;
        q.halfAzDeg = profile.defaultAzHalf;
        q.halfElDeg = profile.defaultElHalf;
        q.elBelowDeg = profile.defaultElHalf;
        q.focusId = focusId;
        q.procGain = profile.procGain;
        q.referenceProcGain = com.yourname.radaraddon.sensor.RadarSignalModel.REFERENCE_PROC_GAIN;
        q.measurementKey = observerId ^ 0x41434d5241444152L;
        q.measurementPrecision = profile.precision;
        q.multiPrf = profile.multiPrf;
        q.altObsM = RadarAltitude.shipAltM(sl, null, origin);
        q.prfHz = focusId == 0L ? 8000.0 : 12000.0;
        q.rayBudget = Math.max(8, Math.min(48, budget));
        q.targetBudget = 256;
        // Search owns ingest. Tracking reuses the frame, matching the physical radar's no-ingest lock path.
        if (focusId == 0L) SensorPlatform.ingest(sl, origin, q.maxRange);
        SensorSnapshot snapshot = SensorCore.snapshot(q.dimKey);
        if (snapshot == null || snapshot.gameTime > sl.getGameTime()
                || sl.getGameTime() - snapshot.gameTime > 20L) return RadarFrame.empty();
        q.overlay = mobileOverlays(sl, observerId, origin, q.maxRange);
        return AirTargetCheck.airOnly(sl, SensorCore.query(q));
    }

    private static RadarQuery mobileQuery(ServerLevel sl, Vec3 origin, Vec3 velocityMps, Vec3 axis,
                                          long own, double referenceRange, RadarQueryMode mode) {
        RadarQuery q = new RadarQuery();
        q.dimKey = SensorPlatform.dimKey(sl);
        q.ox = origin.x; q.oy = origin.y; q.oz = origin.z;
        if (velocityMps != null) {
            q.observerVx = velocityMps.x; q.observerVy = velocityMps.y; q.observerVz = velocityMps.z;
        }
        q.headingDeg = Math.toDegrees(Math.atan2(axis.z, axis.x));
        q.pitchDeg = ScanContext.pitchOf(axis);
        q.elPattern = RadarQuery.EL_PENCIL;
        q.referenceRangeM = Math.max(1.0, referenceRange);
        q.referenceSigmaM2 = com.yourname.radaraddon.sensor.RadarSignalModel.REFERENCE_SIGMA_M2;
        q.maxRange = RadarQueryWindow.forReceiver(sl, origin, q.referenceRangeM);
        q.minRange = 8.0;
        q.peakPower = com.yourname.radaraddon.sensor.RadarSignalModel.REFERENCE_POWER;
        q.gain = com.yourname.radaraddon.sensor.RadarSignalModel.REFERENCE_GAIN;
        q.lambda = com.yourname.radaraddon.sensor.RadarSignalModel.REFERENCE_LAMBDA;
        q.ownId = own;
        q.ownIds = OwnAirframe.members(sl, own);
        q.ownIff = own == 0L ? 0 : IffRegistry.get(sl, own);
        q.seaLevel = com.yourname.radaraddon.RadarSeaMask.seaLevel(sl, origin);
        q.worldTick = sl.getGameTime(); q.worldSeed = sl.getSeed();
        q.mode = mode;
        q.lookDown = q.pitchDeg < -2.0;
        fillJamFields(q, sl, own, origin, true, true);
        return q;
    }

    private static SensorBody[] mobileOverlays(ServerLevel sl, long own, Vec3 origin, double range) {
        List<SensorBody> bodies = new ArrayList<>(com.yourname.radaraddon.campaign.CampaignIntel.bodies(sl, origin, range));
        long now = sl.getGameTime();
        long[] ownIds = OwnAirframe.members(sl, own);
        for (var ghost : com.yourname.radaraddon.carrier.GhostAircraftRegistry.inRange(sl, origin, range)) {
            if (com.yourname.radaraddon.sensor.AirframeGraph.contains(ownIds, ghost.hostShipId())) continue;
            bodies.add(SensorPlatform.ghost(ghost.id(), ghost.pos(), ghost.vel(), ghost.dx(), ghost.dy(), ghost.dz(), now,
                    IffRegistry.isFriend(sl, own, ghost.hostShipId())));
        }
        for (var contact : com.yourname.radaraddon.wingman.WingmanContactRegistry.inRange(sl, origin, range)) {
            if (contact == null || contact.pos == null
                    || com.yourname.radaraddon.sensor.AirframeGraph.contains(ownIds, contact.hostShipId)) continue;
            bodies.add(SensorPlatform.ghost(contact.id, contact.pos, contact.vel, contact.dx, contact.dy, contact.dz, now,
                    IffRegistry.isFriend(sl, own, contact.hostShipId)));
        }
        return bodies.toArray(new SensorBody[0]);
    }

}
