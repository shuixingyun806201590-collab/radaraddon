package com.yourname.radaraddon.director;

import java.util.HashSet;
import java.util.Set;

/** Standalone regression test for the director's distance-2 region tickets. */
public final class AnchorWindowTest {
    private record Chunk(int x, int z) {}
    private static int checks;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private static Set<Chunk> square(int x, int z, int radius) {
        Set<Chunk> chunks = new HashSet<>();
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++)
                chunks.add(new Chunk(x + dx, z + dz));
        return chunks;
    }

    private static final class Tickets implements DirectorTicketOps {
        final Set<Chunk> live = new HashSet<>();
        final Set<Chunk> pendingDrops = new HashSet<>();
        final Set<Chunk> writes = new HashSet<>();
        final RuntimeException failure = new IllegalStateException("after ticket insertion");
        int failAt;

        Set<Chunk> footprint() {
            Set<Chunk> full = new HashSet<>();
            for (Chunk c : live) full.addAll(square(c.x(), c.z(), 2));
            return full;
        }

        void expect(Set<Chunk> target) {
            writes.clear();
            pendingDrops.clear();
            pendingDrops.addAll(live);
            pendingDrops.removeAll(target);
        }

        @Override public void put(int x, int z) {
            Chunk c = new Chunk(x, z);
            check(pendingDrops.isEmpty(), "addition before all old tickets were released");
            check(writes.add(c), "duplicate put in a single operation");
            live.add(c);
            // A move must stay in budget even between consecutive ticket calls.
            check(footprint().size() <= 121, "transient FULL coverage exceeded 121");
            if (writes.size() == failAt) throw failure;
        }

        @Override public void drop(int x, int z) {
            Chunk c = new Chunk(x, z);
            check(live.remove(c), "dropped absent ticket");
            check(pendingDrops.remove(c), "dropped a retained ticket");
        }
    }

    private final Tickets tickets = new Tickets();
    private final DirectorWindow window = new DirectorWindow(tickets);

    private void move(int x, int z, int requested, int expected) {
        check(DirectorWindow.clamp(requested) == expected, "radius clamp");
        Set<Chunk> target = square(x, z, expected - 2);
        Set<Chunk> additions = new HashSet<>(target);
        additions.removeAll(tickets.live);
        tickets.expect(target);
        window.move(x, z, requested);
        check(tickets.writes.equals(additions), "move did not preserve the intersection");
        check(tickets.live.equals(target) && tickets.pendingDrops.isEmpty(), "wrong active tickets");
        check(window.size() == target.size(), "wrong reported ticket count");
        Set<Chunk> full = square(x, z, expected);
        check(tickets.footprint().equals(full), "wrong FULL perimeter");
        check(window.coverage() == full.size(), "wrong reported FULL coverage");
    }

    private void renew() {
        Set<Chunk> before = Set.copyOf(tickets.live);
        int coverage = window.coverage();
        tickets.expect(before);
        window.renew();
        check(tickets.writes.equals(before), "renew did not refresh each ticket exactly once");
        check(tickets.live.equals(before) && window.size() == before.size()
                && window.coverage() == coverage, "renew changed the window");
    }

    private void clear() {
        tickets.expect(Set.of());
        window.clear();
        check(tickets.writes.isEmpty() && tickets.live.isEmpty(), "ticket leaked on clear");
        check(window.size() == 0 && window.coverage() == 0, "stale counters after clear");
    }

    private void interruptedMove(int x, int z, int failAt) {
        tickets.expect(square(x, z, 3));
        tickets.failAt = failAt;
        try {
            window.move(x, z, 5);
            throw new AssertionError("expected ticket insertion failure");
        } catch (RuntimeException e) {
            check(e == tickets.failure, "unexpected failure during registration");
        } finally {
            tickets.failAt = 0;
        }
        clear();
        clear();
        move(x, z, 5, 5);
        clear();
    }

    public static void main(String[] args) {
        AnchorWindowTest test = new AnchorWindowTest();
        test.clear();
        test.renew();
        test.move(0, 0, Integer.MIN_VALUE, 2);
        test.move(0, 0, 2, 2);
        test.move(-1, 0, 3, 3);
        test.move(-1, 0, 4, 4);
        test.move(-1, -1, Integer.MAX_VALUE, 5);
        test.move(-1, -1, 5, 5);
        test.renew();
        test.move(0, 0, 5, 5);
        test.move(-12000, 73000, 5, 5);
        test.move(-12000, 73000, -1, 2);
        test.renew();
        test.clear();
        test.clear();
        test.renew();
        test.interruptedMove(0, 0, 1);
        test.move(-2, -1, 5, 5);
        test.interruptedMove(0, 0, 9);
        test.interruptedMove(40, -40, 49);
        System.out.println("ANCHOR WINDOW PASS checks=" + checks);
    }
}
