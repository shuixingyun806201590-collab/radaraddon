package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.ai.TacticalWing;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.combat.ShipDamageLedger;
import com.yourname.radaraddon.deadlystrike.learn.*;
import com.yourname.radaraddon.deadlystrike.v2.*;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Radio call lifecycle -> existing reservations/arbiter/adapters -> actual receipts. No flight or weapon engine. */
public final class DsJointTasks {
    private static final Map<ServerLevel, Map<Long, DsJointUnit>> WORLDS = new IdentityHashMap<>();
    private DsJointTasks() {}

    public static void clear(Object world) { WORLDS.remove(world); }
    public static void clearAll() { WORLDS.clear(); }
    public static DsSituationSnapshot sharedPicture(ServerLevel level, long receiver, long sender) {
        Map<Long, DsJointUnit> units = WORLDS.get(level);
        if (units == null) return null;
        DsJointUnit from = units.get(sender);
        return linked(level, units.get(receiver), from) ? from.picture : null;
    }

    public static boolean owns(ServerLevel level, long id) {
        for (RadioCallSnap c : RadioNetSavedData.get(level).calls)
            if (c.joint != null && !c.joint.terminal() && c.joint.member(id) != null) return true;
        return false;
    }

    public static boolean tickSurface(ServerLevel level, com.yourname.radaraddon.vs2.VsShipCache.CachedShip ship) {
        if (DsV2Bindings.engaged(ship.id()) && !DsV2Bindings.auto(ship.id())) return false;
        Object body = VS2ReflectionHelper.getLoadedShipById(level, ship.id());
        DsJointUnit self = publish(level, ship.id(), body, ship.pos(), false, false, DsSurfaceSense.of(level, ship));
        RadioCallSnap call = update(level, self);
        if (call == null || call.joint.terminal()) return false;
        DsUnitAdapter adapter = DsDecisionAudit.wrapTask(level, ship.id(), "JOINT_RULE_V1", call.id,
                call.joint.member(ship.id()).role, new DsSurfaceDriver(level, ship.id()));
        for (DsActionProposal p : DsActionArbiter.grant(propose(level, self, call)).granted) {
            DsSituationSnapshot snap = "joint".equals(p.targetId) ? movementPicture(level, self, call) : self.picture;
            receipt(level, self, call, p, adapter.apply(p, snap));
        }
        return true;
    }

    public static DsJointUnit publish(ServerLevel level, long id, Object body, Vec3 own,
            boolean air, boolean heli, DsSituationSnapshot snap) {
        if (level == null || own == null || snap == null || !Double.isFinite(own.x) || !Double.isFinite(own.y)
                || !Double.isFinite(own.z) || snap.gameTime != level.getGameTime() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || DsStagingGate.blocks(id) || com.yourname.radaraddon.bench.BenchAcmGate.watches(id)) return null;
        Map<Long, DsJointUnit> units = WORLDS.computeIfAbsent(level, unused -> new LinkedHashMap<>());
        units.values().removeIf(u -> !u.fresh(snap.gameTime));
        if (!units.containsKey(id) && units.size() >= 64) return null;
        DsJointUnit u = new DsJointUnit(); u.id = id; u.team = TacticalWing.team(level, id);
        u.tick = snap.gameTime; u.own = own; u.air = air; u.heli = heli; u.picture = snap;
        DsJointUnit prior = units.get(id);
        u.gunAmmo = air ? Integer.MAX_VALUE
                : prior != null && !prior.air && snap.gameTime % 20 != 0 ? prior.gunAmmo : DsMountedGuns.ammunition(level, body);
        u.damageRatio = ShipDamageLedger.damageRatio(TacticalWing.world(level), id, u.tick);
        u.damaged = u.damageRatio >= .55;
        for (DsWeaponSlot s : DsLoadoutScan.of(level, id).slots) {
            if (s.ammunition <= 0) continue;
            if (s.airToAir() || !air && s.samLike()) {
                u.airAmmo += s.ammunition;
                u.airAction = s.closeAam() ? DsActionKind.AAM_CLOSE : DsActionKind.AAM_FAR;
            }
            DsActionKind kind = s.arm() ? DsActionKind.ARM_FIRE : s.agm() || s.surfaceStrike() ? DsActionKind.AGM_FIRE
                    : s.littleBomb() ? DsActionKind.BOMB_RELEASE
                    : s.rackKind == 4 || s.rackKind == 6 || s.rackKind == 30 ? DsActionKind.PGM_RELEASE
                    : s.torpedo() ? DsActionKind.TORPEDO_RELEASE : null;
            if (kind != null && (u.attack == null || u.attack == kind)) { u.attack = kind; u.attackAmmo += s.ammunition; }
        }
        units.put(id, u); return u;
    }

