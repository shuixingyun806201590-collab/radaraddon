package com.yourname.radaraddon.deadlystrike.learn;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded in-memory receipts. Each admitted projectile has an independent terminal outcome. */
public final class DsLearnTrace {
    static final Object LOCK = new Object();
    private static final Map<Long, DsLearnEpisode> SHOTS = new LinkedHashMap<>();
    private static final Map<Long, DsLearnEpisode> ALL = new LinkedHashMap<>();
    private static final Map<java.util.UUID, Long> BODIES = new java.util.HashMap<>();
    private static final Map<Long, String> SOURCES = new java.util.HashMap<>();
    private static final Map<Long, Pend> PENDING = new java.util.HashMap<>();
    private static final Map<Object, Map<String, Long>> VICTIMS = new java.util.IdentityHashMap<>();
    private static final ThreadLocal<Window> WINDOW = new ThreadLocal<>();
    private static long nextShot = 1L;
    private DsLearnTrace() {}

    /** Separate diagnostic rows in the existing episode. No shot IDs, rewards or synthetic outcomes. */
    public static boolean audit(DsLearnLease lease, DsDecisionEvidence evidence) {
        synchronized (LOCK) {
            DsLearnEpisode ep = ensure(lease);
            if (ep == null || ep.sealed || evidence == null || evidence.tick < ep.lastTick) return false;
            for (DsDecisionEvidence row : ep.audit)
                if (row.tick == evidence.tick && row.actionId.equals(evidence.actionId)) return false;
            // At most one important sample every second and eight samples per sortie.
            if (!ep.audit.isEmpty() && evidence.tick - ep.audit.get(ep.audit.size() - 1).tick < 20) return false;
            if (ep.audit.size() >= 8) { ep.auditDrops++; return false; }
            ep.audit.add(evidence);
            ep.lastTick = Math.max(ep.lastTick, evidence.tick);
            return true;
        }
    }

    public static void auditDrop(DsLearnLease lease) {
        synchronized (LOCK) { DsLearnEpisode ep=ensure(lease); if(ep!=null&&!ep.sealed)ep.auditDrops++; }
    }

    public static boolean wantsAudit(DsLearnLease lease, long tick) {
        synchronized (LOCK) {
            DsLearnEpisode ep=ensure(lease);
            return ep!=null && !ep.sealed && tick>=ep.lastTick && ep.audit.size()<8
                    && (ep.audit.isEmpty() || tick-ep.audit.get(ep.audit.size()-1).tick>=20);
        }
    }

