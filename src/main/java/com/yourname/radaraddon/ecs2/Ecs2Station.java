package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.aps.ApsMode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * ECS-2 runtime of one console: doctrine, semi-automatic queue, shot ledger, log, statistics.
 * Holds no game objects; every game read/write goes through {@link EcsWorld}. Only the doctrine,
 * the custom preset and the disabled-weapon set are saved (optional NBT keys on the console).
 */
public final class Ecs2Station {
    /** Synthetic track identity for a VS platform: "ECS-AIR\0" + ship id. */
    public static final long AIR_UUID_MSB = 0x4543532D41495200L;
    public static final int MAX_DISABLED = 64;
    private static final Set<EcsRejectReason> TRANSIENT = java.util.EnumSet.of(EcsRejectReason.BUDGET,
            EcsRejectReason.COOLDOWN, EcsRejectReason.FIRE_FAILED, EcsRejectReason.WAIT_RESULT, EcsRejectReason.NO_AMMO,
            EcsRejectReason.RESERVE, EcsRejectReason.OTHER_STATION);

    private EcsDoctrine doctrine = new EcsDoctrine();
    private int[] custom;
    private final Set<Long> disabled = new LinkedHashSet<>();
    private final EcsConfirmQueue queue = new EcsConfirmQueue();
    private final EcsShotLedger ledger = new EcsShotLedger();
    private final EcsEventLog log = new EcsEventLog();
    private final EcsRejectTally tally = new EcsRejectTally();
    private final Map<UUID, EcsRejectReason> lastReason = new HashMap<>();
    private final Map<UUID, EcsTrackView> tracks = new HashMap<>();
    private final Map<UUID, double[]> lastPos = new HashMap<>();
    private final Set<UUID> seen = new HashSet<>();
    private final List<EcsRcwsJob> rcwsJobs = new ArrayList<>();
    private List<EcsShooterState> shooters = List.of();
    private EcsPlan lastPlan;
    private ApsMode lastMode = ApsMode.AUTO;
    private double ox, oy, oz;
    private long lastDiag = Long.MIN_VALUE;

    public static UUID airId(long shipId) {
        return new UUID(AIR_UUID_MSB, shipId);
    }

    public static long shipIdOf(UUID id) {
        return id != null && id.getMostSignificantBits() == AIR_UUID_MSB ? id.getLeastSignificantBits() : 0L;
    }

    // ------------------------------------------------------------------ scan