    /** Physical tactical radios or a fresh unobstructed visual hand signal. Team membership alone is insufficient. */
    public static boolean linked(ServerLevel level, DsJointUnit a, DsJointUnit b) {
        long now = level.getGameTime();
        if (a == null || b == null || !a.fresh(now) || !b.fresh(now)) return false;
        if (a.id == b.id) return true;
        if (!com.yourname.radaraddon.IffRegistry.isFriend(level, a.id, b.id)
                && !com.yourname.radaraddon.compat.taov.TaovAllyIff.isSameTeamOrAlly(level, a.id, b.id)) return false;
        if (a.own.distanceToSqr(b.own) <= 200 * 200
                && CiwsVsTargeting.clearLos(level, a.own, b.own, a.id, b.id)) return true;
        int iff = com.yourname.radaraddon.IffRegistry.get(level, a.id);
        if (iff == 0 || iff != com.yourname.radaraddon.IffRegistry.get(level, b.id)) return false;
        boolean ra = false, rb = false;
        for (RadioStationSnap radio : RadioNetIndex.sameIff(level, iff)) {
            // Only stations on the two hulls matter; skip the rest before touching block entities.
            if (radio.pos == null || radio.shipId != a.id && radio.shipId != b.id) continue;
            if (!level.hasChunkAt(radio.pos)) continue;
            // The index is only a hint; an unloaded or removed station cannot keep a link alive.
            // PL-014 D8 (user 11-05): a tactical radio or an airborne FCR station of this net, as for players.
            if (!com.yourname.radaraddon.radionet.RadioStationPublish.isLiveStation(level, radio.pos, iff)) continue;
            if (radio.shipId == a.id) ra = true;
            if (radio.shipId == b.id) rb = true;
            if (ra && rb) return true;
        }
        // Tactical RadioNet currently models dimension + IFF, not RadioCommsHub's player-to-console PTT range.
        return ra && rb;
    }

