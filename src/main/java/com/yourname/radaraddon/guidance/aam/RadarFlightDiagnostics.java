package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.guidance.RadarGuidanceLink;
import com.yourname.radaraddon.radar.AirborneCaptureState;
import com.yourname.radaraddon.radar.RadarObservation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Bounded INFO observations for player airborne-rack RF shots. No scene/receiver/terrain queries or guidance writes.
 * The diagnostic-only entity tag retains the quota across reloads; no entity/world references or static cache exist.
 * A fuze attempt, terminal marker, or accepted destruction job is not evidence of damage: join blastId/sourceUuid
 * with the existing weapon-destruction result. Missing end records are not evidence that a native round failed.
 */
public final class RadarFlightDiagnostics {
    public static final int SAMPLE_TICKS = 20, MAX_PROCESS_LINES = 32;
    /** The last process slot belongs to the first control exit, even after a long sampled flight. */
    public static final int MAX_ORDINARY_PROCESS_LINES = MAX_PROCESS_LINES - 1;
    private static final String NBT = "radaraddon_rf_diag";
    // Existing exact launch receiver contract (AIRBORNE=1), not a new target or ownership tag.
    private static final String CUE_TAG = "radaraddon_rf_source_target";

    private RadarFlightDiagnostics() {}

    /** range is the caller's existing aim distance, not a fresh measurement or a hull distance. */
    public static void sample(Entity missile, AamKind kind, String state, long currentShip,
                              RadarObservation observation, double range) {
        if (!eligible(missile, kind)) return;
        CompoundTag d = ledger(missile);
        if (d.getBoolean("end") || d.getInt("lines") >= MAX_PROCESS_LINES) return;
        String phase = text(state);
        String capture = observation == null ? "none" : capture(observation.captureState);
        long observedShip = observation == null ? 0L : observation.targetId;
        long cueShip = missile.getPersistentData().getLong(CUE_TAG);
        boolean changed = !d.contains("sampleAge") || !phase.equals(d.getString("state"))
                || !kind.name().equals(d.getString("kind")) || currentShip != d.getLong("currentShip")
                || cueShip != d.getLong("cueShip") || observedShip != d.getLong("observedShip")
                || !capture.equals(d.getString("capture"));
        if (!changed && !due(missile.tickCount, d, "sampleAge")) return;
        if (!processLine(d)) return;
        d.putString("kind", kind.name());
        d.putString("state", phase);
        d.putString("capture", capture);
        d.putInt("sampleAge", missile.tickCount);
        d.putLong("cueShip", cueShip);
        d.putLong("currentShip", currentShip);
        d.putLong("observedShip", observedShip);
        d.putBoolean("observation", observation != null);
        d.putLong("measurementTick", observation == null ? Long.MIN_VALUE : observation.measurementTick);
        d.putLong("sourceKey", observation == null ? 0L : observation.sourceKey);
        d.putDouble("positionError", observation == null ? Double.NaN : distance(observation.positionErrorMeters));
        d.putDouble("range", distance(range));
        emit(missile, kind, d, "sample", phase, "provided", 0L, Double.NaN, null, null, null);
    }

    /** Supply the reason at an existing early return; no observation is silently relabelled as fresh. */
    public static void waiting(Entity missile, String reason, long currentShip) {
        AamKind kind = nativeKind(missile);
        if (kind != null) waiting(missile, kind, reason, currentShip);
    }

    /** The caller may reuse a kind it has already resolved for guidance. */
    public static void waiting(Entity missile, AamKind kind, String reason, long currentShip) {
        sample(missile, kind, "waiting:" + text(reason), currentShip, null, Double.NaN);
    }

    /** Fallback for a shared control-exit marker with no already-resolved world kinematics. */
    public static void controlExit(Entity missile, String reason) {
        if (nativeKind(missile) == null) return;
        CompoundTag tag = missile.getPersistentData();
        long target = tag.getLong("target_ship");
        if (target == 0L) target = tag.getLong("ai_target_ship");
        controlExit(missile, reason, target, null, null, null, null,
                Double.NaN, Double.NaN, Double.NaN);
    }

