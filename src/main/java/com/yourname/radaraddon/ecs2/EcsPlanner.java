package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.aps.ApsMode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * ECS-2 engagement planner. Pure: measured tracks + weapon states + doctrine + ledger in, a plan out.
 * Gates in order: measured and fresh, not friendly, doctrine response, weapons status, zone, weapon fit,
 * shoot-look-shoot / shots per threat, ammunition reserve, budget, then the mode gate (auto / semi / manual).
 */
public final class EcsPlanner {
    private EcsPlanner() {}

    /**
     * @param mode         console mode
     * @param otherStation another console already has a live interceptor on this threat
     * @param vlsBpt       VLS interceptor cruise speed with the world tuning (blocks per tick)
     * @param samBpt       fleet SAM speed estimate (blocks per tick)
     */
    public static EcsPlan plan(EcsDoctrine d, ApsMode mode, List<EcsTrackView> tracks, List<EcsShooterState> shooters,
                               EcsShotLedger ledger, EcsConfirmQueue queue, Predicate<UUID> otherStation,
                               double vlsBpt, double samBpt, long now) {
        List<EcsPlanItem> fire = new ArrayList<>(), recommend = new ArrayList<>(), rcws = new ArrayList<>();
        Map<UUID, EcsRejectReason> reasons = new LinkedHashMap<>();
        List<UUID> guns = new ArrayList<>();
        Map<UUID, Integer> opportunities = new HashMap<>(), intent = new HashMap<>();
        EcsGunPolicy gunPolicy = mode == ApsMode.OFF ? EcsGunPolicy.RELEASE
                : d.status == EcsWeaponsStatus.HOLD ? EcsGunPolicy.HOLD : EcsGunPolicy.DISPATCH;

        List<EcsTrackView> order = new ArrayList<>(tracks);
        order.sort(comparator(d.priority));

        // VLS pool: rounds and cells that can launch this scan.
        int vlsCells = 0, vlsRounds = 0;
        boolean vlsCooling = false, vlsLoaded = false;
        for (EcsShooterState s : shooters) {
            if (s.kind() != EcsShooterKind.VLS || !s.enabled() || s.health() <= 0) continue;
            vlsRounds += s.loaded();
            if (s.loaded() > 0) vlsLoaded = true;
            if (s.usable()) vlsCells++;
            else if (s.loaded() > 0 && s.cooldown() > 0) vlsCooling = true;
        }
        boolean vlsOn = d.kindEnabled(EcsShooterKind.VLS);
        Set<Integer> usedShooters = new HashSet<>();
        int launches = 0, considered = 0;

        for (EcsTrackView t : order) {
            UUID id = t.id();
            opportunities.put(id, opportunities(t, d, t.air() ? samBpt : vlsBpt));
            if (considered >= EcsBudget.MAX_TARGETS) { reasons.put(id, EcsRejectReason.BUDGET); continue; }
            considered++;
            EcsRejectReason pre = preGate(d, t);
            if (pre != null) { reasons.put(id, pre); continue; }
            EcsResponse resp = d.response(t.cls());
            EcsShooterKind pref = queue.preferred(id);
            boolean manualOrder = queue.takeManual(id, now);
            boolean vetoed = queue.vetoed(id, now);

            // Gun layer: CIWS for munitions inside the inner zone, RCWS for slow platforms.
            boolean gunsWanted = (resp.guns() || pref == EcsShooterKind.CIWS || pref == EcsShooterKind.RCWS) && !vetoed;
            boolean gunsAllowed = d.ciwsAlwaysAuto || mode == ApsMode.AUTO || manualOrder || queue.ready(id, now, d.autoConfirmSec);
            if (gunsWanted && !gunsAllowed && mode == ApsMode.SEMI && gunPolicy == EcsGunPolicy.DISPATCH
                    && t.gunOk() && !t.air() && d.kindEnabled(EcsShooterKind.CIWS) && t.distance() <= d.innerR
                    && !resp.missiles()) {
                recommend.add(new EcsPlanItem(id, EcsShooterKind.CIWS, -1, 1, t.cls(), EcsLogCode.RECOMMEND));
                intent.merge(id, EcsShooterKind.CIWS.bit(), (a, b) -> a | b);
            }
            if (gunsWanted && gunsAllowed && gunPolicy == EcsGunPolicy.DISPATCH) {
                if (t.gunOk() && !t.air() && d.kindEnabled(EcsShooterKind.CIWS) && t.distance() <= d.innerR
                        && guns.size() < EcsBudget.MAX_GUN_TARGETS) {
                    guns.add(id);
                    intent.merge(id, EcsShooterKind.CIWS.bit(), (a, b) -> a | b);
                }
                if (t.air() && d.kindEnabled(EcsShooterKind.RCWS) && t.speedBpt() <= EcsBudget.RCWS_MAX_TARGET_BPT
                        && rcws.size() < EcsBudget.MAX_RCWS) {
                    EcsShooterState st = pickRcws(shooters, usedShooters, t);
                    if (st != null) {
                        usedShooters.add(st.index());
                        rcws.add(new EcsPlanItem(id, EcsShooterKind.RCWS, st.index(), 1, t.cls(), EcsLogCode.GUN_ENGAGE));
                        intent.merge(id, EcsShooterKind.RCWS.bit(), (a, b) -> a | b);
                    }
                }
            }

            boolean missilesWanted = (resp.missiles() || pref == EcsShooterKind.VLS || pref == EcsShooterKind.FLEET_SAM)
                    && pref != EcsShooterKind.CIWS && pref != EcsShooterKind.RCWS;
            if (!missilesWanted) {
                boolean card = recommend.stream().anyMatch(r -> r.threat().equals(id));
                reasons.put(id, card ? EcsRejectReason.PENDING : intent.containsKey(id) ? EcsRejectReason.GUN_LAYER
                        : vetoed ? EcsRejectReason.REJECTED : EcsRejectReason.OUT_OF_ZONE);
                continue;
            }
            if (vetoed) { reasons.put(id, EcsRejectReason.REJECTED); continue; }
            // Shots per threat is the total of chances; shoot-look-shoot waits for each result, ripple does not.
            int allowed = resp == EcsResponse.SALVO ? Math.max(2, d.shots) : d.shots;
            int live = ledger.live(id), fired = ledger.fired(id), remaining = allowed - fired;
            boolean sls = d.shootLookShoot && resp != EcsResponse.SALVO;
            if (live > 0 && (sls || remaining <= 0)) {
                reasons.put(id, EcsRejectReason.WAIT_RESULT);
                intent.merge(id, ledger.liveMask(id), (a, b) -> a | b);
                continue;
            }
            if (remaining <= 0) { reasons.put(id, EcsRejectReason.SHOTS_DONE); continue; }
            if (live == 0 && otherStation.test(id)) { reasons.put(id, EcsRejectReason.OTHER_STATION); continue; }
            int want = sls ? 1 : Math.min(remaining, EcsBudget.MAX_ROUNDS_PER_THREAT_SCAN);

            EcsPlanItem item;
            if (t.air()) {
                if (pref == EcsShooterKind.VLS) { reasons.put(id, EcsRejectReason.INCOMPATIBLE); continue; }
                if (!d.kindEnabled(EcsShooterKind.FLEET_SAM)) { reasons.put(id, EcsRejectReason.NO_SHOOTER); continue; }
                EcsRejectReason[] why = {EcsRejectReason.NO_SHOOTER};
                EcsShooterState sam = pickSam(shooters, usedShooters, t, d, why);
                if (sam == null) { reasons.put(id, why[0]); continue; }
                item = new EcsPlanItem(id, EcsShooterKind.FLEET_SAM, sam.index(), 1, t.cls(), EcsLogCode.AUTO_FIRE);
            } else {
                if (pref == EcsShooterKind.FLEET_SAM || !t.vlsOk()) {
                    // Fleet SAMs guide on VS platforms only; a missile needs the VLS interceptor.
                    reasons.put(id, intent.containsKey(id) ? EcsRejectReason.GUN_LAYER : EcsRejectReason.INCOMPATIBLE);
                    continue;
                }
                if (!vlsOn) { reasons.put(id, EcsRejectReason.NO_SHOOTER); continue; }
                if (t.distance() > d.midR) { reasons.put(id, EcsRejectReason.OUT_OF_ZONE); continue; }
                if (t.distance() < EcsBudget.VLS_MIN_RANGE) { reasons.put(id, EcsRejectReason.TOO_CLOSE); continue; }
                if (vlsCells <= 0) {
                    reasons.put(id, vlsCooling ? EcsRejectReason.COOLDOWN : vlsLoaded ? EcsRejectReason.COOLDOWN : EcsRejectReason.NO_AMMO);
                    continue;
                }
                boolean emergency = t.inbound() && ((t.ttiSec() >= 0 && t.ttiSec() <= 8) || t.distance() <= d.midR * 0.6);
                if (!emergency && vlsRounds <= d.reserve) { reasons.put(id, EcsRejectReason.RESERVE); continue; }
                int n = Math.min(want, vlsCells);
                if (!emergency) n = Math.min(n, Math.max(0, vlsRounds - d.reserve));
                if (n <= 0) { reasons.put(id, EcsRejectReason.RESERVE); continue; }
                item = new EcsPlanItem(id, EcsShooterKind.VLS, -1, n, t.cls(), EcsLogCode.AUTO_FIRE);
            }

            // Mode gate.
            EcsLogCode origin;
            if (mode == ApsMode.OFF) { reasons.put(id, EcsRejectReason.OBSERVE); continue; }
            if (manualOrder) origin = EcsLogCode.MANUAL_FIRE;
            else if (mode == ApsMode.AUTO) origin = EcsLogCode.AUTO_FIRE;
            else if (mode == ApsMode.SEMI) {
                if (queue.timedOut(id, now, d.autoConfirmSec)) origin = EcsLogCode.TIMEOUT_FIRE;
                else if (queue.ready(id, now, d.autoConfirmSec)) origin = EcsLogCode.CONFIRMED;
                else {
                    EcsPlanItem card = new EcsPlanItem(item.threat(), item.kind(), item.shooterIndex(), item.rounds(), item.cls(), EcsLogCode.RECOMMEND);
                    recommend.add(card);
                    reasons.put(id, EcsRejectReason.PENDING);
                    intent.merge(id, item.kind().bit(), (a, b) -> a | b);
                    continue;
                }
            } else { reasons.put(id, EcsRejectReason.MANUAL); continue; }

            if (launches >= EcsBudget.MAX_LAUNCH_PER_SCAN) { reasons.put(id, EcsRejectReason.BUDGET); continue; }
            int rounds = Math.min(item.rounds(), EcsBudget.MAX_LAUNCH_PER_SCAN - launches);
            item = new EcsPlanItem(item.threat(), item.kind(), item.shooterIndex(), rounds, item.cls(), origin);
            fire.add(item);
            launches += rounds;
            intent.merge(id, item.kind().bit(), (a, b) -> a | b);
            if (item.kind() == EcsShooterKind.VLS) { vlsCells -= rounds; vlsRounds -= rounds; }
            else usedShooters.add(item.shooterIndex());
        }
        return new EcsPlan(fire, recommend, reasons, guns, rcws, gunPolicy, opportunities, intent);
    }

