package com.yourname.radaraddon.sensor;

import java.util.ArrayList;
import java.util.List;

/**
 * Radar equation + dwell paint + knife-edge terrain + heightmap clutter.
 * Reads a snapshot only — never the live world.
 */
public final class RadarKernelWork {
    /** Gameplay scale so a ~50m hull at 2 km sits near threshold. */
    private static final double K_EQ = 4.0e10;
    /** Gameplay c/2 (m). Real is 1.5e8; compressed so X/STT rings sit inside a few hundred blocks. */
    private static final double C_HALF = 3.0e6;
    /**
     * Stretch sea-multipath lobes so first nulls sit in PPI/`/radarsight` ranges.
     * Real X-band Lloyd nulls are tens of km; without this the rings never appear.
     */
    private static final double MP_RANGE_COMP = 25.0;
    private static final double EXTRAPOLATE_S = 0.25;
    private static final double SHIPYARD_ABS = 1_000_000.0;
    private static final int MIN_RAY_BUDGET = 8;
    private static final double CLUTTER_STEP_PAINT = 8.0;
    private static final double CLUTTER_STEP_SWEEP = 16.0;
    private static final int EL_FAN_RAYS = 3;

    private RadarKernelWork() {}

    public static RadarFrame query(SensorSnapshot snap, RadarQuery q) {
        if (q != null && q.trace != null) q.trace.reset(q.worldTick);
        if (snap == null || q == null) return RadarFrame.empty();
        boolean unified = RadarSignalModel.enabled(q);
        double referenceCalibration = unified ? RadarSignalModel.calibration(q, K_EQ) : 1.0;
        // One receiving aperture / dwell, with independent target echo ranges below.
        double receiverNoise = unified ? RadarNoiseModel.noise(snap, q) : 0.0;
        int budget = Math.max(MIN_RAY_BUDGET, q.rayBudget);
        int azBins = ClutterSample.AZ_BINS;
        int rngBins = ClutterSample.RNG_BINS;
        float[] clut = new float[azBins * rngBins];
        boolean[] shadow = new boolean[azBins * rngBins];
        ClutterRayPlan plan = clutterPlan(q, azBins);
        int stepsUsed = 0;
        for (int g = 0; g < plan.azimuths.length; g += plan.azStride) {
            double az = (plan.azimuths[g] + 0.5) * (360.0 / azBins);
            int groupEnd = g + plan.azStride;
            if (groupEnd > plan.azimuths.length) groupEnd = plan.azimuths.length;
            for (int e = 0; e < plan.elSamples; e++) {
                double elDeg = sampleEl(q, e, plan.elSamples);
                double hit = firstHit(snap, q, az, elDeg, plan.ranges);
                stepsUsed += hit > 0 ? plan.stepIndex(hit, q.maxRange) : plan.stepsPerRay;
                if (hit <= 0 || hit >= q.maxRange) continue;
                int rb = SensorMath.clampi((int) (hit / q.maxRange * rngBins), 0, rngBins - 1);
                boolean down = elDeg < -2.0 || q.lookDown;
                float p = PropagationChannel.clutterPower(snap, q, hit, elDeg, down);
                for (int t = g; t < groupEnd; t++) {
                    int ab = plan.azimuths[t];
                    clut[ab * rngBins + rb] += p;
                    for (int r = rb + 1; r < rngBins; r++) {
                        shadow[ab * rngBins + r] = true;
                        clut[ab * rngBins + r] *= 0.35f;
                    }
                }
            }
        }

        List<RadarSpan> spans = new ArrayList<>();
        List<IlluminatePulse> illum = new ArrayList<>();
        IlluminateKind kind = IlluminateKind.SEARCH;
        if (q.mode == RadarQueryMode.PITBULL) {
            kind = IlluminateKind.PITBULL;
        } else if (q.mode == RadarQueryMode.STT) {
            kind = IlluminateKind.SARH;
        } else if (q.mode == RadarQueryMode.TWS) {
            kind = IlluminateKind.TRACK;
        }
        float minClear = (q.mode == RadarQueryMode.STT || q.mode == RadarQueryMode.PITBULL)
                ? RadarKernel.LOCK_MIN : RadarKernel.DETECT_MIN;

        RadarQuery mtiQ = q;
        if (q.multiPrf) {
            // 多 PRF 没有盲速：只留零多普勒凹口
            mtiQ = q.copy();
            mtiQ.prfHz = 0;
        }
        SensorBody[] extra = q.overlay != null ? q.overlay : new SensorBody[0];
        int nBody = snap.bodies.length + extra.length;
        int focusIndex = -1;
        if (unified && q.focusId != 0L) for (int i = 0; i < nBody; i++) {
            SensorBody body = i < snap.bodies.length ? snap.bodies[i] : extra[i - snap.bodies.length];
            if (body != null && body.id == q.focusId) { focusIndex = i; break; }
        }
        int firstBody = unified ? RadarTargetBudget.first(q, nBody) : 0;
        int considered = 0, evaluated = 0;
        for (int step = 0; step < nBody + (focusIndex >= 0 ? 1 : 0); step++) {
            int bi = focusIndex >= 0 && step == 0 ? focusIndex
                    : Math.floorMod(firstBody + step - (focusIndex >= 0 ? 1 : 0), nBody);
            if (focusIndex >= 0 && step > 0 && bi == focusIndex) continue;
            SensorBody b = bi < snap.bodies.length ? snap.bodies[bi] : extra[bi - snap.bodies.length];
            if (b == null) continue;
            RadarDetectionTrace trace = q.trace != null && q.trace.targetId == b.id ? q.trace : null;
            if (trace != null) {
                trace.matched = true;
                trace.reason = "input";
                trace.stage = "kernel";
            }
            if (q.isOwn(b.id)) {
                if (trace != null) trace.reason = "own";
                continue;
            }
            boolean iffFriend = b.friend || (q.ownIff != 0 && b.iffCode != 0 && q.ownIff == b.iffCode);
            if (q.focusId != 0 && (q.mode == RadarQueryMode.STT || q.mode == RadarQueryMode.PITBULL)
                    && b.id != q.focusId) {
                if (trace != null) trace.reason = "focus";
                continue;
            }
            if (unified && q.worldTick - b.gameTime > (long) (EXTRAPOLATE_S * 20.0)) {
                if (trace != null) trace.reason = "stale";
                continue;
            }

            double dt = SensorMath.clamp((q.worldTick - b.gameTime) / 20.0, 0, EXTRAPOLATE_S);
            double x = b.x + b.vx * dt;
            double y = b.y + b.vy * dt;
            double z = b.z + b.vz * dt;
            double dx = x - q.ox, dy = y - q.oy, dz = z - q.oz;
            double R = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (trace != null) {
                trace.range = R;
                trace.az = SensorMath.azDeg(dx, dz);
                trace.el = SensorMath.elDeg(dx, dy, dz);
            }
            if ((q.closeAirborneHulls && !(R > 0.0)) || R < q.minRange || R > q.maxRange) {
                if (trace != null) trace.reason = "range";
                continue;
            }
            double az = SensorMath.azDeg(dx, dz);
            if (!SensorMath.inDwell(az, q)) {
                if (trace != null) trace.reason = "az";
                continue;
            }
            double el = SensorMath.elDeg(dx, dy, dz);
            if (!SensorMath.inElevation(el, q)) {
                if (trace != null) trace.reason = "el";
                continue;
            }
            if (unified) {
                considered++;
                if (q.targetBudget > 0 && evaluated >= q.targetBudget) {
                    if (trace != null) trace.reason = "budget";
                    continue;
                }
                evaluated++;
            }

            // Two distinct VS ships can have overlapping coarse world boxes during a close pass.
            // From inside such a box its outward normals all point away from the receiver.
            boolean insideBox = q.closeAirborneHulls && Math.abs(dx) <= b.dx * 0.5
                    && Math.abs(dy) <= b.dy * 0.5 && Math.abs(dz) <= b.dz * 0.5;
            SensorFace[] faces = b.faces;
            double sigma = 0, wx = 0, wy = 0, wz = 0;
            double minAz = 1e9, maxAz = -1e9, minR = 1e9, maxR = -1e9;
            int visFaces = 0;
            boolean anyMasked = false;
            float ringSigma = -1f;
            if (b.bowX * b.bowX + b.bowZ * b.bowZ > 1.0e-4f) {
                ringSigma = unified
                        ? EchoRingCache.sigmaAny(b.id, x, y, z, q.ox, q.oy, q.oz,
                            b.bowX, b.bowZ, b.upX, b.upY, b.upZ, q.lambda)
                        : EchoRingCache.sigma(b.id, x, y, z, q.ox, q.oy, q.oz,
                            b.bowX, b.bowZ, b.upX, b.upY, b.upZ, q.lambda);
            }
            if (ringSigma >= 0f) {
                // A structural cache is not a visibility cache: this receiver's terrain path still applies.
                float clear = unified ? ridgeClarity(snap, q, x, y, z) : 1f;
                anyMasked = clear < 0.95f;
                sigma = clear >= minClear ? ringSigma * clear : 0.0;
                wx = x * sigma;
                wy = y * sigma;
                wz = z * sigma;
                visFaces = clear >= minClear ? 1 : 0;
                minAz = az;
                maxAz = az;
                minR = R;
                maxR = R;
            } else {
            for (SensorFace f : faces) {
                double fx = x + f.ox, fy = y + f.oy, fz = z + f.oz;
                double fdx = fx - q.ox, fdy = fy - q.oy, fdz = fz - q.oz;
                double fR = Math.sqrt(fdx * fdx + fdy * fdy + fdz * fdz);
                if (q.closeAirborneHulls ? !(fR > 0.0) : fR < 4.0) continue;
                double inv = 1.0 / fR;
                double ndot = f.nx * fdx * inv + f.ny * fdy * inv + f.nz * fdz * inv;
                double vis = insideBox ? Math.abs(ndot) : Math.max(0, -ndot);
                if (vis < 0.02) continue;
                float clear = ridgeClarity(snap, q, fx, fy, fz);
                if (clear < minClear) {
                    anyMasked = true;
                    continue;
                }
                if (clear < 0.95f) anyMasked = true;
                double contrib = f.area * vis * clear;
                sigma += contrib;
                wx += fx * contrib;
                wy += fy * contrib;
                wz += fz * contrib;
                double faz = SensorMath.azDeg(fdx, fdz);
                if (faz < minAz) minAz = faz;
                if (faz > maxAz) maxAz = faz;
                if (fR < minR) minR = fR;
                if (fR > maxR) maxR = fR;
                visFaces++;
            }
            }
            if (trace != null) trace.sigma = sigma;
            if (visFaces == 0 || (unified ? !(sigma > 0.0) || !Double.isFinite(sigma) : sigma < 0.08)) {
                if (trace != null) trace.reason = visFaces == 0 && anyMasked ? "terrain" : "noEcho";
                continue;
            }
            double cx = insideBox ? x : wx / sigma;
            double cy = insideBox ? y : wy / sigma;
            double cz = insideBox ? z : wz / sigma;

            double snrLin = K_EQ * q.peakPower * (q.gain * q.gain) * (q.lambda * q.lambda) * sigma
                    / Math.max(1.0, R * R * R * R);
            if (q.procGain > 0.0 && q.procGain != 1.0) snrLin *= q.procGain;
            if (unified) snrLin *= referenceCalibration;
            if (trace != null) trace.preEnvironmentSnr = snrLin;
            snrLin *= SensorMath.elGain(el, q);
            snrLin *= seaMultipath(snap, q, R, x, y, z, el);
            snrLin *= PropagationChannel.rainMul(snap, q, R);
            snrLin *= PropagationChannel.fogMul(snap, q, R);
            snrLin *= PropagationChannel.ductSnrMul(snap, q, y, R);
            snrLin *= PropagationChannel.skipMul(snap, R);
            // ALT-1: airborne altitude bonus (R^4) on air targets, before the clutter / look-down / shadow / CFAR
            // thresholds below, which still apply unchanged. Ridge-masked faces were already dropped above.
            if (!Double.isNaN(q.altObsM)) {
                snrLin *= unified
                        ? AirborneAltitudeModel.kernelSnrMultiplier(q, y, b.dy, snap.heightAt(x, z))
                        : RadarAltitudeGain.kernelSnrMul(q.altObsM, y, b.dy, q.seaLevel, snap.heightAt(x, z));
            }
            int ab = SensorMath.clampi((int) (az / 360.0 * azBins), 0, azBins - 1);
            int rb = SensorMath.clampi((int) (R / q.maxRange * rngBins), 0, rngBins - 1);
            float cellClut = clut[ab * rngBins + rb];
            boolean inShadow = shadow[ab * rngBins + rb];
            boolean lookDownCell = q.lookDown && (q.oy - y) > 10 && cellClut > 0.12f && el < q.pitchDeg + 2;
            double thresh = q.detectSnr * PropagationChannel.lightningThreshMul(snap, q);
            if (lookDownCell) thresh *= 1.0 + cellClut * 3.2;
            if (inShadow) thresh *= 1.8;
            if (!q.multiPrf || lookDownCell) {
                snrLin *= q.seekerMti(PropagationChannel.mtiMul(snap, mtiQ,
                        b.vx - (unified ? q.observerVx : 0.0),
                        b.vy - (unified ? q.observerVy : 0.0),
                        b.vz - (unified ? q.observerVz : 0.0), dx, dy, dz, lookDownCell));
            }
            double noise = q.seekerNoise(unified ? receiverNoise : jamAt(snap, q, x, y, z));
            if (q.receiverJamScale < 1) noise *= Math.max(0,q.receiverJamScale);
            snrLin /= 1.0 + noise;
            float cfar = cfarMean(clut, ab, rb, azBins, rngBins, q.cfarWindow);
            thresh *= 1.0 + q.cfarK * cfar;

            double rUnamb = unambRange(q.prfHz);
            double reportR = R;
            double spanMin = minR;
            double spanMax = maxR;
            if (!q.multiPrf && rUnamb > 80 && R > rUnamb) {
                reportR = R % rUnamb;
                if (reportR < 12) reportR = Math.max(16, rUnamb * 0.12);
                snrLin *= 0.48;
                spanMin = Math.max(8, reportR - 10);
                spanMax = reportR + 10;
            } else {
                spanMin = Math.min(minR, reportR);
                spanMax = Math.max(maxR, reportR);
            }

            double margin = snrLin / Math.max(1e-6, thresh);
            boolean over = snrLin >= thresh;
            double pd = 1.0 - Math.exp(-SensorMath.clamp(margin, 0, 8));
            boolean burnRecovered = unified && noise > 0.0 && margin >= 1.0;
            boolean pass = iffFriend || (over && SensorMath.unit01(q.worldSeed, q.worldTick, b.id) < pd);
            if (trace != null) {
                trace.snr = snrLin;
                trace.threshold = thresh;
                trace.pd = pd;
                trace.margin = margin;
                trace.jamNoise = noise;
                trace.burnRecovered = burnRecovered;
                trace.pdPass = pass;
                trace.airborneAccepted = iffFriend || pass || (float) pd >= 0.28f;
                trace.reason = pass ? "accepted" : "weak";
            }
            if (!iffFriend && !over && pd < 0.10) continue;

            if (minAz > 180) {
                minAz = az;
                maxAz = az;
            }
            if (maxAz - minAz > 180) {
                minAz = (float) SensorMath.wrapDeg(az - 4);
                maxAz = (float) SensorMath.wrapDeg(az + 4);
            }
            double vx = b.vx, vy = b.vy, vz = b.vz;
            float positionError = 0f, velocityError = 0f;
            if (unified) {
                positionError = RadarMeasurementError.positionScale(R, margin, q.measurementPrecision);
                velocityError = RadarMeasurementError.velocityScale(margin, q.measurementPrecision);
                double oldRange = Math.sqrt((cx - q.ox) * (cx - q.ox) + (cy - q.oy) * (cy - q.oy)
                        + (cz - q.oz) * (cz - q.oz));
                double oldAz = SensorMath.azDeg(cx - q.ox, cz - q.oz);
                // The quoted error is a 3-D bound, not a separate full bound on every component.
                double p = positionError / Math.sqrt(3.0), v = velocityError / Math.sqrt(3.0);
                cx += p * RadarMeasurementError.component(q, b.id, 0);
                cy += p * RadarMeasurementError.component(q, b.id, 1);
                cz += p * RadarMeasurementError.component(q, b.id, 2);
                vx += v * RadarMeasurementError.component(q, b.id, 3);
                vy += v * RadarMeasurementError.component(q, b.id, 4);
                vz += v * RadarMeasurementError.component(q, b.id, 5);
                double newRange = Math.sqrt((cx - q.ox) * (cx - q.ox) + (cy - q.oy) * (cy - q.oy)
                        + (cz - q.oz) * (cz - q.oz));
                double azError = SensorMath.wrapDeg(SensorMath.azDeg(cx - q.ox, cz - q.oz) - oldAz);
                minAz += azError;
                maxAz += azError;
                spanMin = Math.max(0.0, spanMin + newRange - oldRange);
                spanMax = Math.max(spanMin, spanMax + newRange - oldRange);
            }
            if (trace != null) {
                trace.positionErrorMeters = positionError;
                trace.velocityErrorMps = velocityError;
            }
            float snr01 = (float) SensorMath.clamp(snrLin / (thresh * 4.0), 0.05, 1.0);
            RadarSpan span = new RadarSpan(b.id, (float) minAz, (float) maxAz,
                    (float) spanMin, (float) spanMax,
                    (float) SensorMath.clamp(snrLin, 0, 64), snr01,
                    cx, cy, cz, vx, vy, vz, b.dx, b.dy, b.dz, b.volume, b.type,
                    iffFriend, pass, anyMasked || inShadow, (float) pd,
                    unified ? sigma : Double.NaN, unified ? margin : Double.NaN,
                    unified ? noise : 0.0, burnRecovered, positionError, velocityError,
                    unified ? q.worldTick : Long.MIN_VALUE,
                    RadarTargetClass.domain(y, b.dy, snap.heightAt(x, z), q.seaLevel, b.ghost));
            spans.add(span);
            if (trace != null) trace.hasSpan = true;
            if (!iffFriend) {
                illum.add(new IlluminatePulse(b.id, q.ownId, kind, q.headingDeg, snr01, q.worldTick));
            }
        }

        List<ClutterSample> samples = new ArrayList<>();
        for (int a = 0; a < azBins; a++) {
            for (int r = 0; r < rngBins; r++) {
                float p = clut[a * rngBins + r];
                if (p < 0.04f) continue;
                samples.add(new ClutterSample(a, r, (int) SensorMath.clamp(p * 180, 8, 255)));
            }
        }
        EmClimateSlice climate = PropagationChannel.climate(snap);
        float coverage = plan.full <= 0 ? 0f : plan.rays / (float) plan.full;
        boolean targetsSkipped = unified && evaluated < considered;
        if (targetsSkipped) coverage = Math.min(coverage, evaluated / (float) considered);
        SensorQuality qual = new SensorQuality(plan.decimated || targetsSkipped, plan.rays, budget, coverage, q.lookDown,
                climate.raining(), climate.ducting(), climate.thunderNoise(),
                stepsUsed, plan.stepBudget, plan.baseStep, plan.growth, plan.azStride,
                considered, evaluated, unified ? q.targetBudget : 0);
        return new RadarFrame(spans, samples, qual, illum, jamVerdict(snap.jams, q));
    }