    /**
     * One radar scan with a valid link: plan, fire, hand targets to the guns.
     * @param ownX console world position (for relative display data)
     */
    public void scan(EcsWorld w, ApsMode mode, List<EcsTrackView> measured, double ownX, double ownY, double ownZ) {
        long now = w.now();
        ox = ownX; oy = ownY; oz = ownZ;
        if (mode != lastMode) {
            log.add(now, EcsLogCode.MODE, null, null, null, mode.ordinal());
            lastMode = mode;
        }
        tracks.clear();
        Set<UUID> present = new HashSet<>();
        for (EcsTrackView t : measured) {
            if (t == null || t.id() == null) continue;
            tracks.put(t.id(), t);
            present.add(t.id());
            lastPos.put(t.id(), new double[]{t.x(), t.y(), t.z()});
            if (seen.add(t.id()) && t.cls() != EcsThreatClass.FRIENDLY) {
                log.add(now, EcsLogCode.DETECT, null, t.cls(), t.id(), (int) Math.round(t.distance()));
            }
        }
        shooters = w.shooters(disabled);
        resolveLedger(w, now);

        EcsPlan plan = EcsPlanner.plan(doctrine, mode, measured, shooters, ledger, queue, w::engagedElsewhere,
                w.vlsSpeedBpt(), w.samSpeedBpt(), now);
        Map<UUID, EcsRejectReason> reasons = new HashMap<>(plan.reasons());

        Set<UUID> keepCards = new HashSet<>();
        for (EcsPlanItem r : plan.recommend()) {
            EcsPending p = queue.offer(r, now);
            if (p != null) {
                keepCards.add(r.threat());
                if (p.createdTick() == now) log.add(now, EcsLogCode.RECOMMEND, r.kind(), r.cls(), r.threat(), 0);
            }
        }
        // A confirmed card survives a scan where only the weapon state held it back (one cell, cooling, budget).
        for (Map.Entry<UUID, EcsRejectReason> e : plan.reasons().entrySet()) {
            if (TRANSIENT.contains(e.getValue())) keepCards.add(e.getKey());
        }

        for (EcsPlanItem f : plan.fire()) {
            EcsTrackView t = tracks.get(f.threat());
            if (t == null) continue;
            EcsShooterState st = f.shooterIndex() >= 0 && f.shooterIndex() < shooters.size() ? shooters.get(f.shooterIndex()) : null;
            int launched = 0;
            for (int r = 0; r < f.rounds(); r++) {
                int res = w.fire(f, t, st);
                if (res < 0) break;
                ledger.launched(f.threat(), f.kind(), res, now, now + Math.max(20, w.expectedFlightTicks(st, t)));
                launched++;
            }
            if (launched > 0) {
                log.add(now, f.origin(), f.kind(), f.cls(), f.threat(), launched);
                queue.fired(f.threat());
                queue.consumeManual(f.threat());
            } else {
                log.add(now, EcsLogCode.FIRE_FAILED, f.kind(), f.cls(), f.threat(), 0);
                reasons.put(f.threat(), EcsRejectReason.FIRE_FAILED);
                keepCards.add(f.threat());
            }
        }
        queue.retain(keepCards, present);

        List<EcsTrackView> gunTargets = new ArrayList<>();
        for (UUID id : plan.gunTargets()) {
            EcsTrackView t = tracks.get(id);
            if (t == null) continue;
            gunTargets.add(t);
            if ((ledger.liveMask(id) & EcsShooterKind.CIWS.bit()) == 0) {
                ledger.gunEngaged(id, EcsShooterKind.CIWS, now);
                log.add(now, EcsLogCode.GUN_ENGAGE, EcsShooterKind.CIWS, t.cls(), id, 0);
            }
        }
        w.guns(plan.gunPolicy(), gunTargets);

        rcwsJobs.clear();
        for (EcsPlanItem r : plan.rcws()) {
            EcsTrackView t = tracks.get(r.threat());
            if (t == null || r.shooterIndex() < 0 || r.shooterIndex() >= shooters.size()) continue;
            rcwsJobs.add(new EcsRcwsJob(shooters.get(r.shooterIndex()), t, now, now + 10));
            if ((ledger.liveMask(r.threat()) & EcsShooterKind.RCWS.bit()) == 0) {
                ledger.gunEngaged(r.threat(), EcsShooterKind.RCWS, now);
                log.add(now, EcsLogCode.GUN_ENGAGE, EcsShooterKind.RCWS, t.cls(), r.threat(), 0);
            }
        }

        for (Map.Entry<UUID, EcsRejectReason> e : reasons.entrySet()) {
            if (lastReason.put(e.getKey(), e.getValue()) != e.getValue()) tally.add(e.getValue());
        }
        lastReason.keySet().removeIf(id -> !present.contains(id));
        seen.retainAll(present);
        lastPos.keySet().removeIf(id -> !present.contains(id) && ledger.live(id) == 0 && !ledger.threats().contains(id));
        lastPlan = new EcsPlan(plan.fire(), plan.recommend(), reasons, plan.gunTargets(), plan.rcws(), plan.gunPolicy(),
                plan.opportunities(), plan.intent());

        if (now - lastDiag >= 40 && (!plan.fire().isEmpty() || !measured.isEmpty())) {
            lastDiag = now;
            w.diag("ECS2", "mode=" + mode + " tracks=" + measured.size() + " fire=" + plan.fire().size()
                    + " cards=" + queue.size() + " guns=" + plan.gunTargets().size() + " rcws=" + plan.rcws().size()
                    + " policy=" + plan.gunPolicy() + " reject{" + tally.summary(5) + "}");
        }
    }