    /** Gates that do not depend on weapons: measurement, friend, doctrine, weapons status. */
    static EcsRejectReason preGate(EcsDoctrine d, EcsTrackView t) {
        if (!t.authorized()) return EcsRejectReason.STALE;
        if (t.cls() == EcsThreatClass.FRIENDLY) return EcsRejectReason.FRIENDLY;
        if (d.response(t.cls()) == EcsResponse.IGNORE) return EcsRejectReason.DOCTRINE_IGNORE;
        if (d.status == EcsWeaponsStatus.HOLD) return EcsRejectReason.HOLD;
        if (d.status == EcsWeaponsStatus.TIGHT && !t.inbound()) return EcsRejectReason.NOT_INBOUND;
        return null;
    }

    static Comparator<EcsTrackView> comparator(EcsPriority p) {
        Comparator<EcsTrackView> tti = Comparator.comparingDouble(t -> t.ttiSec() < 0 ? 1e9 : t.ttiSec());
        Comparator<EcsTrackView> dist = Comparator.comparingDouble(EcsTrackView::distance);
        Comparator<EcsTrackView> value = Comparator.comparingInt((EcsTrackView t) -> -t.value());
        Comparator<EcsTrackView> inbound = Comparator.comparing((EcsTrackView t) -> !t.inbound());
        return switch (p) {
            case DISTANCE -> inbound.thenComparing(dist).thenComparing(tti);
            case VALUE -> value.thenComparing(tti).thenComparing(dist);
            default -> inbound.thenComparing(tti).thenComparing(dist);
        };
    }