    public static DsLearnEpisode of(DsLearnLease lease) {
        synchronized (LOCK) { return lease == null ? null : lease.episode; }
    }
    public static long beginEpisode(DsLearnLease lease) {
        synchronized (LOCK) { DsLearnEpisode ep = ensure(lease); return ep == null ? 0L : ep.id; }
    }
    public static void held(DsLearnLease lease, long tick, DsLearnObs obs, DsRuleDecision decision) {
        synchronized (LOCK) {
            DsLearnEpisode ep = ensure(lease);
            if (ep == null || ep.sealed) return;
            // Repeated polls must not consume the bounded log repeatedly in the same tick.
            if (ep.lastTick == tick) return;
            add(ep, new DsLearnTransition(ep.nextDecision(), tick, obs,
                    decision == null ? null : decision.action, false, -1, 0, DsLearnKind.REJECT), 0);
        }
    }
    public static void refused(DsLearnLease lease, long tick, DsLearnObs obs) { held(lease, tick, obs, null); }
    public static void fired(DsLearnLease lease, long tick, DsLearnObs obs, DsRuleDecision decision, int spawned) {
        synchronized (LOCK) {
            DsLearnEpisode ep = ensure(lease);
            if (ep == null || ep.sealed) return;
            int count = Math.max(0, spawned);
            int tracked = Math.min(count, DsLearnBudget.MAX_SHOTS_PER_RECEIPT);
            tracked = Math.min(tracked, DsLearnBudget.MAX_EPISODE_SHOTS - ep.outcomes.size());
            if (tracked < count) { ep.truncated = true; ep.drops++; }
            if (nextShot > Long.MAX_VALUE - tracked) { ep.truncated = true; tracked = 0; }
            long first = tracked > 0 ? nextShot : 0;
            nextShot += tracked; // IDs are never reused on reset/world close.
            DsLearnTransition row = new DsLearnTransition(ep.nextDecision(), tick, obs,
                    decision == null ? null : decision.action, true, count, first,
                    count > 0 ? DsLearnKind.UNKNOWN : DsLearnKind.EMPTY);
            add(ep, row, tracked);
        }
    }
    /** Compatibility helper only; production should pass the exact lease. */
    public static void rtb(long shipId) {
        synchronized (LOCK) {
            DsLearnEpisode match = null;
            for (DsLearnEpisode ep : ALL.values()) if (ep.shipId == shipId && !ep.sealed) {
                if (match != null) return; // Ambiguous worlds: never tag both episodes.
                match = ep;
            }
            if (match != null) match.rtb = true;
        }
    }
    public static void rtb(DsLearnLease lease) {
        synchronized (LOCK) { if (lease != null && lease.live && lease.episode != null) lease.episode.rtb = true; }
    }
    public static void unload(DsLearnLease lease, long tick) {
        synchronized (LOCK) {
            DsLearnEpisode ep = of(lease);
            if (ep != null) { ep.unload = true; sealAndOffer(ep, Math.max(tick, ep.lastTick), false); }
        }
    }
    public static void advance(Object world, long tick) {
        synchronized (LOCK) {
            for (DsLearnEpisode ep : ALL.values())
                if (ep.world == world && ep.sealed && tick > ep.settleUntil) ep.frozen = true;
        }
    }
    public static void close(Object world) {
        synchronized (LOCK) {
            var it = ALL.values().iterator();
            while (it.hasNext()) {
                DsLearnEpisode ep = it.next();
                if (ep.world != world) continue;
                ep.unload = true; sealAndOffer(ep, Math.max(0, ep.lastTick), true);
                unindex(ep); ep.world = null; it.remove();
            }
        }
    }
    public static boolean report(long shotId, long eventId, DsLearnKind kind, double applied, long tick) {
        synchronized (LOCK) {
            DsLearnEpisode ep = SHOTS.get(shotId);
            if (ep == null || eventId <= 0 || !credible(kind, applied)) return false;
            Long born = ep.shotTicks.get(shotId);
            if (born == null || tick < born) return false;
            if (!ep.accepts(tick)) { ep.late++; return false; }
            // Terminal outcome is per projectile, so repeated event IDs need no unbounded set.
            if (ep.outcomes.get(shotId) != DsLearnKind.UNKNOWN) return false;
            double part = DsLearnReward.contribution(kind, applied, rangeOf(ep, shotId), false);
            // Without a victim identity the legacy API can credit at most one kill per sortie.
            if (kind == DsLearnKind.KILL) ep.kills = Math.min(1, ep.kills + 1);
            else if (part > 0) ep.damageCredit = Math.min(DsLearnReward.DAMAGE_CAP, ep.damageCredit + part);
            ep.outcomes.put(shotId, kind);
            if (ep.dropped.containsKey(shotId)) ep.dropped.put(shotId, kind);
            DsLearnTransition row = ep.byShot.get(shotId);
            // The legacy summary field means the first round only, never the entire salvo.
            if (row != null && row.shotId == shotId) row.outcome = kind;
            return true;
        }
    }
    public static DsLearnKind outcome(long shotId) {
        synchronized (LOCK) {
            DsLearnEpisode ep = SHOTS.get(shotId);
            return ep == null ? null : ep.outcomes.get(shotId);
        }
    }
    public static int retainedShots() { synchronized (LOCK) { return SHOTS.size(); } }
    public static int retainedEpisodes() { synchronized (LOCK) { return ALL.size(); } }
    private static void add(DsLearnEpisode ep, DsLearnTransition row, int shots) {
        ep.lastTick = Math.max(ep.lastTick, row.tick);
        boolean room = ep.room();
        if (room) ep.rows.add(row); else { ep.truncated = true; ep.drops++; }
        for (int i = 0; i < shots; i++) {
            long id = row.shotId + i;
            ep.outcomes.put(id, DsLearnKind.UNKNOWN); ep.shotTicks.put(id, row.tick); SHOTS.put(id, ep);
            if (room) ep.byShot.put(id, row);
            else { ep.dropped.put(id, DsLearnKind.UNKNOWN); ep.droppedObs.put(id, row.obs); }
        }
    }
    private static DsLearnEpisode ensure(DsLearnLease lease) {
        if (lease == null || !lease.live) return null;
        if (lease.episode == null) {
            if (ALL.size() >= DsLearnBudget.MAX_RETAINED_EPISODES) {
                var it = ALL.values().iterator(); DsLearnEpisode oldest = it.next(); it.remove();
                oldest.truncated = true; sealAndOffer(oldest, Math.max(0, oldest.lastTick), true); unindex(oldest); oldest.world = null;
            }
            lease.episode = DsLearnEpisode.open(lease.shipId, ++lease.session.generation);
            lease.episode.world = lease.world; ALL.put(lease.episode.id, lease.episode);
        }
        return lease.episode;
    }
    private static void unindex(DsLearnEpisode ep) {
        for (long id : ep.outcomes.keySet()) { SHOTS.remove(id); SOURCES.remove(id); PENDING.remove(id); }
        BODIES.entrySet().removeIf(entry -> ep.outcomes.containsKey(entry.getValue()));
        for (var book : VICTIMS.values()) book.entrySet().removeIf(entry -> ep.outcomes.containsKey(entry.getValue()));
        VICTIMS.values().removeIf(Map::isEmpty);
    }
    private static void sealAndOffer(DsLearnEpisode ep, long tick, boolean freeze) {
        boolean fresh = !ep.sealed;
        ep.seal(tick, freeze);
        if (fresh) DsLearnStore.offer(ep);
    }
    private static boolean credible(DsLearnKind kind, double applied) {
        return Double.isFinite(applied) && applied > 0 && (kind == DsLearnKind.HIT || kind == DsLearnKind.KILL
                || kind == DsLearnKind.ASSIST || kind == DsLearnKind.FRIENDLY);
    }
    private static double rangeOf(DsLearnEpisode ep, long id) {
        DsLearnTransition row = ep.byShot.get(id); DsLearnObs obs = row == null ? ep.droppedObs.get(id) : row.obs;
        if (obs != null && DsLearnRange.known(obs.range)) return obs.range;
        DsLearnContract contract = ep.contracts.get(id);
        return contract == null ? DsLearnRange.UNKNOWN : contract.range;
    }