    public static RadioCallSnap update(ServerLevel level, DsJointUnit self) {
        if (self == null) return null;
        RadioNetSavedData data = RadioNetSavedData.get(level); long now = self.tick;
        Map<Long, DsJointUnit> units = WORLDS.get(level);
        RadioCallSnap found = null;
        for (RadioCallSnap call : data.calls) {
            RadioJointTask t = call.joint;
            if (t == null || t.terminal()) continue;
            if (t.member(self.id) != null) { found = call; break; }
            DsJointUnit lead = units.get(t.leader);
            if (!t.phase.equals("RETREAT") && linked(level, self, lead)
                    && t.members.size() < RadioJointTask.MAX_MEMBERS) { found = call; break; }
        }
        if (found == null && self.strikeReady() && usable(self.picture.ground, self.picture)) {
            long target = shipId(self.picture.ground.id);
            boolean duplicate = false;
            for (RadioCallSnap c : data.calls) if (c.joint != null && (!c.joint.terminal() || now - c.joint.phaseAt < 600)
                    && c.joint.target == target && (c.joint.team == self.team
                        || linked(level, self, units.get(c.joint.leader)))) duplicate = true;
            // Do not evict human calls or grow past the existing radio budget.
            if (!duplicate && target > 0 && data.calls.size() < RadioNetSavedData.MAX_CALLS && data.nextCallId < Integer.MAX_VALUE) {
                found = new RadioCallSnap(); found.id = data.nextCallId++; found.createdTick = now;
                found.iff = com.yourname.radaraddon.IffRegistry.get(level, self.id);
                found.fromCallsign = "AI-" + self.id; found.mission = RadioCallSnap.FIRE;
                found.joint = new RadioJointTask(); found.joint.team = self.team; found.joint.leader = self.id;
                found.joint.target = target; found.joint.started = now; found.joint.phaseAt = now;
                data.calls.add(found);
            }
        }
        if (found == null) return null;
        RadioJointTask task = found.joint;
        RadioJointMember member = task.member(self.id);
        if (member == null) {
            member = new RadioJointMember(); member.ship = self.id; member.homeX = self.own.x;
            member.homeY = self.own.y; member.homeZ = self.own.z;
            member.role = self.id == task.leader ? role(self) : self.heli ? "SCOUT"
                    : self.escortReady() ? "ESCORT" : role(self);
            task.members.add(member);
        }
        DsJointUnit leader = units.get(task.leader);
        if (member.status.equals("EXITED")) return null;
        if (!linked(level, self, leader)) { member.status = "WAIT"; member.reason = "COMMUNICATION_LOST"; }
        else {
            if (self.picture.rwrKind > 0 && self.picture.rwrLocalized
                    && (task.emitter == 0 || self.picture.rwrEmitterShip == task.emitter || self.id == task.leader)) {
                task.emissionSeenAt = now; task.emissionReportedAt = now; task.emissionObserver = self.id;
                task.emitter = self.picture.rwrEmitterShip; task.emission = "RADIATING_OBSERVED";
            } else if (task.emissionObserver == self.id && self.picture.rwrKind == 0
                    && task.emissionSeenAt >= 0 && now - task.emissionSeenAt > 40) {
                task.emission = "QUIET_UNCONFIRMED";
                task.emissionReportedAt = now;
            }
            member.heardAt = now;
            if (member.status.equals("OFFERED") || member.status.equals("REJOIN_REQUIRED") || member.status.equals("WAIT")) {
                member.status = "ACCEPTED"; member.acceptedAt = now;
            }
            if (member.role.equals("ESCORT")) {
                if (Double.isFinite(member.protectedDamage) && leader.damageRatio > member.protectedDamage
                        && self.own.distanceToSqr(leader.own) > 600 * 600) {
                    task.review(found.id, self.id, member.role, "ESCORT_TETHER_AND_PROTECTED_DAMAGE", now);
                }
                member.protectedDamage = leader.damageRatio;
            }
            if (self.damaged || !self.heli && !self.strikeReady() && !self.escortReady()) {
                member.status = "RETREAT"; member.reason = self.damaged ? "DAMAGE" : "NO_OBSERVED_AMMUNITION";
            }
        }
        if (task.lastPlan < 0 || now < task.lastPlan || now - task.lastPlan >= 20) {
            if (now - task.emissionReportedAt > 40) task.emission = "UNKNOWN";
            if (leader == null || !leader.fresh(now) || !leader.strikeReady()) {
                RadioJointMember oldLead = task.member(task.leader);
                boolean needsArm = oldLead != null && oldLead.role.equals("SEAD");
                for (RadioJointMember candidate : task.members) {
                    DsJointUnit replacement = units.get(candidate.ship);
                    if (replacement != null && replacement.fresh(now) && replacement.strikeReady()
                            && needsArm == (replacement.attack == DsActionKind.ARM_FIRE)
                            && usable(replacement.picture.ground, replacement.picture, now)
                            && shipId(replacement.picture.ground.id) == task.target
                            && candidate.status.equals("ACCEPTED") && linked(level, self, replacement)) {
                        task.leader = replacement.id; candidate.role = role(replacement); leader = replacement;
                        task.replans++; task.transition("REPLAN", "STRIKE_REPLACED", now); break;
                    }
                }
            }
            boolean escort = false;
            for (RadioJointMember m : task.members) {
                DsJointUnit unit = units.get(m.ship);
                if (m.role.equals("ESCORT") && m.status.equals("ACCEPTED") && linked(level, leader, unit)
                        && unit.own.distanceToSqr(leader.own) <= 600 * 600) escort = true;
                if (unit == null || !unit.fresh(now)) { m.status = "WAIT"; m.reason = "HEARTBEAT_EXPIRED"; }
            }
            boolean ready = leader != null && linked(level, self, leader);
            boolean radiationClear = !ready || leader.picture.rwrLevel < 2;
            task.advance(now, ready, ready && leader.strikeReady(), escort,
                    ready && (leader.picture.inbound || usable(leader.picture.air, leader.picture, now)),
                    ready && radiationClear && usable(leader.picture.ground, leader.picture, now) && shipId(leader.picture.ground.id) == task.target);
            task.review(found.id, 0, "TEAM", task.reason, now);
        }
        found.status = RadioCallSnap.READBACK; found.phase = RadioCallSnap.READBACK;
        found.mto = switch (task.phase) {
            case "ASSIGN" -> "正在分配联合任务";
            case "ASSEMBLE" -> "等待护航、支援和有效观测";
            case "EXECUTE" -> "正在协同行动";
            case "REPLAN" -> "正在补位和重新分配";
            case "RETREAT" -> "联合单位正在撤离";
            case "END" -> "联合任务已结束";
            default -> "正在准备联合任务";
        };
        if (found.mto.length() > 48) found.mto = found.mto.substring(0, 48);
        data.setDirty(); return found;
    }