    /** Smallest-range fleet SAM that covers the target: long-range rounds are kept for long shots. */
    static EcsShooterState pickSam(List<EcsShooterState> shooters, Set<Integer> used, EcsTrackView t, EcsDoctrine d,
                                   EcsRejectReason[] why) {
        EcsShooterState best = null;
        boolean any = false, anyAmmo = false, inRange = false, tooClose = false;
        for (EcsShooterState s : shooters) {
            if (s.kind() != EcsShooterKind.FLEET_SAM || !s.enabled() || s.health() <= 0) continue;
            any = true;
            if (s.loaded() > 0) anyAmmo = true;
            double reach = Math.min(s.maxRange(), d.outerR);
            if (t.distance() > reach) continue;
            if (t.distance() < s.minRange()) { tooClose = true; continue; }
            inRange = true;
            if (!s.usable() || used.contains(s.index())) continue;
            if (best == null || s.maxRange() < best.maxRange()
                    || (s.maxRange() == best.maxRange() && dist2(s, t) < dist2(best, t))) best = s;
        }
        if (best == null) {
            why[0] = !any ? EcsRejectReason.NO_SHOOTER : !anyAmmo ? EcsRejectReason.NO_AMMO
                    : inRange ? EcsRejectReason.COOLDOWN : tooClose ? EcsRejectReason.TOO_CLOSE : EcsRejectReason.OUT_OF_ZONE;
        }
        return best;
    }