    /**
     * Call before a control decision clears the target/contract. All kinematics and thresholds come from that
     * existing decision; this is not a new observation or a terminal event. Missile velocity is blocks/tick,
     * target velocity and available lateral acceleration are already in m/s and m/s^2 respectively.
     */
    public static void controlExit(Entity missile, String reason, long currentShip,
                                   Vec3 worldPos, Vec3 missileVelocityBpt, Vec3 aimWorld, Vec3 targetVelocityMps,
                                   double losRad, double limitRad, double availableAccelMps2) {
        AamKind kind = nativeKind(missile);
        if (kind == null) return;
        CompoundTag d = ledger(missile);
        if (d.getBoolean("controlExit") || d.getBoolean("end") || !processLine(d, true)) return;
        d.putBoolean("controlExit", true);
        boolean position = finite(worldPos), aim = finite(aimWorld);
        Vec3 velocityMps = finite(missileVelocityBpt) ? missileVelocityBpt.scale(20.0) : null;
        boolean velocity = finite(velocityMps), targetVelocity = finite(targetVelocityMps);
        Vec3 toAim = position && aim ? aimWorld.subtract(worldPos) : null;
        double range = finite(toAim) ? distance(toAim.length()) : Double.NaN;
        double speed = velocity ? distance(velocityMps.length()) : Double.NaN;
        double targetSpeed = targetVelocity ? distance(targetVelocityMps.length()) : Double.NaN;
        double closing = velocity && targetVelocity && Double.isFinite(range) && range > 1.0e-9
                ? number(velocityMps.subtract(targetVelocityMps).dot(toAim.scale(1.0 / range))) : Double.NaN;
        double accel = distance(availableAccelMps2);
        double turnRadius = Double.isFinite(speed) && accel > 0.0 ? distance(speed * speed / accel) : Double.NaN;
        boolean snapshot = d.contains("sampleAge");
        RadarAddonMod.LOGGER.info("[radar-flight] entity={} uuid={} type={} kind={} age={} stage={} reason={} "
                        + "state={} cueShip={} currentShip={} stateSource={} stateAgeTicks={} "
                        + "posX={} posY={} posZ={} aimX={} aimY={} aimZ={} "
                        + "velXMps={} velYMps={} velZMps={} targetVelXMps={} targetVelYMps={} targetVelZMps={} "
                        + "range={} speedMps={} targetSpeedMps={} closingMps={} losDeg={} limitDeg={} "
                        + "availableAccelMps2={} turnRadius={} alive={} removed={}",
                missile.getId(), missile.getUUID(), missile.getType().toShortString(), kind.name(), missile.tickCount,
                "control_exit", text(reason), snapshot ? d.getString("state") : "unknown", missile.getPersistentData().getLong(CUE_TAG),
                currentShip, snapshotSource(d), snapshot ? age(missile.tickCount, d.getInt("sampleAge")) : "unknown",
                position ? worldPos.x : Double.NaN, position ? worldPos.y : Double.NaN, position ? worldPos.z : Double.NaN,
                aim ? aimWorld.x : Double.NaN, aim ? aimWorld.y : Double.NaN, aim ? aimWorld.z : Double.NaN,
                velocity ? velocityMps.x : Double.NaN, velocity ? velocityMps.y : Double.NaN, velocity ? velocityMps.z : Double.NaN,
                targetVelocity ? targetVelocityMps.x : Double.NaN, targetVelocity ? targetVelocityMps.y : Double.NaN,
                targetVelocity ? targetVelocityMps.z : Double.NaN,
                range, speed, targetSpeed, closing, degrees(losRad), degrees(limitRad), accel, turnRadius,
                missile.isAlive(), missile.isRemoved());
    }

    /** One attempted fuze per entity, reserved independently of the process quota. */
    public static void result(Entity missile, String reason, long resultTarget, double hullDistance) {
        AamKind kind = nativeKind(missile);
        if (kind == null) return;
        CompoundTag d = ledger(missile);
        if (d.getBoolean("trigger") || d.getBoolean("end")) return;
        emit(missile, kind, d, "fuze_attempt", text(reason), snapshotSource(d), resultTarget,
                distance(hullDistance), null, null, null);
        d.putBoolean("trigger", true);
    }

    /** Original marker/removal state only. A declined live attempt does not consume the reserved end record. */
    public static void ended(Entity missile, boolean terminalStarted) {
        AamKind kind = nativeKind(missile);
        if (kind == null) return;
        CompoundTag d = ledger(missile);
        if (d.getBoolean("end")) return;
        if (terminalStarted || !missile.isAlive()) {
            emit(missile, kind, d, "end", "terminal_check", snapshotSource(d), 0L, Double.NaN,
                    terminalStarted, null, null);
            d.putBoolean("end", true);
        } else if (due(missile.tickCount, d, "declinedAge") && processLine(d)) {
            emit(missile, kind, d, "declined_attempt", "terminal_not_started", snapshotSource(d), 0L,
                    Double.NaN, false, null, null);
            d.putInt("declinedAge", missile.tickCount);
        }
    }

    /** Common native destruction entry: submitted means accepted by the job service, never damage dealt. */
    public static void blastSubmitted(Entity missile, UUID blastId, boolean submitted) {
        AamKind kind = nativeKind(missile);
        if (kind == null) return;
        CompoundTag d = ledger(missile);
        if (d.getBoolean("blast")) return;
        if (submitted) {
            emit(missile, kind, d, "blast_submit", "job_accepted", snapshotSource(d), 0L, Double.NaN,
                    null, blastId, true);
            d.putBoolean("blast", true);
        } else if (!d.getBoolean("end") && due(missile.tickCount, d, "blastDeclinedAge") && processLine(d)) {
            emit(missile, kind, d, "blast_submit", "job_declined", snapshotSource(d), 0L, Double.NaN,
                    null, blastId, false);
            d.putInt("blastDeclinedAge", missile.tickCount);
        }
    }