    private static String role(DsJointUnit u) {
        return u.attack == DsActionKind.ARM_FIRE ? "SEAD" : !u.air ? "SUPPORT" : u.heli ? "SCOUT" : "STRIKE";
    }
    private static boolean usable(DsTargetRef r, DsSituationSnapshot p) { return usable(r, p, p.gameTime); }
    private static boolean usable(DsTargetRef r, DsSituationSnapshot p, long now) { return r != null && r.usable(p.dimension, now); }
    private static long shipId(String id) {
        try { return Long.parseLong(id.startsWith("g") ? id.substring(1) : id); }
        catch (RuntimeException bad) { return 0; }
    }

    /** Never supplies another unit's live enemy coordinates: fire proposals require this actor's own held contact. */
    public static List<DsActionProposal> propose(ServerLevel level, DsJointUnit self, RadioCallSnap call) {
        if (self == null || call == null || call.joint == null || call.joint.terminal()) return List.of();
        RadioJointTask t = call.joint; RadioJointMember m = t.member(self.id);
        if (m == null) return List.of();
        List<DsActionProposal> p = new ArrayList<>();
        if (self.picture.inbound) {
            p.add(action(call, "defend", DsActionKind.GRAPH_DEFEND, "", "LOCOMOTION", 100));
            p.add(action(call, "decoy", DsActionKind.COUNTERMEASURE, "", "COUNTERMEASURE", 100));
            if (!self.air && self.airAmmo > 0 && usable(self.picture.air, self.picture))
                p.add(action(call, "defensive-air", self.airAction, self.picture.air.id, "AAM", 100));
            return p;
        }
        if (m.status.equals("RETREAT") || t.phase.equals("RETREAT")) {
            p.add(action(call, "home", DsActionKind.GRAPH_FACE, "joint", "LOCOMOTION", 70)); return p;
        }
        DsJointUnit lead = WORLDS.get(level).get(t.leader);
        if (!linked(level, self, lead)) {
            // Bounded last command; no access to the leader's new position while disconnected.
            if (self.tick - m.heardAt > 100) { m.status = "RETREAT"; m.reason = "LINK_TIMEOUT"; }
            p.add(action(call, "hold", DsActionKind.GRAPH_WAIT, "", "LOCOMOTION", 60)); return p;
        }
        if (m.role.equals("SEAD") && self.attackAmmo > 0 && self.picture.rwrLocalized
                && self.picture.rwrEmitterShip > 0 && self.picture.rwrKind > 0
                && claim(level, t, self.id, self.picture.rwrEmitterShip)) {
            String emitter = Long.toString(self.picture.rwrEmitterShip);
            p.add(action(call, "sead-face", DsActionKind.GRAPH_FACE, emitter, "LOCOMOTION", 60));
            p.add(action(call, "suppress", DsActionKind.ARM_FIRE, emitter, "JOINT_STRIKE", 60));
            return p;
        }
        if (m.role.equals("ESCORT")) {
            String enemy = usable(self.picture.air, self.picture) ? self.picture.air.id : "";
            boolean tethered = self.own.distanceToSqr(lead.own) <= 600 * 600;
            if (!enemy.isBlank() && tethered && self.picture.range <= 800
                    && claim(level, t, self.id, shipId(enemy))) {
                p.add(action(call, "intercept", DsActionKind.GRAPH_ENGAGE, enemy, "LOCOMOTION", 60));
                p.add(action(call, "air", self.airAmmo > 0 ? self.airAction : DsActionKind.NOSE_GUN_BURST,
                        enemy, self.airAmmo > 0 ? "AAM" : "NOSE_GUN", 60));
            } else p.add(action(call, "escort", DsActionKind.GRAPH_FACE, "joint", "LOCOMOTION", 60));
        } else if (t.phase.equals("EXECUTE") && self.strikeReady() && usable(self.picture.ground, self.picture)
                && shipId(self.picture.ground.id) == t.target && claim(level, t, self.id, t.target)) {
            String target = self.picture.ground.id;
            if (self.air) p.add(action(call, "approach", DsActionKind.GRAPH_FACE, target, "LOCOMOTION", 50));
            if ((self.attack != DsActionKind.BOMB_RELEASE && self.attack != DsActionKind.PGM_RELEASE)
                    || self.picture.bombRelease) p.add(action(call, "strike", self.attack, target, "JOINT_STRIKE", 50));
        } else if (self.strikeReady() && !usable(self.picture.ground, self.picture) && scoutFix(level, self, call) != null)
            p.add(action(call, "handoff", DsActionKind.GRAPH_FACE, "joint", "LOCOMOTION", 45));
        else p.add(action(call, "cover", self.heli ? DsActionKind.GRAPH_FACE : DsActionKind.GRAPH_WAIT,
                self.heli ? "joint" : "", "LOCOMOTION", 40));
        return p;
    }