    /** Opens a same-thread receipt so each admitted entity can take its own shot id. */
    public static void openReceipt(DsLearnLease lease, long tick, DsLearnObs obs, DsRuleDecision decision) {
        Window window = new Window();
        window.lease = lease; window.tick = tick; window.obs = obs; window.decision = decision;
        WINDOW.set(window);
    }

    /** Binds one admitted entity. Zero means this round is not tracked. */
    public static long bind(java.util.UUID entity, String weapon, String source) {
        Window window = WINDOW.get();
        if (window == null || entity == null || BODIES.containsKey(entity)) return 0L;
        synchronized (LOCK) {
            DsLearnEpisode ep = ensure(window.lease);
            if (ep == null || ep.sealed || window.bound >= DsLearnBudget.MAX_SHOTS_PER_RECEIPT
                    || ep.outcomes.size() >= DsLearnBudget.MAX_EPISODE_SHOTS || nextShot == Long.MAX_VALUE) {
                if (ep != null) { ep.truncated = true; ep.drops++; }
                return 0L;
            }
            long id = nextShot++;
            ep.outcomes.put(id, DsLearnKind.UNKNOWN); ep.shotTicks.put(id, window.tick); SHOTS.put(id, ep);
            BODIES.put(entity, id);
            remember(ep, id, window.tick, source, 0L, weapon, window.lease.shipId, window.obs == null ? Double.NaN : window.obs.range);
            window.ids.add(id); window.bound++; if (window.first == 0L) window.first = id;
            return id;
        }
    }