    public static RadarJamVerdict jamVerdict(SensorJamSource[] jams, RadarQuery q) {
        if (q == null) return RadarJamVerdict.NONE;
        if (RadarSignalModel.enabled(q)) return RadarNoiseModel.verdict(jams, q);
        double rx = q.ox, ry = q.oy, rz = q.oz;
        boolean inBeam = false;
        SensorJamSource strongest = null;
        boolean dome = false;
        double strength = 0;
        if (jams != null) {
            for (SensorJamSource j : jams) {
                if (j == null || j.receiverModel == SensorJamSource.MODEL_UNIFIED) continue;
                if (j.kind == SensorJamSource.KIND_VICTIM && victimCovers(j, rx, ry, rz)) {
                    inBeam = true;
                    if (strongest == null || j.power > strongest.power) strongest = j;
                }
                if (domeCounts(j, q)) dome = true;
                if (counts(j, q)) {
                    double d = centerDist(j, q);
                    strength += j.power * Math.max(0, 1.0 - d / j.range);
                }
            }
        }
        boolean hdn = false;
        long jammerShipId = 0;
        if (strongest != null) {
            jammerShipId = strongest.shipId;
            if (strongest.jammerKnown) {
                hdn = hdnRate(strongest, rx, ry, rz) > strongest.hdnClosing;
            }
        }
        return new RadarJamVerdict(inBeam, hdn, dome, q.jamForcedBlind, (float) strength, jammerShipId);
    }