    /** Radar lost / unbound / powered off: no new shots, guns back to local, flying rounds keep their book. */
    public void noRadar(EcsWorld w) {
        long now = w.now();
        queue.clear();
        rcwsJobs.clear();
        tracks.clear();
        w.guns(EcsGunPolicy.RELEASE, List.of());
        resolveLedger(w, now);
        lastPlan = null;
    }

    /** Every server tick: RCWS stations keep aiming at their assignment between scans. */
    public void tick(EcsWorld w) {
        if (rcwsJobs.isEmpty()) return;
        long now = w.now();
        rcwsJobs.removeIf(j -> now > j.untilTick() || now < j.scanTick());
        for (EcsRcwsJob j : rcwsJobs) w.rcws(j.station(), j.track(), (int) (now - j.scanTick()));
    }

    private void resolveLedger(EcsWorld w, long now) {
        for (UUID th : ledger.threats()) {
            boolean gunned = lastPlan != null && lastPlan.gunTargets().contains(th);
            for (EcsRcwsJob j : rcwsJobs) if (j.track().id().equals(th)) gunned = true;
            List<EcsShot> changed = ledger.resolve(th, w.threatAlive(th, shipIdOf(th)), w::interceptorFlying,
                    w.receipt(th), gunned, now);
            EcsTrackView t = tracks.get(th);
            for (EcsShot s : changed) {
                EcsLogCode code = switch (s.state()) {
                    case HIT -> EcsLogCode.HIT;
                    case MISS -> EcsLogCode.MISS;
                    case SUPERSEDED -> EcsLogCode.SUPERSEDED;
                    default -> EcsLogCode.LOST;
                };
                log.add(now, code, s.kind(), t == null ? null : t.cls(), th, 0);
                double[] p = lastPos.get(th);
                if (p != null) log.flash(code, p[0] - ox, p[1] - oy, p[2] - oz, now);
            }
        }
        ledger.expire(now);
    }

    // ------------------------------------------------------------------ operator commands

    public void setDoctrine(int[] encoded, long now) {
        EcsDoctrine next = EcsDoctrine.decode(encoded);
        if (!next.equals(doctrine)) log.add(now, EcsLogCode.DOCTRINE, null, null, null, next.preset);
        doctrine = next;
    }

    public void applyPreset(int id, long now) {
        if (id == EcsDoctrine.PRESET_CUSTOM) {
            if (custom == null) return;
            doctrine = EcsDoctrine.decode(custom);
            doctrine.preset = EcsDoctrine.PRESET_CUSTOM;
        } else {
            doctrine.apply(id);
        }
        log.add(now, EcsLogCode.DOCTRINE, null, null, null, doctrine.preset);
    }

    public void saveCustom(long now) {
        doctrine.preset = EcsDoctrine.PRESET_CUSTOM;
        custom = doctrine.encode();
        log.add(now, EcsLogCode.DOCTRINE, null, null, null, EcsDoctrine.PRESET_CUSTOM);
    }

    public boolean confirm(UUID id, long now) {
        boolean ok = queue.confirm(id);
        if (ok) log.add(now, EcsLogCode.CONFIRMED, null, clsOf(id), id, 0);
        return ok;
    }

    public int confirmAll(long now) {
        int n = queue.confirmAll();
        if (n > 0) log.add(now, EcsLogCode.CONFIRMED, null, null, null, n);
        return n;
    }

    public void veto(UUID id, long now) {
        queue.veto(id, now);
        log.add(now, EcsLogCode.VETO, null, clsOf(id), id, 0);
    }

