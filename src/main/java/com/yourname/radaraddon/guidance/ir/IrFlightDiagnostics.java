package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.guidance.aam.IrLaunchCueService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;

/**
 * Bounded automatic observations for handed-off IR shots. No scene, ship, terrain or guidance queries.
 * A fuze trigger records an attempt; an end records the existing terminal flag / removal, never damage dealt.
 */
public final class IrFlightDiagnostics {
    public static final int SAMPLE_TICKS = 20, MAX_PROCESS_LINES = 32, MAX_CACHED_SHOTS = 512;
    // Diagnostics only. The per-entity ledger preserves the hard ceiling even after cache eviction / world unload.
    private static final String NBT_SHOT = "radaraddon_ir_diag_shot",
            NBT_LINES = "radaraddon_ir_diag_lines", NBT_TRIGGER = "radaraddon_ir_diag_trigger",
            NBT_END = "radaraddon_ir_diag_end";
    private static final LinkedHashMap<UUID, IrFlightDiagState> FLIGHTS = new LinkedHashMap<>();

    private IrFlightDiagnostics() {}

    public static void sample(Entity missile, IrSeekerState seeker, Vec3 velocity) {
        if (missile == null || seeker == null) return;
        CompoundTag tag = missile.getPersistentData();
        long shot = tag.getLong(IrLaunchCueService.NBT_SHOT);
        if (shot == 0L) {
            debugSample(missile, seeker, velocity, tag);
            return;
        }
        if (!automatic(missile, tag, shot)) return;
        synchronized (FLIGHTS) {
            IrFlightDiagState d = state(missile, shot);
            boolean changed = rememberSeeker(d, seeker, missile.tickCount, tag.getLong(IrSeekerFlight.NBT_CUE_SHIP));
            changed |= d.mode != 1;
            d.mode = 1;
            if (finite(velocity)) {
                d.speedBps = velocity.length() * 20.0;
                d.axisVelocityDeg = finite(seeker.axis) && seeker.axis.lengthSqr() > 1.0e-12
                        && velocity.lengthSqr() > 1.0e-12 ? IrSeekerLogic.angleDeg(seeker.axis, velocity) : Double.NaN;
                d.kinematicsAge = missile.tickCount;
            } else {
                d.speedBps = d.axisVelocityDeg = Double.NaN;
                d.kinematicsAge = -1;
            }
            if ((changed || due(missile.tickCount, d.lastLogAge)) && processLine(tag)) {
                emit(missile, d, "sample", "observation", "provided", 0L, Double.NaN, null);
                d.lastLogAge = missile.tickCount;
            }
        }
    }

    /** Early-return phase supplied by the caller. Existing observations stay explicitly cached or unknown. */
    public static void waiting(Entity missile, String reason) {
        if (missile == null) return;
        CompoundTag tag = missile.getPersistentData();
        long shot = tag.getLong(IrLaunchCueService.NBT_SHOT);
        if (shot == 0L || !automatic(missile, tag, shot)) return;
        synchronized (FLIGHTS) {
            IrFlightDiagState d = state(missile, shot);
            String phase = text(reason);
            boolean changed = d.mode != 2 || !Objects.equals(d.waitingReason, phase);
            d.mode = 2;
            d.waitingReason = phase;
            d.cueShip = tag.getLong(IrSeekerFlight.NBT_CUE_SHIP);
            if ((changed || due(missile.tickCount, d.lastLogAge)) && processLine(tag)) {
                emit(missile, d, "waiting", phase, source(d), 0L, Double.NaN, null);
                d.lastLogAge = missile.tickCount;
            }
        }
    }