    /** S-band (0.10 m) keeps k=11; L leaks more over a ridge, X dies faster. */
    public static float ridgeScale(double lambda) {
        double lam = lambda > 1e-4 ? lambda : 0.10;
        return (float) SensorMath.clamp(11.0 * (lam / 0.10), 4.0, 28.0);
    }

    public static float ridgeClarity(SensorSnapshot snap, RadarQuery q, double tx, double ty, double tz) {
        float excess = ridgeExcess(snap, q, tx, ty, tz);
        if (excess <= 0f) return 1f;
        return PropagationChannel.fresnel(snap, q, excess, tx, tz);
    }

    /** Unambiguous range for this PRF. */
    public static float unambRange(double prfHz) {
        if (prfHz < 1.0) return 0f;
        return (float) (C_HALF / prfHz);
    }

    /**
     * First Lloyd-mirror null range for a target {@code tgtH} metres above sea.
     * 0 if the antenna is too low or the null sits outside a useful envelope.
     */
    public static float multipathNullRange(RadarQuery q, double tgtH) {
        if (q == null) return 0f;
        double hr = q.oy - q.seaLevel;
        if (hr < 5.0) return 0f;
        double lam = q.lambda > 1e-4 ? q.lambda : 0.10;
        double k = 2.0 * hr * Math.max(4.0, tgtH) / (lam * MP_RANGE_COMP);
        if (k < 48.0 || k > 14000.0) return 0f;
        return (float) k;
    }

