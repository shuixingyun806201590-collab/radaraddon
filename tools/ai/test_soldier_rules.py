#!/usr/bin/env python3
"""PL-016 S8 (SOLDIER-1) offline checks: compiles the pure soldier rules (campaign/soldier, the Minecraft-free classes), the order
class, the siege rules and city core they lean on, with tools/ai/soldier-tests, runs SoldierChecks, then re-runs it against
mutants (each must fail) and the source contract against the base without the soldier runtime (must fail). Standard library only.
Usage: python tools/ai/test_soldier_rules.py [--no-mutants]"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
PKG = "src/main/java/com/yourname/radaraddon/campaign"
PURE = ["SoldierOutfit","SoldierFlourish","SquadProfile","SquadStress","SquadMind","SquadMood","SoldierDistrict", "SoldierRelay", "SiegeStrength", "SquadTemplate", "MechanizedSquad", "SoldierGrenadeGate", "SoldierGrenadePose", "MotorSquad", "SoldierKind", "SoldierPose", "SoldierGun", "SoldierShot", "SoldierContact", "SoldierTargets", "SoldierSense", "SoldierBrain",
        "SoldierGround", "SoldierCover", "SoldierYield", "SoldierPathBudget", "SoldierSquads", "SoldierRoster",
        "SoldierReach", "SoldierObjective", "SoldierSquad", "SoldierStuck", "SoldierSearch", "SoldierPatrol", "SoldierDuel", "SoldierRocket",
        "SoldierShout", "SoldierThreats", "SoldierDuck", "SoldierRoof", "SoldierSide",
        "SoldierWhere", "SoldierWhereCache", "SoldierBlend", "SoldierCells", "FriendRules", "SoldierSmoke", "SoldierRetreat", "SoldierBurst", "SoldierClaims", "SoldierFirePos", "SoldierChase", "SoldierClaimView", "SoldierChaseTrack", "SoldierGait", "SoldierIk", "SoldierRig", "SoldierRigPlan", "SoldierRigState", "SoldierPeekView", "SoldierSlide"]

# (file under campaign/, old text, new text, section that must fail)
MUTANTS = [
    ("soldier/SoldierTargets.java", "if (c.type == SoldierContact.AIR) return false;", "", "targets"),
    ("soldier/SoldierGun.java", "rounds > 0 && shouldered();", "rounds > 0;", "brain"),
    ("soldier/SoldierSquads.java", "CAP = 24", "CAP = 25", "squads"),
    ("soldier/SoldierRoster.java", "int n = Math.min(SoldierSquads.size(count, players), SoldierSquads.room(alive));", "int n = SoldierSquads.size(count, players);", "queue"),
    ("soldier/SoldierBrain.java", "if (s.yieldTank) return YIELD;", "", "brain"),
    ("soldier/SoldierBrain.java", "lockT >= SoldierKind.VERBA_LOCK", "true", "brain"),
    ("soldier/SoldierBrain.java", "SoldierDuel.mayFire(s.stoppedTicks) && !s.friendlyInLine && ", "SoldierDuel.mayFire(s.stoppedTicks) && ", "brain"),
    ("soldier/SoldierShot.java", "bodyAt <= blockAt", "true", "shot"),
    ("soldier/SoldierRoster.java", "if (i != target && holder[i] == FOE && t && touch[target][i]) out.add(i);", "", "queue"),
    ("soldier/SoldierRoster.java", "if (t && holder[target] == FOE) { out.add(target); return out; }", "", "queue"),
    ("soldier/SoldierRoster.java", "if (Math.abs(top - level) > LEVEL_TRUST) return new int[]{top, top - 12};", "", "queue"),
    ("soldier/SoldierShot.java", "return walking ? s * 2 : s;", "return s;", "shot"),
    ("soldier/SoldierPathBudget.java", "if (used >= PER_TICK) return false;", "", "budget"),
    ("soldier/SoldierYield.java", "if (along < 0 || along > AHEAD) return false;", "", "yield"),
    ("soldier/SoldierCover.java", "if (sx != 0 && g.solid(x + sx, y + 1, z)) return true;", "if (sx != 0 && g.solid(x - sx, y + 1, z)) return true;", "cover"),
    ("soldier/SoldierPose.java", "if (pose == AIM) return new float[]{AIM, since < RAISE_END ? since : SHOULDERED};", "if (pose == AIM) return new float[]{AIM, since};", "pose"),
    ("soldier/SoldierKind.java", "DAMAGE = {3.0f, 2.5f, 9.0f, 0f, 0f}", "DAMAGE = {4.5f, 2.5f, 9.0f, 0f, 0f}", "gun"),
    ("soldier/SoldierContent.java", "CampaignCitySiege.infantry = new SoldierSource();", "", "contract"),
    ("soldier/SiegeInfantry.java", "if (!BY_TOWN.isEmpty()) clearAll();", "", "contract"),
    ("soldier/SoldierMob.java", "extends PathfinderMob", "extends net.minecraft.world.entity.monster.Pillager", "contract"),   # SOLDIER-4D2a: anchor moved (card 4.7)
    ("soldier/SiegeSoldier.java", "public boolean shouldBeSaved() {\n        return false;", "public boolean shouldBeSaved() {\n        return true;", "contract"),
    # SOLDIER-4A
    ("soldier/SoldierPose.java", "return pose >= HOLD && pose <= LAST ? pose : HOLD;", "return pose >= HOLD && pose <= RELOAD ? pose : HOLD;", "soldier4a"),
    ("soldier/SoldierBrain.java", "if (s.duck != SoldierThreats.NONE && !s.seen) return DUCK;", "if (s.duck != SoldierThreats.NONE && !s.target) return DUCK;", "soldier4a"),
    ("soldier/SoldierBrain.java", "mayFire(s.stoppedTicks) && !s.friendlyInLine && !s.throwing && gun.ready() && s.shotRay.getAsBoolean()", "mayFire(s.stoppedTicks) && !s.friendlyInLine && !s.throwing && gun.ready()", "soldier4a"),
    ("soldier/SoldierBrain.java", "supLeft > 0 && !s.friendlyInLine && !s.throwing && gun.ready() && s.shotRay.getAsBoolean()", "supLeft > 0 && !s.friendlyInLine && !s.throwing && gun.ready()", "soldier4a"),
    ("soldier/SoldierShout.java", "if (reply(line)) return true;", "", "soldier4a"),
    ("soldier/SoldierDuck.java", "until = Math.min(first + MAX, Math.max(until, now + BLAST_HOLD));", "until = now + BLAST_HOLD;", "soldier4a"),
    ("soldier/SoldierThreats.java", "return dx * dx + dy * dy + dz * dz <= BLAST_RANGE * BLAST_RANGE;", "return dx * dx + dz * dz <= BLAST_RANGE * BLAST_RANGE;", "soldier4a"),
    ("soldier/SoldierBrain.java", "return kind == SoldierKind.RIFLE && !s.target && s.overwatch && s.seenFresh", "return kind == SoldierKind.RIFLE && !s.target && s.overwatch", "soldier4a"),
    ("soldier/SoldierSquad.java", "return now <= boundingUntil && boundTeam >= 0 && team(member) != boundTeam;", "return now <= boundingUntil;", "soldier4a"),
    ("soldier/SoldierThreats.java", "!(duckKind == AIR && antiAir)", "true", "soldier4a"),
    ("soldier/SoldierShout.java", "return line == MOVING ? COVERING : NONE;", "return NONE;", "soldier4a"),
    # SOLDIER-4D1
    ("soldier/SoldierSide.java", "if (targetSide == FRIENDLY) return sourceSide == FRIENDLY;", "if (targetSide == FRIENDLY) return sourceSide == ENEMY || stamped;", "soldier4d1"),
    ("soldier/SoldierSide.java", "if (listenerSide == ENEMY) return sourceSide == ENEMY || stamped;", "if (listenerSide == ENEMY) return sourceSide == ENEMY;", "soldier4d1"),
    ("soldier/SoldierSide.java", "return side == ENEMY ? SOURCE - Math.max(0, town) : 0L;", "return SOURCE - Math.max(0, town);", "soldier4d1"),
    ("soldier/SiegeGroup.java", "return SiegeInfantry.searchOf(of(b).town());", "return SiegeInfantry.search(of(b).town());", "soldier4d1"),
    ("soldier/SiegeSoldier.java", "return SoldierSide.immune(SoldierSide.ENEMY, from, stamped);", "return stamped;", "soldier4d1"),
    ("soldier/SiegeSoldier.java", "return SoldierSide.stamp(SoldierSide.ENEMY, town);", "return 0L;", "soldier4d1"),
    ("soldier/SoldierThreatEvents.java", "SoldierSide.NONE, e.getPersistentData().contains(\"CampaignSource\"));", "SoldierSide.NONE, false);", "soldier4d1"),
    ("soldier/SiegeGroup.java", "if (along < 0.5 || along > len) continue;", "if (along < 0.5 || along > len) return false;", "soldier4d1"),
    # SOLDIER-FIX1
    ("soldier/SoldierWhere.java", "return inWorld(c) ? new double[]{c[0], c[1], c[2]} : null;", "return c == null ? null : new double[]{c[0], c[1], c[2]};", "soldierfix1"),
    ("soldier/SoldierWhereCache.java", "if (now != tick) { map.clear(); tick = now; }", "tick = now;", "soldierfix1"),
    ("soldier/SiegeGroup.java", "if (w != null) best = Math.min(best, Math.hypot(w.x - s.getX(), w.z - s.getZ()));", "best = Math.min(best, Math.hypot(p.getX() - s.getX(), p.getZ() - s.getZ()));", "soldierfix1"),
    ("soldier/SiegeInfantry.java", "if (player) at = SoldierPlayers.at((ServerLevel) s.level(), (ServerPlayer) killer);", "if (player) at = killer.position();", "soldierfix1"),
    ("soldier/SoldierHearing.java", "private static long lastTick = Long.MIN_VALUE / 2;", "private static long lastTick = Long.MIN_VALUE;", "soldierfix1"),
    ("soldier/SoldierWhere.java", "if (lx > 1e-9) t = Math.min(t, (maxX - px) / lx);", "", "soldierfix1"),
    # SOLDIER-4A-S
    ("soldier/SoldierBlend.java", "return u * u * (3 - 2 * u);", "return u;", "soldier4as"),
    ("soldier/SoldierBlend.java", "return from + wrap(to - from) * w;", "return from + (to - from) * w;", "soldier4as"),
    ("soldier/SoldierBlend.java", "if (step > cap) step = cap;", "", "soldier4as"),
    ("soldier/SoldierPose.java", "return moving && stopping && heldTicks < DWELL ? current : wanted;", "return wanted;", "soldier4as"),
    ("soldier/SoldierPose.java", "boolean moving = current == WALK || current == RUSH, stopping = wanted == HOLD || wanted == CROUCH;", "boolean moving = true, stopping = true;", "soldier4as"),
    ("soldier/SoldierBlend.java", "return (1 - u) * (1 - u);", "return 1;", "soldier4as"),
    ("soldier/SoldierBlend.java", "if (sinceShot < KICK_RISE) return startValue + (1 - startValue) * (sinceShot / KICK_RISE);", "if (sinceShot < KICK_RISE) return sinceShot / KICK_RISE;", "soldier4as"),
    ("soldier/SoldierBlend.java", "if (dt < 0 || dt > MAX_DT) return -1;", "if (dt > MAX_DT) return -1;", "soldier4as"),
    ("soldier/SoldierBlend.java", "if (Float.isNaN(lastAge)) return -1;", "", "soldier4as"),
    ("soldier/SoldierBrainGoal.java", "body.setSoldierPose(next);", "body.setSoldierPose(want);", "soldier4as"),
    # SOLDIER-4D2a
    ("soldier/SoldierSide.java", "        if (targetSide == FRIENDLY) return sourceSide == FRIENDLY;", "        if (targetSide == FRIENDLY) return sourceSide != ENEMY;", "soldier4d2a"),
    ("soldier/SoldierSide.java", "        if (targetIsPlayer) return shooterSide == ENEMY;", "        if (targetIsPlayer) return true;", "soldier4d2a"),
    ("soldier/SoldierSide.java", "        return hostile(shooterSide, targetSide);\n    }", "        return soldier(targetSide);\n    }", "soldier4d2a"),
    ("soldier/SoldierSide.java", "        if (!hittable(shooterSide, player, targetKind == T_SOLDIER ? targetSide : NONE)) return M_CANCEL;", "", "soldier4d2a"),
    ("soldier/SoldierTargets.java", "        return c.type == SoldierContact.PERSON || c.type == SoldierContact.SOLDIER;", "        return c.type == SoldierContact.PERSON;", "soldier4d2a"),
    ("soldier/SoldierTargets.java", "        return personBits != 0 ? personBits : npcBits != 0 ? npcBits : ship;", "        return personBits != 0 ? personBits : ship;", "soldier4d2a"),
    ("soldier/SoldierPathBudget.java", "        if (followUsed < FOLLOW_PER_TICK) { followUsed++; return true; }", "        if (used < FOLLOW_PER_TICK) { used++; return true; }", "soldier4d2a"),
    ("soldier/FriendlySoldier.java", "    public boolean removeWhenFarAway(double distance) {\n        return false;", "    public boolean removeWhenFarAway(double distance) {\n        return true;", "soldier4d2a"),
    ("soldier/SoldierBodies.java", "if (o.level() == l) pool.add(o);", "pool.add(o);", "soldier4d2a"),
    ("soldier/FriendRules.java", "        if (mg && !taken[0]) return 0;", "", "soldier4d2a"),
    ('soldier/SoldierSmoke.java', 'return transmission < BLOCK;', 'return transmission <= BLOCK;', "soldier4b1"),
    ('soldier/SoldierSmoke.java', 'if (!clear) return false;\n        return !blocks', 'return !blocks', "soldier4b1"),
    ('soldier/SoldierSmoke.java', 'return !blocks(transmission.getAsDouble());', 'return true;', "soldier4b1"),
    ('soldier/SoldierSmoke.java', ' && sinceLast >= SQUAD_GAP;', ';', "soldier4b1"),
    ('soldier/SoldierSmoke.java', 'if (py > dy && y <= dy) {', 'if (vy < 0 && y <= dy) {', "soldier4b1"),
    # (no mutant on land()'s early 'never got up there' return: equivalent - the 400-tick loop ends with null anyway)
    ('soldier/SoldierCover.java', ' || (ox * ux + oz * uz) < d * cosHalf - 1e-9) continue;', ') continue;', "soldier4b1"),
    ('soldier/SoldierCover.java', 'return c != null ? c : find(g, aheadX, y, aheadZ, tx, tz, false, 0, 0);', 'return c;', "soldier4b1"),
    ('soldier/SoldierRetreat.java', 'alive * 2 < size', 'alive * 2 <= size', "soldier4b1"),
    ('soldier/SoldierRetreat.java', 'if (tradeKnown) return', 'if (true) return', "soldier4b1"),
    ('soldier/SoldierSquad.java', 'return retreating(now) || holding(now) || retreatSince', 'return retreating(now) || retreatSince', "soldier4b1"),
    ('soldier/SoldierSquad.java', 'if (mg && !retreating) return false;', 'if (mg) return false;', "soldier4b1"),
    ('soldier/SoldierSquad.java', 'if (now - throwFrom > SoldierSmoke.THROW_TIMEOUT) { throwPending = false; return CANCEL; }\n        if (now >= throwFrom + SoldierSmoke.RELEASE) { throwPending = false; return RELEASE_NOW; }', 'if (now >= throwFrom + SoldierSmoke.RELEASE) { throwPending = false; return RELEASE_NOW; }\n        if (now - throwFrom > SoldierSmoke.THROW_TIMEOUT) { throwPending = false; return CANCEL; }', "soldier4b1"),
    ('soldier/SoldierSquad.java', '{ throwPending = false; return RELEASE_NOW; }', '{ throwPending = false; smokeAt = now; return RELEASE_NOW; }', "soldier4b1"),
    ('soldier/SoldierSquad.java', 'return pick == objective && lastPick > 0 && hasGoal && !forcePick;', 'return pick == objective && lastPick > 0 && hasGoal;', "soldier4b1"),
    ('soldier/SoldierSquad.java', 'if (!mg[i] && (best < 0', 'if ((best < 0', "soldier4b1"),
    ('soldier/SoldierBrain.java', 'boolean bounder = s.retreating || !launcher', 'boolean bounder = s.fallback || !launcher', "soldier4b1"),
    ('soldier/SoldierBrain.java', 'boolean bounder = s.retreating || !launcher', 'boolean bounder = !launcher', "soldier4b1"),
    ('soldier/SoldierBrain.java', '        if (s.fallback) {\n', '        if (false) {\n', "soldier4b1"),
    ('soldier/SoldierBrain.java', '!s.friendlyInLine && !s.throwing && gun.ready() && s.shotRay.getAsBoolean()) {\n                    suppress = !s.target;', '!s.friendlyInLine && gun.ready() && s.shotRay.getAsBoolean()) {\n                    suppress = !s.target;', "soldier4b1"),
    ('soldier/SoldierShout.java', ' || line == FALL_BACK;', ';', "soldier4b1"),
    ('soldier/SoldierShout.java', 'if (smoke && after == SoldierBrain.ADVANCE', 'if (false && after == SoldierBrain.ADVANCE', "soldier4b1"),
    ('soldier/SoldierSquad.java', 'return throwPending && now - throwFrom <= SoldierSmoke.THROW_TIMEOUT;', 'return throwPending;', "soldier4b1"),
    ('soldier/SoldierRetreat.java', '        if (retreating) return TACTIC_BACK;\n', '        if (false) return TACTIC_BACK;\n', "soldier4b1"),
    ('soldier/SoldierRetreat.java', 'return gunnerOrLauncher ? TACTIC_NONE : TACTIC_FORWARD;', 'return TACTIC_FORWARD;', "soldier4b1"),
    ('soldier/SoldierRetreat.java', '&& sinceTrade <= CONTACT_WINDOW;', ';', "soldier4b1"),
    ('soldier/SoldierSquad.java', ' || retreatSince != Long.MIN_VALUE / 2 && holdUntil == Long.MIN_VALUE / 2;', ';', "soldier4b1"),
    # SOLDIER-4B3
    ('soldier/SoldierBurst.java', 'public static final int GAP = 11,', 'public static final int GAP = 10,', "soldier4b3"),
    ('soldier/SoldierBurst.java', 'if (burstOver && !projectile) return true;', 'if (burstOver) return true;', "soldier4b3"),
    ('soldier/SoldierBurst.java', '        if (at != null && now - at < GAP) return false;\n', '', "soldier4b3"),
    ('soldier/SoldierBurst.java', '        dealt.values().removeIf(t -> now - t >= GAP);\n        dealt.put(target, now);', '        dealt.clear();\n        dealt.put(target, now);', "soldier4b3"),
    ('soldier/SoldierBurst.java', ' || now - first >= HOLD_MAX;', ';', "soldier4b3"),
    ('soldier/SoldierBurst.java', 'if (pending() && targetId != target) return true;', '', "soldier4b3"),
    ('soldier/SoldierBurst.java', 'return pending() && now - last > STALE;', 'return pending() && now - last >= STALE;', "soldier4b3"),
    ('soldier/SoldierFirePos.java', 'if (wallX) { cands[n++] = new int[]{x, z + 1}; cands[n++] = new int[]{x, z - 1}; }', 'if (wallX) { cands[n++] = new int[]{x + 1, z}; cands[n++] = new int[]{x - 1, z}; }', "soldier4b3"),
    ('soldier/SoldierFirePos.java', 'if (!SoldierCover.covered(g, cx, cy, cz, tx, tz) && clearLine(', 'if (clearLine(', "soldier4b3"),
    ('soldier/SoldierFirePos.java', '&& clearLine(g, cx + .5, cy + 1.5, cz + .5, tx, tz, LINE)) {', ') {', "soldier4b3"),
    ('soldier/SoldierFirePos.java', 'for (double s = 0.5; s <= len', 'for (double s = 1.0; s <= len', "soldier4b3"),
    ('soldier/SoldierFirePos.java', 'if (!g.loaded(cx, cz) || g.solid(cx, y, cz)) return false;', 'if (g.solid(cx, y, cz)) return false;', "soldier4b3"),
    ('soldier/SoldierFirePos.java', 'FAN_CELLS = 80, NEAR_CELLS = 170;', 'FAN_CELLS = 80, NEAR_CELLS = 400;', "soldier4b3"),
    ('soldier/SoldierBurst.java', 'public static final int GAP = 11,', 'public static final int GAP = 4,', "soldier4b3"),
    ('soldier/SoldierBurst.java', 'total += dmg;', 'total = dmg;', "soldier4b3"),
    ('soldier/SoldierFirePos.java', '                if (claims != null && !claims.free(cx + .5, cz + .5, member, now)) continue;\n                int[] c = at(g, cx, y, cz, tx, tz);\n                if (c == null) continue;\n                double score', '                int[] c = at(g, cx, y, cz, tx, tz);\n                if (c == null) continue;\n                double score', "soldier4b3"),
    ('soldier/SoldierClaims.java', 'if (e.getKey() == member) continue;', '', "soldier4b3"),
    ('soldier/SoldierClaims.java', 'else if (c[3] > 0 && d > LEAVE)', 'else if (d > LEAVE)', "soldier4b3"),
    ('soldier/SoldierClaims.java', 'if (d <= ARRIVE) { c[3] = 1; c[2] = now; }', 'if (d <= ARRIVE) { c[3] = 1; }', "soldier4b3"),
    ('soldier/SoldierChase.java', 'return seenSoldier ? firePos : lastSeen;', 'return seenSoldier && firePos != null ? firePos : lastSeen;', "soldier4b3"),
    ('soldier/SoldierChase.java', 'return seenSoldier && hasLastSeen;', 'return hasLastSeen;', "soldier4b3"),
    ('soldier/SoldierDuel.java', 'return lostTicks < 200 && distToLastSeen <= 8', 'return lostTicks <= 200 && distToLastSeen <= 8', "soldier4b3"),
    ('soldier/SoldierBrain.java', 'kind != SoldierKind.LMG && !s.weak;', 'kind != SoldierKind.LMG;', "soldier4b3"),
    ('soldier/SoldierBrain.java', 'if (s.firePosNear && !s.inCover && !anti', 'if (s.firePosNear && !anti', "soldier4b3"),
    ('soldier/SoldierBrain.java', '            if (s.firePosNear && !s.inCover', '            if (false && s.firePosNear && !s.inCover', "soldier4b3"),
    ('soldier/SoldierBrain.java', 'peekT >= Math.max(SoldierDuel.SHOULDER_LOOK, s.peekLook)', 'peekT >= SoldierDuel.SHOULDER_LOOK', "soldier4b3"),
    ('soldier/SoldierBrain.java', '(s.searchPoint || s.lastKnown) && s.inCover', 's.searchPoint && s.inCover', "soldier4b3"),
    ('soldier/SoldierBrain.java', '        if (s.searchPoint && !s.atSearch && huntT < HUNT_MAX) return HUNT;\n        if (s.goal && !s.atGoal) return MOVE;\n        // SOLDIER-4B3: a watch from cover - a shoulder look out to the lean-out cell now and then (after move, before patrol)\n        if (s.watchPeek && !launcher && state == HOLD && peekRest == 0) { peekType = SoldierDuel.SHOULDER; watchCycle = true; return PEEK; }\n', '        if (s.watchPeek && !launcher && state == HOLD && peekRest == 0) { peekType = SoldierDuel.SHOULDER; watchCycle = true; return PEEK; }\n        if (s.searchPoint && !s.atSearch && huntT < HUNT_MAX) return HUNT;\n        if (s.goal && !s.atGoal) return MOVE;\n', "soldier4b3"),
    ('soldier/SoldierBurst.java', '        if (burstOver && !projectile) return true;\n', '', "soldier4b3"),
    ('soldier/SoldierClaims.java', '            if (Math.hypot(c[0] - x, c[1] - z) < SPACING) return false;\n', '', "soldier4b3"),
    ('soldier/SoldierBrain.java', 'if (state == HOLD && !(from == RETURN && watchCycle))', 'if (state == HOLD)', "soldier4b3"),
    ('soldier/SoldierChaseTrack.java', 'return sinceSeen >= SoldierDuel.PEEK_WINDOW || idle', 'return sinceSeen >= SoldierDuel.PEEK_WINDOW || true', "soldier4b3"),
    ('soldier/SoldierChaseTrack.java', '        if (seenSoldier && hasLastSeen) { pending = true; hunt = null; }', '        if (hasLastSeen) { pending = true; hunt = null; }', "soldier4b3"),
    ('soldier/SoldierChaseTrack.java', '        if (!hadAim) return;\n', '', "soldier4b3"),
    ('soldier/SoldierClaims.java', 'if (c == null || c[0] != x || c[1] != z) take(x, z, member, now);', 'take(x, z, member, now);', "soldier4b3"),
    ('soldier/SoldierBrain.java', 's.goal && !s.noPatrol) return PATROL;', 's.goal) return PATROL;', "soldier4b3"),
    ('soldier/SoldierBrain.java', 'pose = s.crouchWait ? SoldierPose.CROUCH : SoldierPose.HOLD;', 'pose = SoldierPose.HOLD;', "soldier4b3"),
    ('soldier/SoldierBrain.java', 'lost < SoldierDuel.PEEK_WINDOW && state != PEEK) { peekType = s.peek; return PEEK; }', 'lost < SoldierDuel.PEEK_WINDOW) { peekType = s.peek; return PEEK; }', "soldier4b3"),
    ('soldier/SoldierGait.java', 'double theta = Math.toDegrees(Math.atan2(Math.abs(s), Math.abs(f)));', 'double theta = Math.toDegrees(Math.atan2(Math.abs(s), f));', "anim"),
    ('soldier/SoldierGait.java', 'if (current == STRAFE && theta < STRAFE_OUT) return FORWARD;', 'if (current == STRAFE && theta < STRAFE_IN) return FORWARD;', "anim"),
    ('soldier/SoldierGait.java', 'double d = kind == FORWARD ? f : Math.abs(s);', 'double d = kind == FORWARD ? Math.abs(f) : Math.abs(s);', "anim"),
    ('soldier/SoldierGait.java', 'if (Math.abs(f) + Math.abs(s) < STILL || !(stride > 0)) return phase;', 'if (!(stride > 0)) return phase + 0.01;', "anim"),
    ('soldier/SoldierIk.java', 'return new double[]{Math.toDegrees(phi + alpha), -Math.toDegrees(Math.PI - inner)};', 'return new double[]{Math.toDegrees(phi - alpha), Math.toDegrees(Math.PI - inner)};', "anim"),
    ('soldier/SoldierRig.java', 'float[] src = isUpper[n] ? upper : lower;', 'float[] src = upper;', "anim"),
    ('soldier/SoldierRig.java', 'return Math.max(-TWIST_MAX, Math.min(TWIST_MAX, d));', 'return d;', "anim"),
    ('soldier/SoldierRig.java', 'if (torso >= 0) out[torso * STRIDE + 3] += kick * KICK_TORSO;', '', "anim"),
    ('soldier/SoldierRigPlan.java', 'return moving ? step : before == SoldierPose.CROUCH ? CROUCH : STAND;', 'return moving ? WALK_LOW : STAND;', "anim"),
    ('soldier/SoldierRig.java', 'out[o + k] = k >= 3 && k < 6 ? f + SoldierBlend.wrap(c - f) * w : f + (c - f) * w;', 'out[o + k] = f + (c - f) * w;', "anim"),
    ('soldier/SoldierRig.java', '            if (isUpper[n] != upper) continue;\n            int o = n * STRIDE;\n            for (int k = 0; k < STRIDE; k++) {', '            int o = n * STRIDE;\n            for (int k = 0; k < STRIDE; k++) {', "anim"),
    # SOLDIER-ANIM-P (client)
    ('soldier/SoldierRig.java', 'case OUT_QUAD: { float x = clamp01(t); return 1 - (1 - x) * (1 - x); }', 'case OUT_QUAD: { float x = clamp01(t); return x; }', "animp"),
    ('soldier/SoldierRig.java', 'public static final float MOUNT_PEAK = 1.08f,', 'public static final float MOUNT_PEAK = 1.0f,', "animp"),
    ('soldier/SoldierRig.java', 'if (from == null || w == 1) { out[o + k] = c; continue; }', 'if (from == null || w >= 1) { out[o + k] = c; continue; }', "animp"),
    ('soldier/SoldierPeekView.java', 'count = s == side && count > 0 ? count + 1 : 1;', 'count = count + 1;', "animp"),
    ('soldier/SoldierPeekView.java', 'if (pose == SoldierPose.AIM && !peek && dir != 0 && (fresh || sustained)) {', 'if (pose == SoldierPose.AIM && !peek) {', "animp"),
    ('soldier/SoldierGait.java', 'double o = kind == FORWARD ? (f >= 0 ? phi : wrap(phi - 180)) : (s >= 0 ? phi - 90 : phi + 90);', 'double o = 0;', "animp"),
    ('soldier/SoldierGait.java', 'return (float) Math.max(-LEG_MAX, Math.min(LEG_MAX, wrap(o)));', 'return (float) wrap(o);', "animp"),
    ('soldier/SoldierRig.java', 'double a = Math.toRadians(turn) * .5,', 'double a = 0,', "animp"),
    ('soldier/SoldierRigPlan.java', 'return sameSideCount % 2 == 0 ? CROUCH : STAND;', 'return STAND;', "animp"),
    ('soldier/SoldierRig.java', '        if (torso >= 0) out[torso * STRIDE + 2] += kick * KICK_BACK;', '', "anim"),
    ('soldier/SoldierPeekView.java', 'boolean fresh = age - aimAge <= WINDOW, sustained = dir != 0 && age - stepAge >= SUSTAIN;', 'boolean fresh = true, sustained = true;', "animp"),
    ('soldier/SoldierRigPlan.java', 'case SoldierPose.CROUCH: return moving ? step : CROUCH;', 'case SoldierPose.CROUCH: return moving ? WALK_LOW : CROUCH;', "animp"),
    # SOLDIER-ANIM2 (card 4.2)
    ('soldier/SoldierRigPlan.java', 'if (clip == RELOAD || clip == HIGH_READY) return !SoldierKind.launcher(SoldierKind.clamp(kind));', 'if (clip == HIGH_READY) return !SoldierKind.launcher(SoldierKind.clamp(kind));', "anim2"),
    ('soldier/SoldierRigPlan.java', 'if (clip == RELOAD || clip == HIGH_READY) return !SoldierKind.launcher(SoldierKind.clamp(kind));', 'if (clip == RELOAD) return !SoldierKind.launcher(SoldierKind.clamp(kind));', "anim2"),
    ('soldier/SoldierRigPlan.java', 'return pose >= SoldierPose.HOLD && pose <= SoldierPose.LAST;', 'return pose >= SoldierPose.HOLD && pose <= SoldierPose.LAST && pose != SoldierPose.THROW;', "anim2"),
    ('soldier/SoldierRig.java', 'boolean on = SoldierPose.flat(pose);', 'boolean on = false;', "anim2"),
    ('soldier/SoldierRigPlan.java', 'if (pose == SoldierPose.SIGNAL) { clip = SIGNAL; tick = Math.max(0, Math.min(SoldierPose.SIGNAL_LEN, since)); }', 'if (pose == SoldierPose.SIGNAL) { clip = SIGNAL; tick = Math.max(0, Math.min(SoldierPose.SIGNAL_LEN, age)); }', "anim2"),
    ('soldier/SoldierRigPlan.java', 'if (pose == SoldierPose.SIGNAL) { clip = SIGNAL; tick = Math.max(0, Math.min(SoldierPose.SIGNAL_LEN, since)); }', 'if (pose == SoldierPose.SIGNAL && (int) f0 != SoldierPose.AIM) { clip = SIGNAL; tick = Math.max(0, Math.min(SoldierPose.SIGNAL_LEN, since)); }', "anim2"),
    ('soldier/SoldierRigPlan.java', 'return upper == AIM || upper == RELOAD || upper == SIGNAL || upper == THROW;', 'return upper == AIM || upper == RELOAD || upper == THROW;', "anim2"),
    ('soldier/SoldierRigPlan.java', 'if (armed(pose) && (interject(before) || armed(before))) return carried;', 'if (armed(pose) && interject(before)) return carried;', "anim2"),
    ('soldier/SoldierRigPlan.java', 'if (interject(pose) && (interject(before) || armed(before))) return carried;', '', "anim2"),
    ('soldier/SoldierRig.java', 'return new float[]{twist * up, lean * up, flat > 0 || dead ? 0f : kick};', 'return new float[]{twist * up, lean * up, dead ? 0f : kick};', "anim2"),
    ('soldier/SoldierRig.java', 'return new float[]{twist * up, lean * up, flat > 0 || dead ? 0f : kick};', 'return new float[]{twist, lean * up, flat > 0 || dead ? 0f : kick};', "anim2"),
    ('soldier/SoldierRig.java', 'return Math.max(BLEND_MIN, Math.min(BLEND_MAX, (int) Math.ceil(1.5 * d / 30.0 - 1e-9)));', 'return BLEND_MIN;', "anim2"),
    ('soldier/SoldierRigPlan.java', 'return lowerClip == CROUCH ? SoldierPose.CROUCH : SoldierPose.HOLD;', 'return SoldierPose.CROUCH;', "anim2"),
    ('soldier/SoldierGait.java', 'if (!steps || !loops) return pelvisYaw;', 'if (!steps || !loops) return currentWorld;', "anim2"),
    ('soldier/SoldierGait.java', 'if (flat > 0) return pelvisYaw;', '', "anim2"),
    ('soldier/SoldierGait.java', 'double m = pelvisYaw + Math.toDegrees(Math.atan2(s, f));', 'double m = currentWorld + Math.toDegrees(Math.atan2(s, f));', "anim2"),
    ('soldier/SoldierGait.java', 'if (kind != FORWARD) return pelvisYaw + legOffset(kind, f, s);', 'if (kind != FORWARD) return currentWorld + legOffset(kind, f, s);', "anim2"),
    ('soldier/SoldierGait.java', 'return (float) Math.max(-LEG_MAX, Math.min(LEG_MAX, SoldierBlend.wrap(legWorld - pelvisYaw)));', 'return (float) wrap(legWorld - pelvisYaw);', "anim2"),
    ('soldier/SoldierRigPlan.java', 'if (!loops(prevLower)) return 0;', '', "anim2"),
    ('soldier/SoldierRigPlan.java', 'double shift = sideA != sideB ? SWITCH_SIDE : sideA ? SWITCH_REVERSE : SWITCH_FORWARD;', 'double shift = 0;', "anim2"),
    ('soldier/SoldierRigPlan.java', 'return !first && !blending && loops(fromLower) ? fromLower : -1;', 'return !first && loops(fromLower) ? fromLower : -1;', "anim2"),
    ('soldier/SoldierRigPlan.java', 'return !first && !blending && loops(fromLower) ? fromLower : -1;', 'return -1;', "anim2"),
    ('soldier/SoldierRig.java', 'blend(fromPrev, curPrev, w, isUpper, upper, outPrev);', 'blend(null, curPrev, w, isUpper, upper, outPrev);', "anim2"),
    ('soldier/SoldierRigPlan.java', 'return lower == STRAFE_L || lower == STRAFE_R ? SoldierGait.STRAFE : SoldierGait.FORWARD;', 'return SoldierGait.STRAFE;', "anim2"),
    ('soldier/SoldierRig.java', 'if (act > allowed + 1e-4) {', 'if (false) {', "anim2"),
    ('soldier/SoldierRig.java', 'if (!ok) System.arraycopy(last, o, out, o, STRIDE);', '', "anim2"),
    ('soldier/SoldierRig.java', 'double[] e = eulerNear(slerp(qa, qb, f), rests, q, want);', 'double[] e = {last[o + 3] + SoldierBlend.wrap(want[3] - last[o + 3]) * (float) f, last[o + 4] + SoldierBlend.wrap(want[4] - last[o + 4]) * (float) f, last[o + 5] + SoldierBlend.wrap(want[5] - last[o + 5]) * (float) f};', "anim2"),
    ('soldier/SoldierRig.java', 'float step = Math.max(-SoldierBlend.YAW_MAX * dt, Math.min(SoldierBlend.YAW_MAX * dt, SoldierBlend.wrap(target - current)));', 'float step = target - current;', "anim2"),
    ('soldier/SoldierRig.java', 'double allowed = nodeAngle(refPrev, refNow, n, rests) + maxAdd * Math.max(0f, dt);', 'double allowed = maxAdd * Math.max(0f, dt);', "anim2"),
    ('soldier/SoldierRig.java', 'double allowed = nodeAngle(refPrev, refNow, n, rests) + maxAdd * Math.max(0f, dt);', 'double allowed = nodeAngle(refPrev, refNow, n, rests) + maxAdd;', "anim2"),
    ('soldier/SoldierRigPlan.java', 'if (prevLower == lower) return phase;', '', "anim2"),
    ('soldier/SoldierRigPlan.java', 'return liveFrom >= 0 && liveFrom == lower ? livePhase : phase;', 'return phase;', "anim2"),
    ('soldier/SoldierGait.java', 'return (float) wrap(Math.abs(wrap(m - currentWorld)) <= Math.abs(wrap(back - currentWorld)) ? m : back);', 'return pelvisYaw + legOffset(kind, f, s);', "anim2"),
    ('soldier/SoldierRigPlan.java', 'return loops(drawn) && !loops(want) && wantedFor < STATIC_HOLD ? drawn : want;', 'return want;', "anim2"),
    ('soldier/SoldierRig.java', 'return Float.isNaN(drawnAge) || Math.abs(drawnAge - (age - dt)) > 0.02f && Math.abs(drawnAge - age) > 0.02f;', 'return Float.isNaN(drawnAge);', "anim2"),
    ('soldier/client/SoldierRigRenderer.java', 'int peekPose = want == SoldierPose.SIGNAL ? SoldierPose.AIM : want;', 'int peekPose = want;', "anim2"),
    ('soldier/client/SoldierRigRenderer.java', 'if (pv.peek && peekPose == SoldierPose.AIM && !stepping) r.carried = SoldierRigPlan.stanceOf(lowerClip);', '', "anim2"),
    ('soldier/client/SoldierRigRenderer.java', 'SoldierGait.advance(r.phase, legKind,', 'SoldierGait.advance(r.phase, r.gaitKind,', "anim2"),
    ('soldier/client/SoldierRigRenderer.java', 'r.lowerFromClip = SoldierRigPlan.liveSource(first, r.lowerFrom != null, r.lowerClip);', 'r.lowerFromClip = -1;', "anim2"),
    ('soldier/client/SoldierRigRenderer.java', 'boolean first = dt < 0 || s.rig != null && SoldierRig.resumed(s.rig.drawnAge, age, dt);', 'boolean first = dt < 0;', "anim2"),
    ('soldier/SoldierRigPlan.java', 'if (clipFor(kind, clip) == LOW_READY && clip != LOW_READY) tick = SoldierPose.mod(age, SoldierPose.HOLD_LOOP);', '', "anim2"),
    # SOLDIER-ANIM-P
    ('soldier/SoldierBrain.java', '        if (cycle && s.target) {', '        if (false && cycle && s.target) {', "peek"),
    ('soldier/SoldierBrain.java', '            gun.raised = Math.max(gun.raised, SoldierKind.RAISE - SoldierDuel.MOUNT);\n            if (!watchCycle) cycle = true;', '            if (!watchCycle) cycle = true;', "peek"),
    ('soldier/SoldierBrain.java', '            if (state == RETURN) return s.atOrigin || returnT >= COVER_RUN ? WAIT : RETURN;\n            if (state == RELOAD)', '            if (state == RETURN) return s.atOrigin || returnT >= COVER_RUN ? ANGLE : RETURN;\n            if (state == RELOAD)', "peek"),
    ('soldier/SoldierBrain.java', '        if (tempo && state == PEEK && s.target && !had) react = SoldierDuel.REACT_PREAIM;\n', '', "peek"),
    ('soldier/SoldierBrain.java', '                    if (peekShots == 0) gun.burstLeft = peekBurst;\n', '', "peek"),
    ('soldier/SoldierBrain.java', '            gun.cooldown = Math.min(gun.cooldown, SoldierKind.INTERVAL[kind]);\n', '', "peek"),
    ('soldier/SoldierDuel.java', 'if (leftOk && rightOk) return lastSide == -1 ? 1 : -1;', 'if (leftOk && rightOk) return -1;', "peek"),
    ('soldier/SoldierBrain.java', '            if (state == PEEK) return RETURN;\n            if (state == RETURN) return s.atOrigin', '            if (state == PEEK) return PEEK;\n            if (state == RETURN) return s.atOrigin', "peek"),
    ('soldier/SoldierBrain.java', '            if (state == WAIT) { cycle = false; gun.raised', '            if (state == WAIT) return WAIT;\n            if (state == WAIT) { cycle = false; gun.raised', "peek"),
    ('soldier/SoldierBrain.java', '            if (state == PEEK && cycleHit) return RETURN;', '            if (cycleHit) return state == WAIT ? WAIT : RETURN;', "peek"),
    ('soldier/SoldierBrain.java', 'if (s.newHit || waitT >= SoldierDuel.WAIT_MAX) cycle = false;', 'if (waitT >= SoldierDuel.WAIT_MAX) cycle = false;', "peek"),
    ('soldier/SoldierBrain.java', 'peekSeen && peekLostT >= SoldierDuel.PEEK_LOST', 'lost >= SoldierDuel.PEEK_LOST', "peek"),
    ('soldier/SoldierBrain.java', '            if (state == PEEK && cycleHit) return RETURN;', '            if (state == PEEK && (cycleHit || s.hurt)) return RETURN;', "peek"),
    ('soldier/SoldierBrainGoal.java', '        if (brain.tempo) { nextPeek(l, now, squad, trade, holding, watchAt); return; }\n', '', "peek"),
    ('soldier/SoldierSlide.java', 'double s = Math.min(speed, d);', 'double s = speed;', "peek"),
    ('soldier/SoldierDuel.java', '            if (side != 0) return new int[]{WIDE, side};\n            type = SHOULDER;', '            return new int[]{WIDE, side == 0 ? 1 : side};', "peek"),
    ('soldier/SoldierBrain.java', 'if (s.newHit || waitT >= SoldierDuel.WAIT_MAX) cycle = false;', 'if (s.newHit) cycle = false;', "peek"),
    ('soldier/SoldierBrain.java', 'pose == SoldierPose.AIM && state != PEEK && state != RETURN ?', 'pose == SoldierPose.AIM ?', "peek"),
    ('soldier/SoldierBrain.java', 'if (state == PEEK || state == RETURN && !s.atOrigin && returnT < COVER_RUN) return RETURN;', 'if (state == PEEK || state == RETURN && returnT < COVER_RUN) return RETURN;', "peek"),
    ('soldier/SoldierBrain.java', 'if (state == PEEK || state == RETURN && !s.atOrigin && returnT < COVER_RUN) return RETURN;', 'if (state == PEEK || state == RETURN && !s.atOrigin) return RETURN;', "peek"),
    ('soldier/SoldierBrain.java', '        if (cycle && (s.fallback || s.retreating)) {', '        if (false) {', "peek"),
    ('soldier/SoldierBrain.java', '                else if (s.peekBlocked && lost < SoldierDuel.PEEK_WINDOW) return WAIT;', '', "peek"),
    ('soldier/SoldierBrain.java', '            if (dryPeeks >= 3) { cycle = false; dryPeeks = 0; }', '', "peek"),
    ('soldier/SoldierMoveControl.java', '        if (Math.hypot(mob.getX() - x, mob.getZ() - z) <= SoldierSlide.ARRIVE) { if (sliding) stopSlide(); return; }\n', '', "peek"),
]


def compile_and_run(root: pathlib.Path, sections, quiet=False) -> int:
    out = pathlib.Path(tempfile.mkdtemp(prefix="soldier-"))
    try:
        src = root / PKG
        sources = [str(src / "soldier" / (n + ".java")) for n in PURE] + [str(src / "CampaignSiegeInfantryOrder.java"), str(src / "SiegeHouses.java")]
        sources += [str(p) for p in sorted((src / "siege").glob("*.java")) + sorted((src / "city").glob("*.java")) + sorted((src / "rail").glob("*.java"))]
        sources += [str(p) for p in sorted((ROOT / "tools/ai/soldier-tests").glob("*.java"))]
        sources.append(str(ROOT / "src/main/java/com/yourname/radaraddon/crew/CrewRules.java"))   # SOLDIER-FIX1: WORLD_LIMIT pinned against it (read only)
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            if not quiet: sys.stdout.write(javac.stdout + javac.stderr)
            return 2
        r = subprocess.run(["java", "-cp", str(out), "SoldierChecks", str(root), *sections], capture_output=quiet, text=True)
        return r.returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


def tree_copy(dst: pathlib.Path):
    for rel in (PKG, "src/main/resources/assets/radaraddon/sam_models", "src/main/resources/assets/radaraddon/textures/sam"):
        if rel.endswith("campaign"):
            shutil.copytree(ROOT / rel, dst / rel, ignore=shutil.ignore_patterns("*.class"))
        else:
            (dst / rel).mkdir(parents=True, exist_ok=True)
            for p in (ROOT / rel).glob("soldier_*"):
                shutil.copy2(p, dst / rel / p.name)


def main() -> int:
    rc = compile_and_run(ROOT, [])
    if rc != 0:
        print("SoldierChecks FAILED on the working tree")
        return 1
    if "--no-mutants" in sys.argv:
        return 0
    bad = 0
    for i, (rel, old, new, section) in enumerate(MUTANTS):
        tmp = pathlib.Path(tempfile.mkdtemp(prefix="soldier-mut-"))
        try:
            tree_copy(tmp)
            f = tmp / PKG / rel
            text = f.read_text(encoding="utf-8")
            if text.count(old) != 1:
                print(f"mutant {i} ({rel}): anchor not found once -> harness out of date")
                bad += 1
                continue
            f.write_text(text.replace(old, new), encoding="utf-8")
            r = compile_and_run(tmp, [section], quiet=True)
            killed = r != 0
            print(f"mutant {i:2d} {rel:32s} [{section}]: {'killed' if killed else 'SURVIVED'}")
            if not killed: bad += 1
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
    # regression: the source contract on the base before S8 (no soldier runtime: only the pure rule files kept) must fail
    tmp = pathlib.Path(tempfile.mkdtemp(prefix="soldier-old-"))
    try:
        tree_copy(tmp)
        shutil.rmtree(tmp / PKG / "soldier" / "client", ignore_errors=True)
        for p in (tmp / PKG / "soldier").glob("*.java"):
            if p.stem not in PURE: p.unlink()
        out = pathlib.Path(tempfile.mkdtemp(prefix="soldier-oldc-"))
        try:
            src = ROOT / PKG
            sources = [str(src / "soldier" / (n + ".java")) for n in PURE] + [str(src / "CampaignSiegeInfantryOrder.java"), str(src / "SiegeHouses.java")]
            sources += [str(p) for p in sorted((src / "siege").glob("*.java")) + sorted((src / "city").glob("*.java")) + sorted((src / "rail").glob("*.java"))]
            sources += [str(p) for p in sorted((ROOT / "tools/ai/soldier-tests").glob("*.java"))]
            sources.append(str(ROOT / "src/main/java/com/yourname/radaraddon/crew/CrewRules.java"))
            subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], check=True, capture_output=True)
            rr = subprocess.run(["java", "-cp", str(out), "SoldierChecks", str(tmp), "contract"], capture_output=True, text=True)
            fails = [l for l in rr.stdout.splitlines() if l.startswith("FAIL")]
            print(f"pre-S8 base (no soldier runtime) contract: {'fails as expected' if rr.returncode != 0 else 'PASSES (regression test does not bite)'} - {len(fails)} failures, e.g. {fails[:3]}")
            if rr.returncode == 0: bad += 1
        finally:
            shutil.rmtree(out, ignore_errors=True)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    print("mutants/regression:", "all killed" if bad == 0 else f"{bad} problems")
    return 0 if bad == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
