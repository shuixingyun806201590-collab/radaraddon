import com.yourname.radaraddon.ai.ground.GroundCrewHit;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardRules;
import com.yourname.radaraddon.ai.ground.tac.*;

public final class FocusChecks {
    static int checks;
    static void check(boolean pass) {
        if (!pass) throw new AssertionError(checks);
        checks++;
    }

    static GroundTrack contact(GroundMemory m, long id, int kind, double distance) {
        GroundTrack t = m.allocate(id, 10);
        t.kind = kind;
        t.x = distance;
        t.losState = GroundTrack.LOS_CLEAR;
        t.losTick = t.lastSeen = t.seenTick = 10;
        return t;
    }

    public static void main(String[] args) {
        GroundCrewHit hit = new GroundCrewHit();
        check(hit.attacker(0) == 0);
        hit.hitBy(42, 20);
        check(hit.attacker(19) == 0);
        for (int i = 0; i < 600; i++) {
            check(hit.attacker(20+i) == 42);
            check(hit.remaining(20+i) == 600-i);
        }
        check(hit.attacker(620) == 0 && hit.remaining(620) == 0);
        hit.hitBy(42, 700);
        hit.hitBy(42, 1299);
        check(hit.attacker(1300) == 42 && hit.remaining(1300) == 599);
        hit.hitBy(77, 1300);
        hit.hitBy(0, 1301);
        hit.hitBy(999, 1299);
        check(hit.attacker(1899) == 77 && hit.attacker(1900) == 0);
        var planner = new GroundPlanner(new GroundTacRules());
        var m = new GroundMemory(6);
        var p = new GroundPicture();
        var foot = contact(m, 1, GroundTrack.FOOT, 2);
        var hull = contact(m, 42, GroundTrack.VEHICLE, 215);
        var second = contact(m, 77, GroundTrack.VEHICLE, 475);
        m.targetId = foot.id;
        check(planner.selectTarget(p,m,10,null,0) == hull);
        p.attacker = 77;
        check(planner.selectTarget(p,m,10,null,0) == second);
        p.attacker = 42;
        check(planner.selectTarget(p,m,10,null,0) == hull);
        p.attacker = 1;
        check(planner.selectTarget(p,m,10,null,0) == hull);
        p.attacker = 77;
        second.clear();
        check(planner.selectTarget(p,m,10,null,0) == hull);
        hull.clear();
        check(planner.selectTarget(p,m,10,null,0) == foot);
        check(GroundGuardRules.cannon("n1000") && !GroundGuardRules.hasAps("n1000"));
        System.out.println("PASS focus "+checks);
    }
}
