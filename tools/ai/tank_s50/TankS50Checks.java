package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.ai.ground.guards.GroundGuardRules;
import com.yourname.radaraddon.ai.ground.tac.GroundMemory;
import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundPlatoonNet;
import com.yourname.radaraddon.ai.ground.tac.GroundTrack;
import net.minecraft.world.phys.Vec3;

/** Run against the mapped production classes. No world, player, native gun or director needed. */
public final class TankS50Checks {
    private static final String WALKER = "s50:2deacee6-b01c-41be-804b-532e67516094:50";
    private static final String REUSED = "s50:178954ef-ce75-4426-8d59-2e4b53fd5603:50";
    private static int checks;

    private static void check(boolean pass, String why) {
        if (!pass) throw new AssertionError(why);
        checks++;
    }

    private static void sides() {
        for (int own = -1; own <= 1; own++) {
            for (int walker = -1; walker <= 1; walker++) {
                String pair = " own=" + own + " walker=" + walker;
                boolean enemy = (own == 1 && walker == -1) || (own == -1 && walker == 1);
                check(GroundRelation.sides(own, walker, true) == GroundRelation.FRIENDLY, "alliance ignored" + pair);
                check((GroundRelation.sides(own, walker) == GroundRelation.HOSTILE) == enemy, "side mismatch" + pair);
                check(GroundRelation.sides(own, walker) == (own == 0 || walker == 0 ? GroundRelation.NEUTRAL : enemy ? GroundRelation.HOSTILE : GroundRelation.FRIENDLY), "side polarity" + pair);
            }
        }
    }

    private static GroundIfvTarget target(String key, long ship, int range) {
        return target(key, ship, range, false);
    }

    private static GroundIfvTarget target(String key, long ship, int range, boolean armor) {
        return new GroundIfvTarget(key, null, ship, null, "", "", new Vec3(range, 0, 0), Vec3.ZERO, 1, armor);
    }

    private static void queue() {
        var walker = target(WALKER, 50, 249, true);
        var passenger = target("ship:50", 50, 249);
        var generic = target("ship:51", 51, 6);
        var tank = target("unrelated-key", 52, 100, true);
        var foot = target("infantry:B", 0, 1);
        check(GroundIfvTargets.armorPriority(target("campaignTank:invented", 65, 2)) == 1, "prefix promoted unmarked hull");
        check(GroundIfvTargets.armorPriority(tank) == 2, "opaque key lost armor priority");
        check(GroundIfvTargets.armorPriority(walker) == 2, "walker missing armor priority");
        check(GroundIfvTargets.armorPriority(passenger) == 1, "passenger promoted without walker identity");
        check(GroundIfvTargets.armorPriority(foot) == 0, "infantry treated as armor");

        // The passenger supplied a more distant generic contact first. Promote and re-sort in place.
        var out = new GroundIfvTarget[4];
        int n = 0;
        for (var t : new GroundIfvTarget[]{passenger, generic, foot, tank})
            n = GroundIfvTargets.offer(out, n, out.length, t, Vec3.ZERO, true);
        check(n == 4 && out[0] == tank && out[1] == generic && out[2] == passenger, "initial armor order");
        for (var t : new GroundIfvTarget[]{walker, passenger, target(WALKER, 50, 2, true)}) {
            n = GroundIfvTargets.offer(out, n, out.length, t, Vec3.ZERO, true);
            check(n == 4 && out[0] == tank && out[1] == walker && out[2] == generic && out[3] == foot,
                    "ship or key deduplication failed for " + t.key());
        }

        // A full infantry queue must keep the walker only when the caller requests armor priority.
        for (boolean armorFirst : new boolean[]{false, true}) {
            out = new GroundIfvTarget[GroundIfvTargets.MAX_CANDIDATES];
            n = 0;
            for (int i = out.length; i > 0; i--)
                n = GroundIfvTargets.offer(out, n, out.length, target("infantry:" + i, 0, i), Vec3.ZERO, armorFirst);
            n = GroundIfvTargets.offer(out, n, out.length, walker, Vec3.ZERO, armorFirst);
            check(n == out.length, "queue size changed");
            check(armorFirst ? out[0] == walker : out[0].key().equals("infantry:1"), "wrong queue head");
            check(out[n - 1].key().equals("infantry:" + (armorFirst ? n - 1 : n)), "wrong eviction");
        }
    }

    private static void platoon() {
        var net = new GroundPlatoonNet();
        var src = new GroundMemory(2);
        var dst = new GroundMemory(2);
        var t = src.allocate(50, 20);
        t.kind = GroundTrack.VEHICLE;
        t.lastSeen = 20;
        t.binding = WALKER;
        net.report(1, src, 20, 20);
        net.merge(2, dst, 21, 20);
        check(WALKER.equals(dst.track(50).binding), "T72 lost identity on report");
        t.binding = REUSED;
        t.lastSeen = 22;
        net.report(1, src, 22, 20);
        net.merge(2, dst, 23, 20);
        check(REUSED.equals(dst.track(50).binding), "T72 lost identity on update");
        t.clear();
        check(t.binding == null, "stale track slot");
        var o = new GroundObs();
        o.binding = WALKER;
        o.set(51, GroundTrack.VEHICLE, 1, 2, 3, 0, 0, 0, 1, 2, 0);
        check(o.binding == null, "stale observation slot");
        check(!GroundIfvTargets.walkerSafeToEngage(null, 10, 50, WALKER), "detached walker");
        check(GroundIfvTargets.walkerSafeToEngage(null, 10, 51, null), "ordinary hull vetoed");
    }

    private static void fire() {
        check(GroundGuardRules.cannon("n54") && GroundGuardRules.cannon("n1000"), "native cannon profiles");
        check(GroundGuardRules.CANNON_RELOAD == 110, "reload changed");
        var gate = new GroundIfvFireGate();
        for (int t = 0; t < 10; t++)
            check(!gate.observe(t, WALKER, true, true), "early acquisition at " + t);
        check(gate.observe(10, WALKER, true, true), "walker never acquired");
        check(!gate.mayFire(10, WALKER, GroundRelation.sides(1, -1, true) == GroundRelation.HOSTILE, true, true, true),
                "alliance change at fire time");
        check(!gate.mayFire(10, WALKER, true, false, true, true), "lost sight");
        check(!gate.mayFire(10, WALKER, true, true, false, true), "unsafe path");
        check(!gate.mayFire(10, WALKER, true, true, true, false), "gun not ready");
        check(gate.mayFire(10, WALKER, true, true, true, true), "valid shot blocked");
        gate.fired(10);
        check(!gate.mayFire(10, WALKER, true, true, true, true), "same tick duplicate");
        check(!GroundGuardRules.ready(119, 10, 120, true) && GroundGuardRules.ready(120, 10, 120, true),
                "cooldown boundary");
        for (int t = 11; t < 21; t++)
            check(!gate.observe(t, REUSED, true, true), "reused ship id inherited lock at " + t);
        check(gate.observe(21, REUSED, true, true), "replacement never acquired");
        check(!gate.mayFire(21, WALKER, true, true, true, true), "stale walker identity");
    }

    public static void main(String[] args) {
        sides();
        queue();
        fire();
        platoon();
        System.out.println("PASS TankS50Checks " + checks);
    }
}
