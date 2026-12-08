package com.yourname.radaraddon.vs2;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class ImpactWatchLeaseCheck {
    private static int checks;
    private static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("check " + checks);
    }
    public static void main(String[] args) {
        var book = new ImpactWatchLeaseBook();
        var player = new UUID(0, 1);
        var original = new HashSet<>(Set.of(100L));
        check(book.merge(player, original, 0) == original);
        check(!book.request(player, 0, 0));
        check(!book.request(null, 1, 0));
        check(book.request(player, 1, 0));
        check(book.merge(player, original, 0).equals(Set.of(1L, 100L)));
        check(original.equals(Set.of(100L)));
        check(book.request(player, 2, 0));
        check(!book.request(player, 3, 0));
        for (int i = 2; i <= 4; i++) {
            check(book.request(new UUID(0, i), i * 10, 0));
            check(book.request(new UUID(0, i), i * 10 + 1, 0));
        }
        check(!book.request(new UUID(0, 5), 50, 0));
        check(book.request(player, 1, 1_000_000_000L));
        // Only the renewed lease survives; other mods' watches survive all expirations.
        check(book.merge(player, original, 5_000_000_000L).equals(Set.of(1L, 100L)));
        original.add(2L); // Another mod now owns the same target we formerly owned.
        check(book.merge(player, original, 6_000_000_000L) == original);
        check(original.equals(Set.of(2L, 100L)));
        check(book.request(player, 3, 7_000_000_000L));
        book.clear();
        check(book.merge(player, original, 7_000_000_000L) == original);
        // nanoTime may have a negative origin or wrap; elapsed comparison remains valid.
        check(book.request(player, 4, Long.MAX_VALUE - 1_000_000_000L));
        check(book.merge(player, original, Long.MIN_VALUE + 3_999_999_999L) == original);
        System.out.println("ImpactWatchLeaseCheck PASS " + checks);
    }
}