    /**
     * Sea-surface multipath (Lloyd image, Γ≈−1). Bounce on land → 1.
     * Unknown heightmap columns count as sea, same as the atlas.
     */
    public static double seaMultipath(SensorSnapshot snap, RadarQuery q,
                                      double R, double tx, double ty, double tz, double elDeg) {
        if (q == null || R < 24) return 1.0;
        if (looksShipyard(q.ox, q.oz) || looksShipyard(tx, tz)) return 1.0;
        double hr = q.oy - q.seaLevel;
        double ht = ty - q.seaLevel;
        if (hr < 3.5) return 1.0;
        if (ht < 1.0) return 0.28;
        if (snap != null) {
            double mx = q.ox + (tx - q.ox) * 0.5;
            double mz = q.oz + (tz - q.oz) * 0.5;
            int g = snap.heightAt(mx, mz);
            if (g != Integer.MIN_VALUE && g > q.seaLevel + 4) {
                double graze = Math.abs(elDeg);
                double wLand = SensorMath.clamp(1.0 - graze / 18.0, 0.0, 0.55);
                if (wLand < 0.04) return 1.0;
                double lamL = q.lambda > 1e-4 ? q.lambda : 0.10;
                double phiL = 4.0 * Math.PI * hr * ht / (lamL * Math.max(40.0, R) * MP_RANGE_COMP);
                double sL = Math.sin(phiL * 0.5);
                double fL = 1.0 + (4.0 * sL * sL - 1.0) * 0.28 * PropagationChannel.seaGamma(snap);
                return SensorMath.clamp(1.0 + wLand * (fL - 1.0), 0.40, 1.6);
            }
        }
        double graze = Math.abs(elDeg);
        double w = SensorMath.clamp(1.0 - graze / 14.0, 0.0, 1.0);
        if (w < 0.04) return 1.0;
        double lam = q.lambda > 1e-4 ? q.lambda : 0.10;
        double phi = 4.0 * Math.PI * hr * ht / (lam * Math.max(40.0, R) * MP_RANGE_COMP);
        double s = Math.sin(phi * 0.5);
        double f = 4.0 * s * s;
        double rough = SensorMath.clamp(lam / 0.10, 0.40, 1.15) * PropagationChannel.seaGamma(snap);
        f = 1.0 + (f - 1.0) * rough;
        double gain = 1.0 + w * (f - 1.0);
        return SensorMath.clamp(gain, 0.10, 3.4);
    }

