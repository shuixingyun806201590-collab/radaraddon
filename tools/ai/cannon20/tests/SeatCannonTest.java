package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.CannonCycle;
import com.yourname.radaraddon.testflight.craft.client.SeatPhotoTest;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;

public final class SeatCannonTest {
    private static int checks;
    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
        checks++;
    }

    private static int volley(CannonCycle gun, SeatTrigger trigger, int tick, int rounds) {
        int n = gun.advance(trigger.active(tick), rounds);
        gun.fired(n);
        return n;
    }

    private static void formation() {
        var input = new SeatInput();
        var tap = new SeatTrigger();
        tap.input(input.press(7), 0);
        tap.input(input.release(), 0);
        for (AircraftCannonProfile profile : new AircraftCannonProfile[]{SINGLE_20, SINGLE_30, SINGLE_40, SINGLE_57, SINGLE_75, TWIN}) {
            check(volley(new CannonCycle(profile), tap, 1, 20) == profile.volley, "same-tick press/release " + profile);
        }
        tap.afterGuns();
        check(!tap.active(1), "tap must retire after one volley");

        var left = new CannonCycle(SINGLE_20);
        var right = new CannonCycle(SINGLE_20);
        var belly = new CannonCycle(SINGLE_30);
        var trigger = new SeatTrigger();
        trigger.input(input.press(7), 2);
        check(volley(left, trigger, 2, 1) == 1 && volley(right, trigger, 2, 10) == 1
                && volley(belly, trigger, 2, 10) == 1, "both wings and belly fire on the first tick");
        trigger.afterGuns();
        int a = 0, b = 0, c = 0;
        for (int i = 3; i <= 8; i++) {
            a += volley(left, trigger, i, 0);
            b += volley(right, trigger, i, 9 - b);
            c += volley(belly, trigger, i, 9 - c);
            trigger.afterGuns();
        }
        check(a == 0 && b == 3 && c == 2, "empty wing must not disrupt other cadences");
        trigger.input(input.release(), 8);
        check(!trigger.active(8) && volley(left, trigger, 11, 10) == 0
                && volley(right, trigger, 11, 5) == 0 && volley(belly, trigger, 11, 5) == 0, "release all");
    }

    private static void heavyPair() {
        var input = new SeatInput();
        var trigger = new SeatTrigger();
        var a = new CannonCycle(SINGLE_57);
        var b = new CannonCycle(SINGLE_75);
        trigger.input(input.press(7), 0);
        for (int i = 0; i <= 80; i++) {
            if (i > 0) {
                var heartbeat = input.tick(7, true);
                if (heartbeat != null) trigger.input(heartbeat, i);
            }
            check(volley(a, trigger, i, 60) == (i % 10 == 0 ? 1 : 0), "57mm on common trigger");
            check(volley(b, trigger, i, 36) == (i==0 || i==27 || i==54 || i==80 ? 1 : 0), "75mm on common trigger");
            trigger.afterGuns();
        }
        trigger.input(input.release(), 81);
        for (int i = 81; i <= 110; i++)
            check(volley(a, trigger, i, 51) == 0 && volley(b, trigger, i, 32) == 0, "quiet through full cooldown");
    }

    private static void rotary() {
        for (AircraftCannonProfile profile : new AircraftCannonProfile[]{ROTARY_20, HEAVY}) {
            var input = new SeatInput();
            var trigger = new SeatTrigger();
            var cycle = new CannonCycle(profile);
            trigger.input(input.press(7), 0);
            check(profile.spinUp == (profile == ROTARY_20 ? 5 : 6), "pre-spin duration");
            for (int i = 0; i < profile.spinUp; i++) {
                check(volley(cycle, trigger, i, 50) == 0 && cycle.spin() == i + 1, "spin without firing");
                trigger.afterGuns();
            }
            check(volley(cycle, trigger, profile.spinUp, 50) == profile.volley, "fire at speed");
            trigger.input(input.release(), profile.spinUp);
            check(volley(cycle, trigger, profile.spinUp + 1, 50) == 0, "no shots while coasting");
        }
    }

    private static void changes() {
        var input = new SeatInput();
        var server = new SeatTrigger();
        for (String context : new String[]{"short T", "long T", "exit pod", "GUI", "dismount", "disconnect"}) {
            var press = input.press(7);
            check(press.triggerDown() && press.seatId() == 7, context + " allows fresh press");
            server.input(press, 0);
            var stop = context.equals("dismount") ? input.tick(-1, true) : input.cancel();
            check(stop != null && stop.cancel() && !stop.triggerDown(), context + " hard stop");
            server.input(stop, 0);
            check(!server.active(0), context + " clears even an unsampled tap");
            check(input.press(7) == null && input.tick(7, true) == null, context + " cannot auto-resume");
            input.release();
        }
        server.input(input.press(7), 0);
        for (int i = 1; i <= 40; i++) {
            var packet = input.tick(7, true);
            check((packet != null) == (i % 10 == 0), "only heartbeat while held");
            if (packet != null) server.input(packet, i);
            check(server.active(i), "held through heartbeat");
            server.afterGuns();
        }
        check(!server.active(63), "lost client timeout");
        check(input.tick(8, true).cancel() && input.press(8) == null, "seat replacement requires release");
    }

    public static void main(String[] args) {
        formation();
        heavyPair();
        rotary();
        changes();
        SeatPhotoTest.run();
        System.out.println("Trigger PASS 3/3 simultaneous, empty wing 0, heavy pair 9+4, release 0, rotary 5/6");
        System.out.println("Safety PASS short T, long T, pod exit, GUI, dismount, disconnect, heartbeat timeout");
        System.out.println("SeatCannonTest " + checks + " checks + FlightPhotoMotion PASS");
    }
}
