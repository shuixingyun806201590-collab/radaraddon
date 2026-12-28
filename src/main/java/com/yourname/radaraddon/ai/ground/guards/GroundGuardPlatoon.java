package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.ifv.GroundIff;
import com.yourname.radaraddon.ai.ground.ifv.GroundRelation;
import com.yourname.radaraddon.ai.ground.tac.GroundBoundRole;
import com.yourname.radaraddon.ai.ground.tac.GroundPush;
import com.yourname.radaraddon.ai.ground.tac.GroundPlanner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.ChunkPos;

import static com.yourname.radaraddon.ai.ground.guards.GroundGuardRules.GROUP_RADIUS;

/** Every five ticks, bucket active contacts once. No global ship/chunk queries or shared fire authorization. */
final class GroundGuardPlatoon {
    private GroundGuardPlatoon() {}

    static void schedule(Map<Long, GroundGuardState> units, long now) {
        Map<Long, ArrayList<GroundGuardState>> cells = new HashMap<>();
        for (var s : units.values()) {
            var m = s.motion;
            m.wing = 0;
            if (s.lastTick != now || !m.autonomous || m.threat == null || now - m.lastContact > 200) {
                m.assign(null, 0, GroundBoundRole.DEFEND);
                continue;
            }
            long key = ChunkPos.asLong(cell(s.center.x), cell(s.center.z));
            cells.computeIfAbsent(key, unused -> new ArrayList<>()).add(s);
        }
        for (var leader : units.values()) {
            var first = leader.motion;
            if (first.assigned == now || !first.autonomous || first.threat == null || leader.lastTick != now
                    || now - first.lastContact > 200) continue;
            var group = first.roster;
            // Preserve slot parity when a moving vehicle crosses a spatial hash cell boundary.
            var previous = group.clone();
            group[0] = leader;
            first.assigned = now;
            int n = 1, budget = 32;
            var axis = GroundGuardRoute.flat(first.threat.position().subtract(leader.center)).normalize();
            int cx = cell(leader.center.x), cz = cell(leader.center.z);
            search: for (int x = cx-1; x <= cx+1; x++) for (int z = cz-1; z <= cz+1; z++) {
                var near = cells.get(ChunkPos.asLong(x,z));
                if (near == null) continue;
                for (var mate : near) {
                    if (budget-- <= 0 || n == 4) break search;
                    var other = mate.motion;
                    if (other.assigned == now || leader.center.distanceToSqr(mate.center) > GROUP_RADIUS * GROUP_RADIUS
                            || GroundGuardRoute.flat(other.threat.position().subtract(mate.center)).normalize().dot(axis) < .4
                            || GroundIff.ship(leader.level, leader.shipId, mate.shipId) != GroundRelation.FRIENDLY
                            || GroundIff.ship(leader.level, mate.shipId, leader.shipId) != GroundRelation.FRIENDLY) continue;
                    group[n++] = mate;
                    other.assigned = now;
                }
            }
            Arrays.sort(group, 1, n, java.util.Comparator.comparingLong(v -> v.shipId));
            Arrays.fill(group, n, group.length, null);
            if (!Arrays.equals(previous,group) || first.local.members != n) first.local.clear();
            if (n == 1) { first.assign(null, 0, GroundBoundRole.DEFEND); continue; }
            // Rank across the attack axis, not by spawn order: the left and
            // right hulls fan outward without crossing the leader's track.
            for (int j=0; j<n; j++) {
                var self = group[j];
                int rank = 0;
                for (int k=0; k<n; k++) {
                    var mate = group[k];
                    double across = (self.center.z - mate.center.z)*axis.x - (self.center.x - mate.center.x)*axis.z;
                    if (across > 0 || across == 0 && self.shipId > mate.shipId) rank++;
                }
                self.motion.wing = (2.0*rank - n + 1)/(n - 1);
            }
            plan(first, n, now);
        }
    }

    private static int cell(double x) { return (int)Math.floor(x / GROUP_RADIUS); }

    private static void plan(GroundGuardMotion first, int n, long now) {
        var net = first.local;
        int mobile = 0, settled = 0, supplied = 0, injured = 0, enemies = 0;
        boolean lost = false, screen = false;
        int eligible = 0, covering = 0;
        long[] ids = new long[8];
        long lastSmoke = -999;
        for (int i = 0; i < n; i++) {
            var s = first.roster[i];
            var m = s.motion;
            net.position(i, s.center.x, s.center.z);
            net.spotX[i] = m.goal == null ? Double.NaN : m.goal.x;
            net.spotZ[i] = m.goal == null ? Double.NaN : m.goal.z;
            if (m.mobile()) mobile |= 1 << i;
            else injured++;
            if (m.supplied()) supplied++;
            if (s.target != null && s.gun.hasSolution() && now - m.lastBlocked > 5
                    && (m.settled || m.move == GroundManeuver.FREE && !s.gun.loading()) && m.clearLane()) {
                if (m.settled) settled |= 1 << i;
                covering |= 1 << i;
            }
            double range = GroundGuardRoute.flat(m.threat.position().subtract(s.center)).length();
            if (now >= m.cool && (m.move == GroundManeuver.ADVANCE || m.move == GroundManeuver.SETTLE
                    || m.move == GroundManeuver.CREST && m.role == GroundBoundRole.BOUND
                    || m.move == GroundManeuver.FREE && GroundPlanner.boundForward(GroundGuardMotion.RULES,
                    net.bounds.phase(),range,GroundGuardRules.BOUND_DISTANCE) > 0)) eligible |= 1 << i;
            lost |= m.killed > 0 && now - m.killed <= 10;
            lastSmoke = Math.max(lastSmoke, m.smokeAt);
            var a = s.look;
            var b = m.threat.position();
            m.screen = now - m.smokeAt < 150 && s.sight.screened(a.x,a.y,a.z,b.x,b.y,b.z);
            screen |= m.screen;
            next: for (int k = 0; k < m.seen.length && enemies < ids.length; k++) {
                long id = m.seen[k];
                if (id <= 0 || now - m.seenAt[k] > 40) continue;
                if (GroundGuardCasualties.wreck(s.level, id)) { lost = true; continue; }
                for (int j = 0; j < enemies; j++) if (ids[j] == id) continue next;
                if (GroundIff.ship(s.level, s.shipId, id) == GroundRelation.HOSTILE) ids[enemies++] = id;
            }
        }
        net.bounds.update(now, mobile, settled, enemies, lost, screen, supplied * 2 > n,
                injured * 2 >= n, covering, eligible);
        for (int i = 0; i < n; i++) {
            var s = first.roster[i];
            var m = s.motion;
            m.assign(net, i, net.bounds.role(i));
            if (m.role == GroundBoundRole.OVERWATCH && net.bounds.phase() == GroundPush.SUPPRESS
                    && s.target != null && now - lastSmoke >= GroundGuardMotion.RULES.smokeCooldown
                    && now - m.firedAt < 100 && !screen && now % 20 == 0) {
                var dir = GroundGuardRoute.flat(s.target.position().subtract(s.center)).normalize();
                if (s.devices.screen(s.level, dir)) lastSmoke = m.smokeAt = now;
            }
        }
    }
}