    private static boolean playerAirborneRack(Entity missile) {
        if (missile == null || !RadarAddonMod.LOGGER.isInfoEnabled()) return false;
        CompoundTag tag = missile.getPersistentData();
        return tag.getBoolean(AamDropSafe.NBT_AAM) && !tag.getBoolean("ai_controlled")
                && tag.getInt(RadarGuidanceLink.NBT_KIND) == 1 && !missile.level().isClientSide();
    }

    private static boolean radarAam(AamKind kind) {
        return kind == AamKind.SARH_FOX1 || kind == AamKind.ARH_FOX3_MED || kind == AamKind.ARH_FOX3_FAR;
    }

    private static boolean eligible(Entity missile, AamKind kind) {
        return radarAam(kind) && playerAirborneRack(missile);
    }

    private static AamKind nativeKind(Entity missile) {
        if (!playerAirborneRack(missile)) return null;
        // fromEntity removes a legacy kind on VLS rounds; diagnostics must not invoke that mutating branch.
        if (AamKind.isVlsMunitionName(missile.getClass().getName())) return null;
        AamKind kind = AamKind.fromEntity(missile);
        return radarAam(kind) ? kind : null;
    }

    private static CompoundTag ledger(Entity missile) {
        CompoundTag tag = missile.getPersistentData();
        if (!tag.contains(NBT, 10)) tag.put(NBT, new CompoundTag());
        return tag.getCompound(NBT);
    }

    private static boolean processLine(CompoundTag d) {
        return processLine(d, false);
    }

    private static boolean processLine(CompoundTag d, boolean controlExit) {
        int lines = Math.max(0, d.getInt("lines"));
        int limit = controlExit || d.getBoolean("controlExit") ? MAX_PROCESS_LINES : MAX_ORDINARY_PROCESS_LINES;
        if (lines >= limit) return false;
        d.putInt("lines", lines + 1);
        return true;
    }

    private static boolean due(int now, CompoundTag d, String previous) {
        return !d.contains(previous) || now < d.getInt(previous) || (long) now - d.getInt(previous) >= SAMPLE_TICKS;
    }

    private static Object age(long now, long then) {
        return then == Long.MIN_VALUE || now < then ? "unknown" : now - then;
    }

    private static String snapshotSource(CompoundTag d) { return d.contains("sampleAge") ? "cached" : "unknown"; }

    private static String capture(byte state) {
        return switch (state) {
            case AirborneCaptureState.CANDIDATE -> "CANDIDATE";
            case AirborneCaptureState.ACQUIRING -> "ACQUIRING";
            case AirborneCaptureState.TRACKING -> "TRACKING";
            case AirborneCaptureState.MEMORY -> "MEMORY";
            case AirborneCaptureState.LOST -> "LOST";
            default -> "unknown";
        };
    }

    private static String text(String value) {
        return value == null ? "unknown" : value.length() <= 96 ? value : value.substring(0, 96);
    }

    private static double distance(double value) {
        return Double.isFinite(value) && value >= 0.0 && value < Double.MAX_VALUE ? value : Double.NaN;
    }

    private static double number(double value) { return Double.isFinite(value) ? value : Double.NaN; }

    private static double degrees(double radians) {
        return Double.isFinite(radians) && radians >= 0.0 ? number(Math.toDegrees(radians)) : Double.NaN;
    }

    private static boolean finite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static void emit(Entity missile, AamKind kind, CompoundTag d, String stage, String reason,
                             String source, long target, double hullDistance, Boolean terminalStarted,
                             UUID blast, Boolean submitted) {
        boolean snapshot = d.contains("sampleAge");
        boolean observation = snapshot && d.getBoolean("observation");
        RadarAddonMod.LOGGER.info("[radar-flight] entity={} uuid={} type={} kind={} age={} stage={} reason={} "
                        + "state={} cueShip={} currentShip={} stateSource={} stateAgeTicks={} observedShip={} "
                        + "observationState={} observationAgeTicks={} receiverKey={} range={} positionError={} "
                        + "resultTarget={} resultHullDistance={} terminalStarted={} blastId={} submitted={} alive={} removed={}",
                missile.getId(), missile.getUUID(), missile.getType().toShortString(), kind.name(), missile.tickCount,
                stage, reason, snapshot ? d.getString("state") : "unknown", missile.getPersistentData().getLong(CUE_TAG),
                snapshot ? d.getLong("currentShip") : "unknown", source,
                snapshot ? age(missile.tickCount, d.getInt("sampleAge")) : "unknown",
                observation ? d.getLong("observedShip") : "unknown", snapshot ? d.getString("capture") : "unknown",
                observation ? age(missile.level().getGameTime(), d.getLong("measurementTick")) : "unknown",
                observation ? d.getLong("sourceKey") : "unknown", snapshot ? d.getDouble("range") : Double.NaN,
                observation ? d.getDouble("positionError") : Double.NaN, target, hullDistance,
                terminalStarted == null ? "unknown" : terminalStarted, blast == null ? "none" : blast,
                submitted == null ? "unknown" : submitted, missile.isAlive(), missile.isRemoved());
    }
}