    static int pendingReceipt() {
        Window window = WINDOW.get();
        return window == null ? 0 : window.bound;
    }

    static void discardReceipt() { WINDOW.remove(); }

    /** -1 aborts a failed launch without inventing a receipt. Otherwise returns the admitted count. */
    public static int closeReceipt(int reported) {
        Window window = WINDOW.get(); WINDOW.remove();
        if (window == null) return reported;
        synchronized (LOCK) {
            if (window.bound > 0) {
                DsLearnEpisode ep = ensure(window.lease);
                if (ep != null) {
                    add(ep, new DsLearnTransition(ep.nextDecision(), window.tick, window.obs,
                            window.decision == null ? null : window.decision.action, true, window.bound, window.first,
                            DsLearnKind.UNKNOWN), 0);
                    if (!ep.rows.isEmpty() && ep.rows.get(ep.rows.size() - 1).shotId == window.first)
                        for (long id : window.ids) ep.byShot.put(id, ep.rows.get(ep.rows.size() - 1));
                }
                return window.bound;
            }
            if (reported < 0) return 0;
            // An actuator's count without admitted identities cannot manufacture logical shots.
            // Keep the physical caller's count, but leave its learning outcome unknown.
            return Math.max(0, reported);
        }
    }

    public static long reserve(DsLearnLease lease, long tick, String source, long target, String provider, long team, double range) {
        synchronized (LOCK) {
            DsLearnEpisode ep = ensure(lease);
            if (ep == null || ep.sealed || ep.outcomes.size() >= DsLearnBudget.MAX_EPISODE_SHOTS || nextShot == Long.MAX_VALUE) {
                if (ep != null) { ep.truncated = true; ep.drops++; }
                return 0L;
            }
            long id = nextShot++;
            ep.outcomes.put(id, DsLearnKind.UNKNOWN); ep.shotTicks.put(id, tick); SHOTS.put(id, ep);
            remember(ep, id, tick, source, target, provider, team, range);
            ep.pendingReserve = id;
            return id;
        }
    }

    public static boolean confirm(long shot, java.util.UUID entity) {
        synchronized (LOCK) {
            DsLearnEpisode ep = SHOTS.get(shot);
            if (ep == null || entity == null || ep.outcomes.get(shot) != DsLearnKind.UNKNOWN) return false;
            if (BODIES.containsKey(entity) && BODIES.get(entity) != shot) return false;
            BODIES.put(entity, shot);
            if (ep.byShot.containsKey(shot)) return true;
            long born = ep.shotTicks.getOrDefault(shot, ep.lastTick);
            add(ep, new DsLearnTransition(ep.nextDecision(), born, null, null, true, 1, shot, DsLearnKind.UNKNOWN), 0);
            if (!ep.rows.isEmpty() && ep.rows.get(ep.rows.size() - 1).shotId == shot)
                ep.byShot.put(shot, ep.rows.get(ep.rows.size() - 1));
            if (ep.pendingReserve == shot) ep.pendingReserve = 0L;
            return true;
        }
    }

    public static void abandon(long shot) {
        synchronized (LOCK) {
            DsLearnEpisode ep = SHOTS.get(shot);
            if (ep == null || ep.outcomes.get(shot) != DsLearnKind.UNKNOWN) return;
            // A reservation is an intention. Rejection cannot consume ammunition or train a tactic.
            if (ep.byShot.containsKey(shot)) return;
            ep.outcomes.put(shot, DsLearnKind.REJECT);
            if (ep.pendingReserve == shot) ep.pendingReserve = 0L;
        }
    }

