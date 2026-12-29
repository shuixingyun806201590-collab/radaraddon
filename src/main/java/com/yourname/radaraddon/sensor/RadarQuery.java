package com.yourname.radaraddon.sensor;

/** Synchronous kernel query. Modes change gates/volume, not the radar equation. */
public final class RadarQuery {
    public long dimKey;
    public double ox, oy, oz;
    /** Receiver world velocity in m/s; the unified path evaluates relative Doppler. */
    public double observerVx, observerVy, observerVz;
    public double headingDeg;
    /** Boresight elevation, +up, from the VS / feed / AESA vector (not world-flat). */
    public double pitchDeg;
    public double halfAzDeg = 40;
    public double halfElDeg = 12;
    /** Degrees below boresight still in the pattern (airborne look-down is this, often small). */
    public double elBelowDeg = 12;
    /** {@link #EL_FAN} ship search csc² ; {@link #EL_PENCIL} STT / airborne. */
    public byte elPattern = EL_FAN;
    public static final byte EL_FAN = 0;
    public static final byte EL_PENCIL = 1;
    public double maxRange = 8000;
    public double peakPower = 1.0;
    public double lambda = 0.10;
    public double gain = 28;
    public int rayBudget = 48;
    /** Unified path only: zero is unlimited; bounds expensive body/path evaluation per actual query. */
    public int targetBudget;
    public long ownId;
    /** 本机机体全部 id（主船 + 附属船），见 {@link AirframeGraph}。空时只排除 {@link #ownId}。 */
    public long[] ownIds = AirframeGraph.NONE;
    public int seaLevel = 63;
    public long worldTick;
    public long worldSeed;
    public double minSpeedGate = 1.8;
    // Relative to the original semi-active receiver. Only native AAM seeker queries opt in.
    public double seekerNotchScale = 1.0;
    public double seekerNoiseScale = 1.0;
    public double detectSnr = 0.85;
    public double cfarK = 2.0;
    public int cfarWindow = 3;
    public double prfHz = 400;
    public boolean lookDown;
    public RadarQueryMode mode = RadarQueryMode.RWS;
    public long focusId;
    public SensorBody[] overlay = new SensorBody[0];
    public double minRange = 16;
    /** Opt in to close-pass hull geometry for airborne contacts. A zero minimum alone keeps legacy geometry. */
    public boolean closeAirborneHulls;
    /** NaN = no previous dwell (first paint uses current heading only). */
    public double prevHeadingDeg = Double.NaN;
    /** RWS searchlight: only this beam / swept arc this query. */
    public boolean dwellPaint;
    /** Nonzero when snapshot IFF is enabled; matches {@link SensorBody#iffCode}. */
    public int ownIff;
    /** Airborne platform: ground domes can blind this radar. Ship search stays false. */
    public boolean jamAirPlatform;
    /** IFF of the platform being jammed. 0 does not match a station. */
    public int jamOwnIff;
    /** AI ground jam already decided outside the kernel. */
    public boolean jamForcedBlind;
    /** Receiver burn-through for one dedicated track query. Normal searches use unscaled noise. */
    public double receiverJamScale = 1;
    /** 相干积累/信号处理增益（线性乘 SNR）。机载 PD/AESA 用，其余 1。 */
    public double procGain = 1.0;
    /** Zero retains legacy calibration. Positive values are a reference, never a range gate. */
    public double referenceRangeM;
    public double referenceSigmaM2 = 48.0;
    public double referenceProcGain = 900.0;
    /** Higher values reduce measured position / velocity uncertainty, without adding signal power. */
    public double measurementPrecision = 1.0;
    /** Stable receiver identity for temporally correlated measurement error; ownId is the fallback. */
    public long measurementKey;
    /** Provisional, tunable altitude curve. Not a fitted or live-validated missile envelope. */
    public double altitudeMaxMultiplier = 1.5;
    public double altitudeScaleMeters = 2000.0;
    /** 多重 PRF 解模糊：不折叠距离、无盲速；零多普勒凹口只在下视主瓣杂波里生效。 */
    public boolean multiPrf;
    /** ALT-1：机载观测者的 HUD 高度（米），见 {@link RadarAltitudeGain}。NaN = 非机载雷达，不加高度增益。 */
    public double altObsM = Double.NaN;
    /** Null in normal play. A developer trace follows one target through this actual query only. */
    public RadarDetectionTrace trace;

    /** Scale the existing notch loss once. Preserve an unobservable return and an unaffected return. */
    public double seekerMti(double retained) {
        if (mode != RadarQueryMode.PITBULL || seekerNotchScale == 1.0 || retained <= 0.0 || retained >= 1.0)
            return retained;
        return retained / (retained + (1.0 - retained) * seekerNotchScale);
    }

    public double seekerNoise(double noise) {
        return mode == RadarQueryMode.PITBULL ? noise * seekerNoiseScale : noise;
    }

    public boolean isOwn(long id) {
        return id != 0L && (id == ownId || AirframeGraph.contains(ownIds, id));
    }

    public RadarQuery copy() {
        RadarQuery q = new RadarQuery();
        q.dimKey = dimKey;
        q.ox = ox;
        q.oy = oy;
        q.oz = oz;
        q.observerVx = observerVx;
        q.observerVy = observerVy;
        q.observerVz = observerVz;
        q.headingDeg = headingDeg;
        q.pitchDeg = pitchDeg;
        q.halfAzDeg = halfAzDeg;
        q.halfElDeg = halfElDeg;
        q.elBelowDeg = elBelowDeg;
        q.elPattern = elPattern;
        q.maxRange = maxRange;
        q.peakPower = peakPower;
        q.lambda = lambda;
        q.gain = gain;
        q.rayBudget = rayBudget;
        q.targetBudget = targetBudget;
        q.ownId = ownId;
        q.ownIds = ownIds;
        q.seaLevel = seaLevel;
        q.worldTick = worldTick;
        q.worldSeed = worldSeed;
        q.minSpeedGate = minSpeedGate;
        q.seekerNotchScale = seekerNotchScale;
        q.seekerNoiseScale = seekerNoiseScale;
        q.detectSnr = detectSnr;
        q.cfarK = cfarK;
        q.cfarWindow = cfarWindow;
        q.prfHz = prfHz;
        q.lookDown = lookDown;
        q.mode = mode;
        q.focusId = focusId;
        q.overlay = overlay;
        q.minRange = minRange;
        q.closeAirborneHulls = closeAirborneHulls;
        q.prevHeadingDeg = prevHeadingDeg;
        q.dwellPaint = dwellPaint;
        q.ownIff = ownIff;
        q.jamAirPlatform = jamAirPlatform;
        q.jamOwnIff = jamOwnIff;
        q.jamForcedBlind = jamForcedBlind;
        q.receiverJamScale = receiverJamScale;
        q.procGain = procGain;
        q.referenceRangeM = referenceRangeM;
        q.referenceSigmaM2 = referenceSigmaM2;
        q.referenceProcGain = referenceProcGain;
        q.measurementPrecision = measurementPrecision;
        q.measurementKey = measurementKey;
        q.altitudeMaxMultiplier = altitudeMaxMultiplier;
        q.altitudeScaleMeters = altitudeScaleMeters;
        q.multiPrf = multiPrf;
        q.altObsM = altObsM;
        q.trace = trace;
        return q;
    }
}