    static EcsShooterState pickRcws(List<EcsShooterState> shooters, Set<Integer> used, EcsTrackView t) {
        EcsShooterState best = null;
        for (EcsShooterState s : shooters) {
            if (s.kind() != EcsShooterKind.RCWS || !s.enabled() || s.health() <= 0 || s.loaded() <= 0) continue;
            if (used.contains(s.index())) continue;
            double r = Math.sqrt(dist2(s, t));
            if (r > s.maxRange() || r < s.minRange()) continue;
            if (best == null || r < Math.sqrt(dist2(best, t))) best = s;
        }
        return best;
    }

    private static double dist2(EcsShooterState s, EcsTrackView t) {
        double dx = s.x() - t.x(), dy = s.y() - t.y(), dz = s.z() - t.z();
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Remaining missile intercept chances before the threat reaches the inner zone (shoot-look-shoot cycles).
     * @return -1 when the track is not closing; 0..9 otherwise
     */
    public static int opportunities(EcsTrackView t, EcsDoctrine d, double interceptorBpt) {
        double closing = t.closingBpt();
        if (!(closing > 0.05)) return -1;
        double outer = t.air() ? d.outerR : d.midR;
        double inZone = Math.min(t.distance(), outer) - d.innerR;
        if (inZone <= 0) return 0;
        double ticksInZone = inZone / closing;
        double shot = Math.min(t.distance(), outer) / Math.max(0.5, interceptorBpt + closing) + 12;
        return (int) Math.max(0, Math.min(9, Math.floor(ticksInZone / shot) + 1));
    }
}