    public static boolean belongs(Object world, long shot) {
        synchronized (LOCK) { DsLearnEpisode ep = SHOTS.get(shot); return ep != null && ep.world == world; }
    }

    public static long shotCursor(DsLearnLease lease) {
        synchronized (LOCK) {
            DsLearnEpisode ep = of(lease);
            long last = 0L;
            if (ep != null) for (long shot : ep.outcomes.keySet()) last = Math.max(last, shot);
            return last;
        }
    }

    /** Bounded references to admitted bodies only, for the sampled decision in the same episode. */
    public static String admittedAfter(DsLearnLease lease, long cursor) {
        synchronized (LOCK) {
            DsLearnEpisode ep = of(lease);
            if (ep == null) return "UNKNOWN";
            StringBuilder result = new StringBuilder();
            for (long shot : ep.outcomes.keySet()) {
                if (shot <= cursor || !ep.byShot.containsKey(shot) || !BODIES.containsValue(shot)) continue;
                String value = (result.isEmpty() ? "" : ",") + shot;
                if (result.length() + value.length() > 120) { result.append(",..."); break; }
                result.append(value);
            }
            return result.isEmpty() ? "NONE_ADMITTED" : result.toString();
        }
    }

    public static String source(long shot) { synchronized (LOCK) { return SOURCES.get(shot); } }

    public static long shot(java.util.UUID entity) {
        synchronized (LOCK) { Long id = entity == null ? null : BODIES.get(entity); return id == null ? 0L : id; }
    }

    public static DsLearnContract contract(long shot) {
        synchronized (LOCK) { DsLearnEpisode ep = SHOTS.get(shot); return ep == null ? null : ep.contracts.get(shot); }
    }

    /** A mismatched, expired, or unsupported source is not consumed. */
    public static boolean support(long shot, String source, long target, long team, int generation, long tick) {
        synchronized (LOCK) {
            DsLearnEpisode ep = SHOTS.get(shot);
            DsLearnContract contract = ep == null ? null : ep.contracts.get(shot);
            if (contract == null || ep.outcomes.get(shot) != DsLearnKind.UNKNOWN || !ep.accepts(tick)
                    || !DsLearnGuide.supported(source)) return false;
            return source.equals(contract.source) && target == contract.target && team == contract.team
                    && team > 0L && generation == contract.generation;
        }
    }

    /** Keeps the logical shot id when the entity body is replaced. */
    public static boolean transfer(long shot, java.util.UUID next, long tick) {
        synchronized (LOCK) {
            DsLearnEpisode ep = SHOTS.get(shot);
            if (ep == null || next == null || !ep.accepts(tick) || ep.outcomes.get(shot) == null) return false;
            Long owner = BODIES.get(next);
            if (owner != null && owner != shot) return false;
            BODIES.entrySet().removeIf(entry -> entry.getValue() == shot);
            BODIES.put(next, shot);
            if (shot >= nextShot) nextShot = shot + 1L;
            return true;
        }
    }