    public static float firstReturn(SensorSnapshot snap, RadarQuery q, double azDeg) {
        return firstReturn(snap, q, azDeg, q != null ? q.pitchDeg : 0);
    }

    /**
     * First terrain return along one ray, sampled exactly like this query's clutter rays:
     * same {@link ClutterRayPlan} distances, same hit test, and a hit at or past {@code maxRange}
     * does not count (the clutter map drops it too). Returns -1 when nothing is hit.
     * A query with no dwell bin still gets a one-ray plan so the caller can draw something.
     */
    public static float firstReturn(SensorSnapshot snap, RadarQuery q, double azDeg, double elDeg) {
        if (snap == null || q == null) return -1f;
        ClutterRayPlan plan = clutterPlan(q, ClutterSample.AZ_BINS);
        double[] ranges = plan.ranges;
        if (ranges == null || ranges.length == 0) {
            ranges = ClutterRayPlan.of(plan.budget, 1, plan.baseStep, q.maxRange, new int[]{0}).ranges;
        }
        double hit = firstHit(snap, q, azDeg, elDeg, ranges);
        if (hit <= 0 || hit >= q.maxRange) return -1f;
        return (float) hit;
    }

    /**
     * Column of peak knife-edge excess toward a probe point.
     * {@code out} is x,y,z,excess or null if the path is clear / unknown-as-sea.
     */
    public static float[] ridgePeak(SensorSnapshot snap, RadarQuery q, double tx, double ty, double tz) {
        if (snap == null || q == null) return null;
        if (looksShipyard(q.ox, q.oz) || looksShipyard(tx, tz)) return null;
        double dx = tx - q.ox, dz = tz - q.oz;
        double horiz = Math.hypot(dx, dz);
        if (horiz < 12.0) return null;
        int steps = SensorMath.clampi((int) (horiz / 16.0), 8, 72);
        double t0 = Math.min(0.35, 22.0 / horiz);
        double t1 = Math.max(t0 + 0.04, 1.0 - 8.0 / horiz);
        float maxExcess = 0f;
        float px = (float) tx, py = (float) ty, pz = (float) tz;
        for (int i = 0; i <= steps; i++) {
            double t = t0 + (t1 - t0) * (i / (double) steps);
            double x = q.ox + dx * t;
            double z = q.oz + dz * t;
            double rayY = q.oy + (ty - q.oy) * t - PropagationChannel.raySag(snap, horiz * t);
            int ground = snap.heightAt(x, z);
            if (ground == Integer.MIN_VALUE) continue;
            float excess = (float) (ground + 2.5 - rayY);
            if (excess > maxExcess) {
                maxExcess = excess;
                px = (float) x;
                py = ground;
                pz = (float) z;
            }
            if (maxExcess > 48f) break;
        }
        if (maxExcess <= 0f) return null;
        return new float[]{px, py, pz, maxExcess};
    }

