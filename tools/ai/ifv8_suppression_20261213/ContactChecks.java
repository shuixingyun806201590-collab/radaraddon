package com.yourname.radaraddon.ai.ground.ifv;

import net.minecraft.world.phys.Vec3;

/** Executes production contact memory. No replicated contact algorithm. */
public final class ContactChecks {
    private static int checks;
    private static final String PLAYER = "player:00000000-0000-0000-0000-000000000001";
    private static final String SOLDIER = "infantry:00000000-0000-0000-0000-000000000002";
    private static final Vec3 SEEN = new Vec3(40, 2, 3), HEARD = new Vec3(38, 2, 4), HIDDEN = new Vec3(60, 2, 30);
    private static void expect(boolean yes, String why) { checks++; if (!yes) throw new AssertionError(why); }

    public static void main(String[] args) {
        GroundIfvContact memory = new GroundIfvContact();
        expect(memory.point(100, PLAYER) == null, "never seen or heard player was discovered");
        expect(!memory.suppressNow(100, PLAYER), "empty contact authorizes suppression");
        memory.see(100, PLAYER, SEEN);
        expect(SEEN.equals(memory.point(100, PLAYER)), "visual snapshot lost");
        expect(SEEN.equals(memory.point(179, PLAYER)), "visual snapshot expires too soon");
        expect(memory.point(181, PLAYER) == null, "visual snapshot remains after 80 ticks");
        expect(memory.point(100, SOLDIER) == null, "contact leaks to a different identity");

        memory.clear();
        expect(memory.hear(100, PLAYER, HEARD, 100), "new real sound was not accepted");
        expect(HEARD.equals(memory.point(139, PLAYER)), "sound expires before its bounded lifetime");
        expect(!memory.hear(139, PLAYER, HIDDEN, 100), "repeated observation of same sound refreshed contact");
        expect(memory.point(141, PLAYER) == null, "same sound snapshot prolonged contact");
        expect(!memory.hear(150, PLAYER, HEARD, 100), "old expired sound reacquired a target");
        expect(memory.point(150, PLAYER) == null, "expired sound left an aiming point");

        memory.clear();
        memory.see(100, PLAYER, SEEN);
        expect(!memory.hear(101, PLAYER, HEARD, 99), "older sound replaced fresh visual knowledge");
        expect(SEEN.equals(memory.point(101, PLAYER)), "older sound moved visual aiming point");
        expect(memory.hear(111, PLAYER, HEARD, 110), "newer sound did not update hidden position evidence");
        expect(HEARD.equals(memory.point(111, PLAYER)), "newer sound position was not captured");

        memory.clear();
        expect(!memory.hear(100, PLAYER, HEARD, 101), "future event accepted across clock rollback");
        expect(memory.point(100, PLAYER) == null, "future event created a current contact");
        memory.see(100, PLAYER, SEEN);
        expect(memory.point(99, PLAYER) == null, "clock rollback exposed knowledge from the future");
        memory.clear();
        expect(memory.point(110, PLAYER) == null, "clear retained contact position");
        expect(!memory.suppressNow(110, PLAYER), "clear retained suppression permission");

        memory.see(100, PLAYER, SEEN);
        int active = 0;
        for (long tick = 100; tick < 130; tick++) {
            if (memory.suppressNow(tick, PLAYER)) active++;
            expect(SEEN.equals(memory.point(tick, PLAYER)), "polling mutated snapshot; hidden motion could leak through");
        }
        expect(active > 0 && active <= 12, "suppression is not a bounded burst within 30 ticks");
        expect(!memory.suppressNow(181, PLAYER), "expired contact still suppresses");
        expect(memory.point(181, PLAYER) == null, "suppression polling renewed contact lifetime");

        memory.clear();
        memory.see(100, PLAYER, SEEN);
        memory.see(101, SOLDIER, HIDDEN);
        expect(memory.point(101, PLAYER) == null, "old identity survives new target selection");
        expect(HIDDEN.equals(memory.point(101, SOLDIER)), "new visual identity was not recorded");
        memory.clear();
        memory.see(100, PLAYER, new Vec3(Double.NaN, 2, 3));
        expect(memory.point(100, PLAYER) == null, "non-finite visual point accepted");
        expect(!memory.hear(100, PLAYER, new Vec3(1, Double.POSITIVE_INFINITY, 3), 100), "non-finite sound accepted");
        memory.clear();
        expect(!memory.hear(100, "", HEARD, 100), "empty key accepted");
        expect(!memory.hear(100, null, HEARD, 100), "null key accepted");
        expect(!memory.hear(100, PLAYER, null, 100), "null sound position accepted");
        System.out.println("{\"suite\":\"production-contact-memory\",\"checks\":"+checks+",\"status\":\"PASS\"}");
    }
}