    /** Reattaches a loaded shot without allocating a new id or moving the live episode counter. */
    /** Rebuilds a shot from the entity's own stamp after a reload. A live shot is only retargeted. */
    public static boolean recall(Object world, long shot, java.util.UUID entity, String source, long target,
            String provider, long team, int generation, double range, long tick) {
        if (DsLearnPilot.worldEpoch(world) == null) return false;
        synchronized (LOCK) {
            if (SHOTS.containsKey(shot)) {
                DsLearnContract existing = contract(shot);
                // Rejoining the same saved body is allowed. A numeric ID collision must not steal a new shot.
                return belongs(world, shot) && shot(entity) == shot && existing != null
                        && existing.source.equals(source) && existing.target == target && existing.team == team
                        && existing.generation == generation && existing.provider.equals(provider)
                        && transfer(shot, entity, tick);
            }
            if (world == null || entity == null || shot <= 0L || generation <= 0 || !DsLearnGuide.known(source)
                    || !DsLearnContract.safe(provider) || team <= 0L || ALL.size() >= DsLearnBudget.MAX_RETAINED_EPISODES) return false;
            DsLearnEpisode ep = DsLearnEpisode.open(team, generation);
            ep.world = world;
            long born = Math.max(0L, tick);
            ep.outcomes.put(shot, DsLearnKind.UNKNOWN); ep.shotTicks.put(shot, born);
            remember(ep, shot, born, source, target, provider, team, range);
            add(ep, new DsLearnTransition(ep.nextDecision(), born, null, null, true, 1, shot, DsLearnKind.UNKNOWN), 0);
            if (!ep.rows.isEmpty() && ep.rows.get(ep.rows.size() - 1).shotId == shot)
                ep.byShot.put(shot, ep.rows.get(ep.rows.size() - 1));
            SHOTS.put(shot, ep); ALL.put(ep.id, ep); BODIES.put(entity, shot);
            if (shot >= nextShot) nextShot = shot + 1L;
            return true;
        }
    }

    public static boolean adopt(Object world, DsLearnEpisode loaded, long shot, java.util.UUID entity, long tick) {
        if (DsLearnPilot.worldEpoch(world) == null) return false;
        synchronized (LOCK) {
            if (world == null || loaded == null || entity == null || SHOTS.containsKey(shot) || ALL.containsKey(loaded.id)) return false;
            DsLearnContract contract = loaded.contracts.get(shot);
            if (contract == null || loaded.outcomes.get(shot) == null || !loaded.accepts(tick)) return false;
            loaded.world = world;
            SHOTS.put(shot, loaded); ALL.put(loaded.id, loaded);
            SOURCES.put(shot, contract.source); BODIES.put(entity, shot);
            if (shot >= nextShot) nextShot = shot + 1L;
            return true;
        }
    }

    private static void remember(DsLearnEpisode ep, long id, long tick, String source, long target, String provider, long team, double range) {
        DsLearnContract contract = new DsLearnContract(id, target, provider, team, ep.generation, source, range, tick);
        ep.contracts.put(id, contract); SOURCES.put(id, contract.source);
    }

    public static boolean note(long shot, String victim, double applied, boolean killed, boolean friendly, long tick) {
        return noteEffect(shot, victim, "HEALTH", applied, killed, friendly, tick);
    }

    public static boolean noteEffect(long shot, String victim, String unit, double applied, boolean killed, boolean friendly, long tick) {
        synchronized (LOCK) {
            DsLearnEpisode ep = SHOTS.get(shot);
            Long born = ep == null ? null : ep.shotTicks.get(shot);
            if (ep == null || victim == null || victim.isBlank() || born == null || tick < born || !credible(killed ? DsLearnKind.KILL : DsLearnKind.HIT, applied)) return false;
            if (victim.length() > 80 || !("HEALTH".equals(unit) || "BLOCKS".equals(unit) || "MASS_FRACTION".equals(unit))) return false;
            if (!ep.accepts(tick)) { ep.late++; return false; }
            DsLearnKind previous = ep.outcomes.get(shot);
            if (previous != DsLearnKind.UNKNOWN && !(previous == DsLearnKind.HIT && (killed || friendly))) return false;
            Pend pend = PENDING.get(shot);
            if (pend != null && pend.tick == tick && pend.victim.equals(victim) && pend.unit.equals(unit) && pend.kill == killed
                    && pend.friendly == friendly && pend.applied >= applied) return false;
            if (pend != null && (!pend.victim.equals(victim) || !pend.unit.equals(unit))) {
                // Never combine victim A's death with victim B's identity. Keep the strongest exact receipt.
                if (pend.friendly || !friendly && (pend.kill || !killed
                        && (!pend.unit.equals(unit) || pend.applied >= applied))) { ep.effectDrops++; return false; }
                pend = null;
            }
            if (pend == null) pend = new Pend();
            pend.victim = victim; pend.unit = unit; pend.applied = Math.max(pend.applied, applied); pend.kill |= killed; pend.friendly |= friendly; pend.tick = tick;
            PENDING.put(shot, pend);
            return true;
        }
    }