    public static float ridgeExcess(SensorSnapshot snap, RadarQuery q, double tx, double ty, double tz) {
        if (snap == null || q == null) return 0f;
        if (looksShipyard(q.ox, q.oz) || looksShipyard(tx, tz)) return 0f;
        double dx = tx - q.ox, dz = tz - q.oz;
        double horiz = Math.hypot(dx, dz);
        if (horiz < 12.0) return 0f;
        int steps = SensorMath.clampi((int) (horiz / 16.0), 8, 72);
        double t0 = Math.min(0.35, 22.0 / horiz);
        double t1 = Math.max(t0 + 0.04, 1.0 - 8.0 / horiz);
        float maxExcess = 0f;
        for (int i = 0; i <= steps; i++) {
            double t = t0 + (t1 - t0) * (i / (double) steps);
            double x = q.ox + dx * t;
            double z = q.oz + dz * t;
            double rayY = q.oy + (ty - q.oy) * t - PropagationChannel.raySag(snap, horiz * t);
            int ground = snap.heightAt(x, z);
            if (ground == Integer.MIN_VALUE) continue;
            float excess = (float) (ground + 2.5 - rayY);
            if (excess > maxExcess) maxExcess = excess;
            if (maxExcess > 48f) break;
        }
        return maxExcess;
    }

    /** Geometric IR / optical: known ridge in front. Unknown columns do not occlude. */
    static boolean terrainBlocks(SensorSnapshot snap, RadarQuery q, double tx, double ty, double tz) {
        return ridgeExcess(snap, q, tx, ty, tz) > 0f;
    }

    /** @deprecated kept for call sites that still pass a grid; unknown = no block. */
    static boolean terrainBlocks(SensorHeightGrid g, RadarQuery q, double tx, double ty, double tz) {
        if (g == null) return false;
        double dx = tx - q.ox, dz = tz - q.oz;
        double horiz = Math.hypot(dx, dz);
        if (horiz < 14) return false;
        int steps = SensorMath.clampi((int) (horiz / 16.0), 4, 40);
        for (int i = 1; i < steps; i++) {
            double t = i / (double) steps;
            double x = q.ox + dx * t;
            double z = q.oz + dz * t;
            double y = q.oy + (ty - q.oy) * t;
            int h = g.heightOrUnknown(x, z);
            if (h == Integer.MIN_VALUE) continue;
            if (h > q.seaLevel + 1 && y < h - 1.0) return true;
        }
        return false;
    }

    public static ClutterRayPlan clutterPlan(RadarQuery q, int dwellBins) {
        int bins = dwellBins > 0 ? dwellBins : ClutterSample.AZ_BINS;
        int budget = Math.max(MIN_RAY_BUDGET, q.rayBudget);
        int elWanted = q.elPattern == RadarQuery.EL_FAN ? EL_FAN_RAYS : 1;
        double base = q.dwellPaint ? CLUTTER_STEP_PAINT : CLUTTER_STEP_SWEEP;
        int[] found = new int[bins];
        int n = 0;
        for (int i = 0; i < bins; i++) {
            double az = (i + 0.5) * (360.0 / bins);
            if (!SensorMath.inDwell(az, q)) continue;
            found[n++] = i;
        }
        int[] azimuths = new int[n];
        for (int i = 0; i < n; i++) azimuths[i] = found[i];
        return ClutterRayPlan.of(budget, elWanted, base, q.maxRange, azimuths);
    }

    private static double sampleEl(RadarQuery q, int e, int n) {
        if (n <= 1) return q.pitchDeg;
        double lo = q.pitchDeg - q.elBelowDeg;
        double hi = q.pitchDeg + q.halfElDeg;
        return lo + (hi - lo) * (e / (double) (n - 1));
    }

    private static double firstHit(SensorSnapshot snap, RadarQuery q, double azDeg, double elDeg,
                                   int steps, double base, double growth) {
        if (snap == null || steps <= 0) return -1;
        double[] ranges = new double[steps];
        for (int k = 1; k <= steps; k++) {
            ranges[k - 1] = ClutterRayPlan.sampleRange(k, steps, base, growth, q.maxRange);
        }
        return firstHit(snap, q, azDeg, elDeg, ranges);
    }