    /** One fuze attempt per shot, independent of the process quota. hullDistance is only a caller's existing measurement. */
    public static void result(Entity missile, String reason, IrSeekerState seeker, long target, double hullDistance) {
        if (missile == null) return;
        CompoundTag tag = missile.getPersistentData();
        long shot = tag.getLong(IrLaunchCueService.NBT_SHOT);
        if (shot == 0L || !automatic(missile, tag, shot) || tag.getBoolean(NBT_TRIGGER)) return;
        synchronized (FLIGHTS) {
            if (tag.getBoolean(NBT_TRIGGER)) return;
            IrFlightDiagState d = state(missile, shot);
            if (seeker != null) rememberSeeker(d, seeker, missile.tickCount, tag.getLong(IrSeekerFlight.NBT_CUE_SHIP));
            else d.cueShip = tag.getLong(IrSeekerFlight.NBT_CUE_SHIP);
            emit(missile, d, "fuze_trigger", text(reason), seeker == null ? source(d) : "provided",
                    target, distance(hullDistance), null);
            tag.putBoolean(NBT_TRIGGER, true);
        }
    }

    /**
     * Call after the existing detonation entry returns. terminalStarted is its original terminal marker, not damage success.
     * A declined attempt cannot consume the final end record, so a later accepted terminal event remains observable.
     */
    public static void ended(Entity missile, boolean terminalStarted) {
        if (missile == null) return;
        CompoundTag tag = missile.getPersistentData();
        long shot = tag.getLong(IrLaunchCueService.NBT_SHOT);
        if (shot == 0L || !automatic(missile, tag, shot)) return;
        synchronized (FLIGHTS) {
            IrFlightDiagState d = state(missile, shot);
            d.cueShip = tag.getLong(IrSeekerFlight.NBT_CUE_SHIP);
            if (terminalStarted || !missile.isAlive()) {
                emit(missile, d, "end", "terminal_check", source(d), 0L, Double.NaN, terminalStarted);
                tag.putBoolean(NBT_END, true);
            } else if (due(missile.tickCount, d.lastDeclinedAge) && processLine(tag)) {
                emit(missile, d, "declined_attempt", "terminal_not_started", source(d), 0L, Double.NaN, false);
                d.lastDeclinedAge = missile.tickCount;
            }
        }
    }

    public static void clear() {
        synchronized (FLIGHTS) {
            FLIGHTS.clear();
        }
    }

    private static boolean automatic(Entity missile, CompoundTag tag, long shot) {
        if (!RadarAddonMod.LOGGER.isInfoEnabled() || missile.level().isClientSide()) return false;
        if (tag.getLong(NBT_SHOT) != shot) {
            tag.putLong(NBT_SHOT, shot);
            tag.putInt(NBT_LINES, 0);
            tag.remove(NBT_TRIGGER);
            tag.remove(NBT_END);
        }
        return !tag.getBoolean(NBT_END);
    }

    private static IrFlightDiagState state(Entity missile, long shot) {
        UUID id = missile.getUUID();
        IrFlightDiagState d = FLIGHTS.get(id);
        if (d == null || d.shot != shot) {
            if (d == null && FLIGHTS.size() >= MAX_CACHED_SHOTS) {
                var it = FLIGHTS.keySet().iterator();
                it.next();
                it.remove();
            }
            d = new IrFlightDiagState(shot);
            FLIGHTS.put(id, d);
        }
        return d;
    }

    private static boolean rememberSeeker(IrFlightDiagState d, IrSeekerState s, int age, long cueShip) {
        String current = switch (s.outcome) {
            case IrSeekerStep.SEARCH -> "SEARCH";
            case IrSeekerStep.TRACK -> "TRACK";
            case IrSeekerStep.MEMORY -> "MEMORY";
            case IrSeekerStep.LOST -> "LOST";
            default -> "unknown";
        };
        String key = s.key == null ? "unknown" : s.key.isEmpty() ? "none" : text(s.key);
        boolean changed = d.snapshotAge < 0 || !Objects.equals(d.seekerState, current) || d.locked != s.locked
                || !Objects.equals(d.heatKey, key) || d.cueShip != cueShip || d.fuzeShip != s.fuzeShip;
        d.seekerState = current;
        d.locked = s.locked;
        d.heatKey = key;
        d.cueShip = cueShip;
        d.fuzeShip = s.fuzeShip;
        d.minHull = s.fuzeShip != 0L ? distance(s.minDist) : Double.NaN;
        d.snapshotAge = age;
        if (s.outcome == IrSeekerStep.TRACK && s.lastStep != Long.MIN_VALUE) {
            d.observedRange = distance(s.aimRange);
            d.observedAt = s.lastStep;
            d.observedHeatKey = key;
            d.lastTrackAt = s.lastStep;
        } else if (d.lastTrackAt == Long.MIN_VALUE && s.trackPoint != null) {
            d.lastTrackAt = s.trackAt;
        }
        return changed;
    }