    public static void flush(Object world, long tick) {
        synchronized (LOCK) {
            var it = PENDING.entrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                DsLearnEpisode ep = SHOTS.get(entry.getKey());
                if (ep == null || ep.world != world || entry.getValue().tick > tick) continue;
                Pend pend = entry.getValue(); it.remove();
                Map<String, Long> victims = VICTIMS.computeIfAbsent(world, unused -> new java.util.HashMap<>());
                DsLearnKind kind = pend.friendly ? DsLearnKind.FRIENDLY : pend.kill ? DsLearnKind.KILL : DsLearnKind.HIT;
                if (pend.kill && !pend.friendly) {
                    Long earlier = victims.get(pend.victim);
                    if (earlier != null && earlier != entry.getKey() && SHOTS.get(earlier) != null
                            && SHOTS.get(earlier).outcomes.get(earlier) == DsLearnKind.UNKNOWN)
                        commit(earlier, DsLearnKind.ASSIST, pend.applied, tick);
                    if (earlier != null && earlier != entry.getKey() && outcome(earlier) == DsLearnKind.KILL)
                        kind = DsLearnKind.ASSIST;
                }
                commit(entry.getKey(), kind, pend.applied, tick);
                if (ep.effects.containsKey(entry.getKey()) || ep.effects.size() < 32)
                    ep.effects.put(entry.getKey(), new DsShotEffect(pend.victim, pend.unit, pend.applied, pend.tick, pend.kill));
                else ep.effectDrops++;
                Long prior = victims.get(pend.victim);
                if ((kind == DsLearnKind.HIT || kind == DsLearnKind.KILL)
                        && (prior == null || outcome(prior) != DsLearnKind.KILL)) victims.put(pend.victim, entry.getKey());
            }
        }
    }

    public static java.util.List<java.util.UUID> bodies(Object world) {
        synchronized (LOCK) {
            java.util.List<java.util.UUID> ids = new java.util.ArrayList<>();
            for (var entry : BODIES.entrySet()) {
                DsLearnEpisode ep = SHOTS.get(entry.getValue());
                if (ep != null && ep.world == world) ids.add(entry.getKey());
            }
            return ids;
        }
    }

    private static void commit(long shot, DsLearnKind kind, double applied, long tick) {
        DsLearnEpisode ep = SHOTS.get(shot);
        DsLearnKind previous = ep == null ? null : ep.outcomes.get(shot);
        boolean upgrade = previous == DsLearnKind.HIT && (kind == DsLearnKind.KILL || kind == DsLearnKind.FRIENDLY);
        if (ep == null || previous != DsLearnKind.UNKNOWN && !upgrade || !ep.accepts(tick)) {
            if (ep != null && !ep.accepts(tick)) ep.late++;
            return;
        }
        double part = DsLearnReward.contribution(kind, applied, rangeOf(ep, shot), false);
        if (kind == DsLearnKind.KILL) ep.kills = Math.min(DsLearnBudget.MAX_EPISODE_SHOTS, ep.kills + 1);
        else if (part > 0) ep.damageCredit = Math.min(DsLearnReward.DAMAGE_CAP, ep.damageCredit + part);
        ep.outcomes.put(shot, kind);
        if (ep.dropped.containsKey(shot)) ep.dropped.put(shot, kind);
        DsLearnTransition row = ep.byShot.get(shot);
        if (row != null && row.shotId == shot) row.outcome = kind;
    }

    private static final class Window {
        DsLearnLease lease; long tick; DsLearnObs obs; DsRuleDecision decision; int bound; long first;
        final java.util.ArrayList<Long> ids = new java.util.ArrayList<>();
    }
    private static final class Pend { String victim = "", unit = "HEALTH"; double applied; boolean kill, friendly; long tick; }
}