    public void reassign(UUID id, int kindCode) {
        queue.reassign(id, kindCode < 0 ? null : EcsShooterKind.fromCode(kindCode));
    }

    /** One explicit engage order for this threat (honoured by the next plan unless observe-only / hold). */
    public void manual(UUID id, long now) {
        queue.manual(id, now);
    }

    public boolean toggleShooter(long key) {
        if (!disabled.remove(key)) {
            if (disabled.size() >= MAX_DISABLED) return false;
            disabled.add(key);
        }
        return true;
    }

    private EcsThreatClass clsOf(UUID id) {
        EcsTrackView t = tracks.get(id);
        return t == null ? null : t.cls();
    }

    // ------------------------------------------------------------------ persistence (optional keys)

    public int[] doctrineArray() {
        return doctrine.encode();
    }

    public int[] customArray() {
        return custom == null ? null : custom.clone();
    }

    public long[] disabledArray() {
        return disabled.stream().mapToLong(Long::longValue).toArray();
    }

    /** Old consoles have no key: they load the standard preset and keep their binding. */
    public void load(int[] doctrineArr, int[] customArr, long[] disabledArr) {
        doctrine = doctrineArr == null || doctrineArr.length == 0 ? new EcsDoctrine() : EcsDoctrine.decode(doctrineArr);
        custom = customArr == null || customArr.length != EcsDoctrine.LENGTH ? null : EcsDoctrine.decode(customArr).encode();
        disabled.clear();
        if (disabledArr != null) for (int i = 0; i < disabledArr.length && i < MAX_DISABLED; i++) disabled.add(disabledArr[i]);
        clearRuntime();
    }

    public void clearRuntime() {
        queue.clear();
        ledger.clear();
        rcwsJobs.clear();
        tracks.clear();
        lastPos.clear();
        lastReason.clear();
        seen.clear();
        lastPlan = null;
    }

    // ------------------------------------------------------------------ views

    public EcsDoctrine doctrine() {
        return doctrine;
    }

    public EcsShotLedger ledger() {
        return ledger;
    }

    public EcsConfirmQueue queue() {
        return queue;
    }

    public EcsEventLog log() {
        return log;
    }

    public EcsRejectTally tally() {
        return tally;
    }

    public EcsPlan lastPlan() {
        return lastPlan;
    }

    public List<EcsShooterState> shooters() {
        return shooters;
    }

    public boolean isDisabled(long key) {
        return disabled.contains(key);
    }