    private static boolean processLine(CompoundTag tag) {
        int lines = Math.max(0, tag.getInt(NBT_LINES));
        if (lines >= MAX_PROCESS_LINES) return false;
        tag.putInt(NBT_LINES, lines + 1);
        return true;
    }

    private static boolean due(int age, int previous) {
        return previous == Integer.MIN_VALUE || age < previous || (long) age - previous >= SAMPLE_TICKS;
    }

    private static String source(IrFlightDiagState d) {
        return d.snapshotAge < 0 ? "unknown" : "cached";
    }

    private static Object age(long now, long previous) {
        return previous == Long.MIN_VALUE || now < previous ? "unknown" : now - previous;
    }

    private static Object entityAge(int now, int previous) {
        return previous < 0 || now < previous ? "unknown" : now - previous;
    }

    private static double distance(double value) {
        return Double.isFinite(value) && value >= 0.0 && value < Double.MAX_VALUE ? value : Double.NaN;
    }

    private static boolean finite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static String text(String value) {
        return value == null ? "unknown" : value.length() <= 96 ? value : value.substring(0, 96);
    }

    private static void emit(Entity missile, IrFlightDiagState d, String stage, String reason, String source,
                             long target, double hullDistance, Boolean terminalStarted) {
        long now = missile.level().getGameTime();
        RadarAddonMod.LOGGER.info("[ir-flight] shot={} entity={} uuid={} age={} stage={} reason={} state={} lock={} heatKey={} "
                        + "cueShip={} fuzeShip={} stateSource={} stateAgeTicks={} observedRange={} observedHeatKey={} observationAgeTicks={} "
                        + "speedBps={} axisVelocityDeg={} kinematicsAgeTicks={} lastTrackAgeTicks={} minHull={} resultTarget={} "
                        + "resultHullDistance={} terminalStarted={} alive={} removed={}",
                d.shot, missile.getId(), missile.getUUID(), missile.tickCount, stage, reason, d.seekerState,
                d.snapshotAge < 0 ? "unknown" : d.locked, d.heatKey, d.cueShip,
                d.snapshotAge < 0 ? "unknown" : d.fuzeShip, source, entityAge(missile.tickCount, d.snapshotAge),
                d.observedRange, d.observedHeatKey, age(now, d.observedAt), d.speedBps, d.axisVelocityDeg,
                entityAge(missile.tickCount, d.kinematicsAge), age(now, d.lastTrackAt), d.minHull,
                target, hullDistance, terminalStarted == null ? "unknown" : terminalStarted,
                missile.isAlive(), missile.isRemoved());
    }

    /** Preserve the original untagged AI/MANPADS DEBUG cadence and fields. */
    private static void debugSample(Entity missile, IrSeekerState seeker, Vec3 velocity, CompoundTag tag) {
        if (!RadarAddonMod.LOGGER.isDebugEnabled() || velocity == null || missile.tickCount > 200
                || (missile.tickCount > 5 && missile.tickCount % 20 != 0)) return;
        if (!tag.getBoolean("ai_controlled") && !tag.getBoolean("radaraddon_manpads")) return;
        RadarAddonMod.LOGGER.debug("[ir-flight] id={} age={} state={} lock={} heatKey={} cueShip={} range={} speed={} errorDeg={}",
                missile.getUUID(), missile.tickCount, seeker.outcome, seeker.locked, seeker.key,
                tag.getLong(IrSeekerFlight.NBT_CUE_SHIP), Math.round(seeker.aimRange),
                Math.round(velocity.length() * 20), Math.round(IrSeekerLogic.angleDeg(velocity, seeker.aimDir)));
    }
}