    /** World-side maintenance still expires a task after its last actor stops ticking. */
    public static void maintain(ServerLevel level) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        long now = level.getGameTime(); if (now % 20 != 0) return;
        RadioNetSavedData data = RadioNetSavedData.get(level);
        Map<Long, DsJointUnit> units = WORLDS.get(level);
        boolean dirty = false;
        for (RadioCallSnap call : data.calls) {
            RadioJointTask t = call.joint; if (t == null || t.terminal()) continue;
            String oldPhase = t.phase;
            DsJointUnit lead = units == null ? null : units.get(t.leader);
            if (lead == null || !lead.fresh(now)) t.advance(now, false, false, false, false, false);
            if (now < t.started || now - t.started > 2400) t.transition("RETREAT", "TASK_TIMEOUT", now);
            if (t.phase.equals("RETREAT") && now - t.phaseAt >= 200) t.transition("END", t.reason, now);
            if (t.terminal()) for (RadioJointMember m : t.members) TacticalWing.release(level, m.ship);
            dirty |= !oldPhase.equals(t.phase);
        }
        if (dirty) data.setDirty();
    }

    public static void lost(com.yourname.radaraddon.combat.ShipLostEvent event) {
        Map<Long, DsJointUnit> units = WORLDS.get(event.level);
        if (units != null) units.remove(event.targetShipId);
        RadioNetSavedData data = RadioNetSavedData.get(event.level);
        for (RadioCallSnap call : data.calls) {
            RadioJointTask t = call.joint; if (t == null || t.terminal()) continue;
            RadioJointMember m = t.member(event.targetShipId);
            if (m != null) { m.status = "EXITED"; m.reason = event.reason.name(); TacticalWing.release(event.level, m.ship); }
            if (t.target == event.targetShipId) {
                // Judge-only outcome in persisted task state. It is never a sensor fix or an invented shot kill.
                t.outcome = event.reason == com.yourname.radaraddon.combat.ShipLostReason.SUNK ? "CONFIRMED_SUNK" : "REMOVED_UNKNOWN";
                if (event.reason == com.yourname.radaraddon.combat.ShipLostReason.DELETED_BY_SHIPYARD)
                    t.transition("RETREAT", "ADMIN_TARGET_REMOVED", event.gameTime);
            }
        }
        data.setDirty();
    }

    private static DsActionProposal action(RadioCallSnap c, String key, DsActionKind kind, String target, String resource, int priority) {
        return new DsActionProposal("joint:" + c.id + ":" + key, "$joint:" + key, kind, target,
                List.of(resource), priority, 0, true, 32);
    }
    private static boolean claim(ServerLevel level, RadioJointTask task, long actor, long target) {
        return com.yourname.radaraddon.ai.TacticalBrain.claim(TacticalWing.world(level), task.team,
                actor, target, false, level.getGameTime()) == target;
    }
    public static DsSituationSnapshot movementPicture(ServerLevel level, DsJointUnit self, RadioCallSnap call) {
        RadioJointMember m = call.joint.member(self.id); Vec3 aim = null;
        if (m.status.equals("RETREAT") || call.joint.phase.equals("RETREAT")) aim = new Vec3(m.homeX, m.homeY, m.homeZ);
        else {
            if (!m.role.equals("ESCORT") && !usable(self.picture.ground, self.picture)) aim = scoutFix(level, self, call);
            DsJointUnit leader = WORLDS.get(level).get(call.joint.leader);
            if (aim == null && linked(level, self, leader)) {
                // Four patrol legs around the transmitted protected-unit fix, not an enemy truth position.
                int leg = (int)(self.tick / 100 % 4);
                double x = self.heli ? (leg == 0 ? 100 : leg == 2 ? -100 : 0) : self.id % 2 == 0 ? 80 : -80;
                double z = self.heli ? (leg == 1 ? 100 : leg == 3 ? -100 : 0) : -80;
                aim = leader.own.add(x, self.heli ? 0 : 30, z);
            }
        }
        return aim == null ? self.picture : self.picture.withAim(aim.x, aim.y, aim.z);
    }
    private static Vec3 scoutFix(ServerLevel level, DsJointUnit self, RadioCallSnap call) {
        for (RadioJointMember m : call.joint.members) {
            if (!m.role.equals("SCOUT") || !m.status.equals("ACCEPTED")) continue;
            DsJointUnit scout = WORLDS.get(level).get(m.ship);
            if (!linked(level, self, scout) || !(scout.picture.ground != null && scout.picture.ground.usable(self.picture.dimension, level.getGameTime()))
                    || shipId(scout.picture.ground.id) != call.joint.target
                    || !Double.isFinite(scout.picture.aimX) || !Double.isFinite(scout.picture.aimY)
                    || !Double.isFinite(scout.picture.aimZ)) continue;
            return new Vec3(scout.picture.aimX, scout.picture.aimY, scout.picture.aimZ);
        }
        return null;
    }
    public static void receipt(ServerLevel level, DsJointUnit self, RadioCallSnap call, DsActionProposal p, DsExecutionReceipt r) {
        Map<Long, DsJointUnit> units = WORLDS.get(level);
        if (self == null || units == null || units.get(self.id) != self || self.tick != level.getGameTime()
                || call == null || call.joint == null || call.joint.terminal() || p == null || p.kind == null || r == null || r.kind == null
                || !Objects.equals(p.proposalId, r.proposalId) || p.proposalId == null
                || !p.proposalId.startsWith("joint:" + call.id + ":")
                || !RadioNetSavedData.get(level).calls.contains(call)) return;
        RadioJointMember m = call.joint.member(self.id);
        if (m == null || m.status.equals("EXITED")) return;
        if (m.receiptTick != self.tick) { m.receiptTick = self.tick; m.receiptIds.clear(); }
        if (m.receiptIds.size() >= 16 || !m.receiptIds.add(p.proposalId)) return;
        if (r.kind == DsReceiptKind.FIRED && !p.kind.name().startsWith("GRAPH_")
                && p.kind != DsActionKind.FLIGHT_MANEUVER && p.kind != DsActionKind.SALVO_WAIT && p.kind != DsActionKind.SALVO_OPEN)
            m.shots = (int)Math.min(1_000_000L, m.shots + (long)Math.max(0, r.consumed));
        if (r.kind == DsReceiptKind.FAILED || r.kind == DsReceiptKind.BLOCKED) {
            m.rejected++; m.reason = r.reason == null ? "UNKNOWN" : r.reason;
        }
        if (!m.reason.isBlank()) call.joint.review(call.id, self.id, m.role, m.reason, self.tick);
        // Decision audit owns shot-level records. This bounded row is responsibilities/team diagnosis, never a reward.
        DsLearnLease lease = DsLearnPilot.lease(level, self.id);
        if (lease == null) lease = DsLearnPilot.attach(level, self.id, self.tick);
        if (DsLearnTrace.wantsAudit(lease, self.tick)) {
            Map<String, String> facts = new LinkedHashMap<>(); facts.put("task", Integer.toString(call.id));
            facts.put("action", p.kind.name()); facts.put("selectionReason", "ASSIGNED_ROLE=" + m.role);
            facts.put("expected", m.role.equals("ESCORT") ? "PROTECT_STRIKE_WITHIN_TETHER" : "COMPLETE_ASSIGNED_ROLE");
            facts.put("exit", "THREAT_LOST_OR_600M_TETHER_OR_TIMEOUT"); facts.put("receipt", r.kind.name());
            facts.put("consumed", Integer.toString(r.consumed)); facts.put("reason", call.joint.reason);
            facts.put("communication", linked(level, self, WORLDS.get(level).get(call.joint.leader)) ? "LINKED" : "LOST");
            facts.put("termination", call.joint.phase); facts.put("policy", "RULE_BASELINE_PENDING_GAME_VALIDATION");
            DsLearnTrace.audit(lease, new DsDecisionEvidence(self.tick, p.proposalId, facts));
        }
        RadioNetSavedData.get(level).setDirty();
    }
}