    private static double firstHit(SensorSnapshot snap, RadarQuery q, double azDeg, double elDeg,
                                   double[] ranges) {
        if (snap == null || ranges == null || ranges.length == 0) return -1;
        double az = Math.toRadians(azDeg);
        double el = Math.toRadians(elDeg);
        double ce = Math.cos(el), se = Math.sin(el);
        double c = Math.cos(az), s = Math.sin(az);
        boolean looksDown = elDeg < -1.5 || q.lookDown;
        for (double r : ranges) {
            if (r > q.maxRange) break;
            double x = q.ox + c * ce * r;
            double z = q.oz + s * ce * r;
            double rayY = q.oy + se * r - PropagationChannel.raySag(snap, r);
            int h = snap.heightAt(x, z);
            if (h == Integer.MIN_VALUE) continue;
            if (h > q.seaLevel + 1 && rayY < h + 1.5) return r;
            if (looksDown && rayY <= q.seaLevel + 0.4) return r;
        }
        return -1;
    }

    private static boolean looksShipyard(double x, double z) {
        return Math.abs(x) > SHIPYARD_ABS || Math.abs(z) > SHIPYARD_ABS;
    }

    private static double jamAt(SensorSnapshot snap, RadarQuery q, double x, double y, double z) {
        double n = 0;
        if (snap == null || snap.jams == null || q == null) return 0;
        for (SensorJamSource j : snap.jams) {
            if (j == null || !counts(j, q)) continue;
            double d = Math.sqrt((j.x - q.ox) * (j.x - q.ox) + (j.y - q.oy) * (j.y - q.oy)
                    + (j.z - q.oz) * (j.z - q.oz));
            if (d > j.range) continue;
            double toT = Math.sqrt((j.x - x) * (j.x - x) + (j.z - z) * (j.z - z));
            n += j.power * (1.0 - d / j.range) / (1.0 + toT * 0.002);
        }
        return n;
    }

    private static boolean counts(SensorJamSource j, RadarQuery q) {
        if (j.receiverModel == SensorJamSource.MODEL_UNIFIED) return false;
        if (q.mode == RadarQueryMode.PITBULL) return centerDist(j, q) <= j.range;
        if (j.kind == SensorJamSource.KIND_VICTIM) return victimCovers(j, q.ox, q.oy, q.oz);
        if (j.kind == SensorJamSource.KIND_DOME) return domeCounts(j, q);
        return centerDist(j, q) <= j.range;
    }

    private static boolean domeCounts(SensorJamSource j, RadarQuery q) {
        if (!q.jamAirPlatform || j.kind != SensorJamSource.KIND_DOME) return false;
        double d = centerDist(j, q);
        if (d < j.burnRadius || d > j.range) return false;
        if (q.ownId != 0L && q.ownId == j.shipId) return false;
        return !(j.iff != 0 && j.iff == q.jamOwnIff);
    }

    private static double centerDist(SensorJamSource j, RadarQuery q) {
        double dx = j.x - q.ox, dy = j.y - q.oy, dz = j.z - q.oz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Same lines as EwJamSpot.covers, without the expire tick. */
    private static boolean victimCovers(SensorJamSource j, double x, double y, double z) {
        if (j.halfDeg < 0.5) {
            double dx = x - j.x, dy = y - j.y, dz = z - j.z;
            return dx * dx + dy * dy + dz * dz <= j.range * j.range;
        }
        double dx = x - j.ox, dy = y - j.oy, dz = z - j.oz;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 4.0) return true;
        if (dist > j.length) return false;
        double ax = j.x - j.ox, ay = j.y - j.oy, az = j.z - j.oz;
        double alen = Math.sqrt(ax * ax + ay * ay + az * az);
        if (alen < 1e-4) return dist <= j.range;
        double cos = (dx * ax + dy * ay + dz * az) / (dist * alen);
        return cos >= Math.cos(Math.toRadians(j.halfDeg));
    }