    public Ecs2Frame frame(EcsWorld w, ApsMode mode, List<EcsAntennaOption> antennas) {
        long now = w.now();
        List<EcsFrameTrack> ft = new ArrayList<>();
        for (EcsTrackView t : tracks.values()) {
            if (ft.size() >= Ecs2Frame.MAX_TRACKS) break;
            EcsRejectReason r = lastPlan == null ? EcsRejectReason.NO_RADAR
                    : lastPlan.reasons().getOrDefault(t.id(), EcsRejectReason.NONE);
            int intent = lastPlan == null ? 0 : lastPlan.intent().getOrDefault(t.id(), 0);
            int opp = lastPlan == null ? -1 : lastPlan.opportunities().getOrDefault(t.id(), -1);
            ft.add(new EcsFrameTrack(t.id(), t.cls().code, t.value(), r.code, intent, ledger.liveMask(t.id()), opp,
                    ledger.fired(t.id())));
        }
        List<EcsFrameCard> cards = new ArrayList<>();
        for (EcsPending p : queue.cards()) {
            if (cards.size() >= Ecs2Frame.MAX_CARDS) break;
            cards.add(new EcsFrameCard(p.threat(), p.kind().code, p.shooterIndex(), p.cls() == null ? 0 : p.cls().code,
                    (int) Math.max(0, Math.min(Integer.MAX_VALUE, now - p.createdTick())),
                    doctrine.autoConfirmSec * 20, p.confirmed()));
        }
        List<EcsShooterState> rel = new ArrayList<>();
        for (EcsShooterState s : shooters) {
            if (rel.size() >= Ecs2Frame.MAX_SHOOTERS) break;
            rel.add(new EcsShooterState(s.index(), s.kind(), s.key(), s.label(), s.x() - ox, s.y() - oy, s.z() - oz,
                    s.ready(), s.loaded(), s.cooldown(), s.inFlight(), s.health(), s.enabled() && !disabled.contains(s.key()),
                    s.yawDeg(), s.firing(), s.minRange(), s.maxRange(), s.target()));
        }
        List<EcsFrameInterceptor> icpt = new ArrayList<>();
        for (UUID th : ledger.threats()) {
            for (EcsShot s : ledger.shots(th)) {
                if (s.state() != EcsShotState.LIVE || s.interceptorId() <= 0 || icpt.size() >= Ecs2Frame.MAX_INTERCEPTORS) continue;
                double[] st = w.interceptorState(s.interceptorId());
                if (st == null) continue;
                EcsTrackView t = tracks.get(th);
                double[] pip = null;
                if (t != null) {
                    double speed = Math.sqrt(st[3] * st[3] + st[4] * st[4] + st[5] * st[5]);
                    pip = EcsGeometry.intercept(st[0], st[1], st[2], Math.max(speed, w.vlsSpeedBpt()),
                            t.x(), t.y(), t.z(), t.vx(), t.vy(), t.vz());
                }
                icpt.add(new EcsFrameInterceptor(th, s.kind().code, (float) (st[0] - ox), (float) (st[1] - oy), (float) (st[2] - oz),
                        (float) st[3], (float) st[5], pip != null,
                        pip == null ? 0f : (float) (pip[1] - ox), pip == null ? 0f : (float) (pip[3] - oz)));
            }
        }
        long[] stats = {ledger.fired(EcsShooterKind.VLS), ledger.fired(EcsShooterKind.FLEET_SAM), ledger.fired(EcsShooterKind.CIWS),
                ledger.fired(EcsShooterKind.RCWS), ledger.hits(), ledger.gunKills(), ledger.misses(), ledger.lost(),
                ledger.superseded(), ledger.hitRatePct()};
        List<EcsAntennaOption> ant = antennas == null ? List.of()
                : antennas.subList(0, Math.min(Ecs2Frame.MAX_ANTENNAS, antennas.size()));
        return new Ecs2Frame(doctrine.encode(), mode.ordinal(), custom != null, ft, cards, rel, icpt, log.flashes(now),
                log.recent(Ecs2Frame.MAX_LOG), stats, tally.snapshot(), List.copyOf(ant), log.seq());
    }

    public Ecs2Hud hud(long now) {
        List<EcsHudThreat> out = new ArrayList<>();
        int alert = 0;
        List<EcsTrackView> sorted = new ArrayList<>(tracks.values());
        sorted.removeIf(t -> t.cls() == EcsThreatClass.FRIENDLY);
        sorted.sort(EcsPlanner.comparator(EcsPriority.TTI));
        for (EcsTrackView t : sorted) {
            alert = Math.max(alert, 1);
            if (t.inbound()) {
                alert = Math.max(alert, 2);
                if ((t.ttiSec() >= 0 && t.ttiSec() < 8) || t.distance() < doctrine.innerR * 1.5) alert = 3;
            }
            if (out.size() < Ecs2Hud.MAX_THREATS) {
                out.add(new EcsHudThreat((float) EcsGeometry.bearingDeg(ox, oz, t.x(), t.z()), (float) t.distance(),
                        (float) t.ttiSec(), t.cls().code, t.value(), t.inbound()));
            }
        }
        return new Ecs2Hud(lastMode.ordinal(), alert, queue.size(), ledger.hits() + ledger.gunKills(), out);
    }
}