    /** n is the unit vector from the jammer to the radar. Radar velocity is zero. */
    private static double hdnRate(SensorJamSource j, double rx, double ry, double rz) {
        double dx = rx - j.jx, dy = ry - j.jy, dz = rz - j.jz;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4) return 0;
        return (dx * j.jvx + dy * j.jvy + dz * j.jvz) / len;
    }

    private static float cfarMean(float[] clut, int ab, int rb, int azBins, int rngBins, int win) {
        win = Math.max(1, win);
        float s = 0;
        int n = 0;
        for (int dr = -win; dr <= win; dr++) {
            if (dr == 0) continue;
            int r = rb + dr;
            if (r < 0 || r >= rngBins) continue;
            s += clut[ab * rngBins + r];
            n++;
        }
        return n == 0 ? 0f : s / n;
    }

    /**
     * 后台回波圈的一格。index 0..179 是方位×波段，180..184 是五个波段的机腹。
     * 每个方位最多 9 条射线，打中的第一格只算这一格的面积。
     * 喷了涂层再乘鼻向 / 侧面 / 尾向和波段；没喷的按金属。
     */
    public static float sampleEcho(EchoVolume vol, int index) {
        if (vol == null || !vol.complete || vol.cells == null) return 0f;
        boolean plan = index >= EchoRing.AZ * EchoRing.BANDS;
        int band = plan ? index - EchoRing.AZ * EchoRing.BANDS : index / EchoRing.AZ;
        int az = plan ? 0 : index % EchoRing.AZ;
        if (band < 0 || band >= EchoRing.BANDS) return 0f;
        double aspect = plan ? 1.0 : aspectOf(az * 10.0);
        double ram = BAND_RAM[band];
        double cellArea = vol.cell * (double) vol.cell;
        double cx = vol.refX;
        double cy = vol.oy + vol.ny * vol.cell * 0.5;
        double cz = vol.refZ;
        double reach = 0.5 * Math.hypot(vol.nx * vol.cell, vol.nz * vol.cell) + vol.cell * 2.0;
        double metal = 0;
        double coated = 0;
        int rays = EchoVolume.RAYS;
        if (plan) {
            double step = rays <= 1 ? 0 : (reach * 2.0) / (rays - 1);
            for (int r = 0; r < rays; r++) {
                double off = (r - (rays - 1) / 2.0) * step;
                int kind = march(vol, cx + off, cy + reach, cz, 0, -vol.cell, 0);
                if (kind == 2) coated += cellArea;
                else if (kind == 1) metal += cellArea;
            }
            metal *= 4.0;
            coated *= 4.0;
            return (float) ((metal + coated * ram) * sizeMul(vol));
        }
        silhouette(vol, az, cx, cz);
        for (int r = 0; r < rays; r++) {
            int kind = vol.hitKind[az * rays + r] & 0xFF;
            if (kind == 2) coated += cellArea;
            else if (kind == 1) metal += cellArea;
        }
        double sigma = metal + coated * aspect * ram;
        if (metal <= 0 && coated > 0) {
            sigma = Math.max(sigma, coated * 1.0e-4);
            sigma = Math.max(sigma, 0.16);
        }
        return (float) (sigma * sizeMul(vol));
    }

    /**
     * 水平长边不超过约 48 格时不加。再大按长边的三次方乘回波，发现距离大约按 0.75 次方拉开。
     * 鼻向、波段仍然先乘过，所以大船的船头仍比侧面近。封顶后距离大约到飞机的 4 倍。
     */
    private static double sizeMul(EchoVolume vol) {
        double span = Math.max(vol.nx * (double) vol.cell, vol.nz * (double) vol.cell);
        double t = span / 48.0;
        if (t <= 1.0) return 1.0;
        double m = t * t * t;
        return m > 256.0 ? 256.0 : m;
    }

    /**
     * 这个方位上最靠外的那一格，记下它相对船心的位置。
     * 投影距离不能当半径：斜向会把角点甩到射线外面，长船腰就凹进去。
     */
    private static void silhouette(EchoVolume vol, int az, double cx, double cz) {
        if (vol.hitDone[az]) return;
        int rays = EchoVolume.RAYS;
        double rad = Math.toRadians(az * 10.0);
        double ox = Math.sin(rad);
        double oz = Math.cos(rad);
        double px = oz;
        double pz = -ox;
        double span = 0.5 * Math.hypot(vol.nx * (double) vol.cell, vol.nz * (double) vol.cell) + vol.cell;
        double[] best = new double[rays];
        for (int r = 0; r < rays; r++) best[r] = Double.NEGATIVE_INFINITY;
        double winAlong = Double.NEGATIVE_INFINITY;
        double winDx = 0;
        double winDz = 0;
        int n = vol.cells.length;
        for (int i = 0; i < n; i++) {
            int kind = vol.cells[i] & 0xFF;
            if (kind == 0) continue;
            int ix = i % vol.nx;
            int iz = i / (vol.nx * vol.ny);
            double x = vol.ox + ix * vol.cell + vol.cell * 0.5;
            double z = vol.oz + iz * vol.cell + vol.cell * 0.5;
            double dx = x - cx;
            double dz = z - cz;
            double across = dx * px + dz * pz;
            int col = (int) Math.floor((across + span) / (2.0 * span) * rays);
            if (col < 0) col = 0;
            if (col >= rays) col = rays - 1;
            double along = dx * ox + dz * oz;
            if (along > best[col]) {
                best[col] = along;
                vol.hitKind[az * rays + col] = (byte) kind;
            }
            if (along > winAlong) {
                winAlong = along;
                winDx = dx;
                winDz = dz;
            }
        }
        for (int r = 0; r < rays; r++) {
            if (best[r] < -1.0e8) vol.hitKind[az * rays + r] = 0;
        }
        if (winAlong > -1.0e8) {
            vol.hullX[az] = (float) winDx;
            vol.hullZ[az] = (float) winDz;
        }
        vol.hitDone[az] = true;
    }

    /** 0 打穿，1 未喷金属，2 涂层。打中时写下格子中心。 */
    private static int march(EchoVolume vol, double x, double y, double z, double dx, double dy, double dz) {
        int steps = Math.min(64, vol.nx + vol.ny + vol.nz + 4);
        for (int s = 0; s < steps; s++) {
            int ix = (int) Math.floor((x - vol.ox) / vol.cell);
            int iy = (int) Math.floor((y - vol.oy) / vol.cell);
            int iz = (int) Math.floor((z - vol.oz) / vol.cell);
            int kind = vol.at(ix, iy, iz);
            if (kind != 0) {
                vol.lastHitX = vol.ox + ix * vol.cell + vol.cell * 0.5;
                vol.lastHitZ = vol.oz + iz * vol.cell + vol.cell * 0.5;
                return kind;
            }
            x += dx;
            y += dy;
            z += dz;
        }
        return 0;
    }

    private static double aspectOf(double deg) {
        double a = deg;
        while (a > 180) a -= 360;
        while (a < -180) a += 360;
        a = Math.abs(a);
        if (a <= 35.0) return 1.0e-4;
        if (a >= 150.0) return 0.08;
        return 1.0;
    }

    /** L、S、C、X、Ku。L 不吸，X/Ku/C 再压一截。 */
    private static final double[] BAND_RAM = {1.0, 0.45, 0.22, 0.18, 0.18};
}
